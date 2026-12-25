package dev.johnk.makeroom.core

import java.util.PriorityQueue
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max

data class RouteResult(
    val found: Boolean,
    val path: List<Pt>,
    val lengthCm: Double,
    /** Smallest free radius along the path, in centimetres. */
    val minClearanceCm: Double,
    val turns: Int,
    /** When the route is blocked, the tightest point on the way the guest would go. */
    val pinch: Pt? = null,
    /** Width available at [pinch], in centimetres. */
    val gapCm: Double = 0.0,
    /** True when a path exists but a turn on it does not have the guest's turning space. */
    val blockedByTurn: Boolean = false,
    /** False when no spot within 150 cm of the door has the guest's turning space. Reported only; it does not block the route. */
    val turnAtDoorFits: Boolean = true,
    /** False when no spot within 150 cm of the seat stop has the guest's turning space. Reported only. */
    val turnAtSeatFits: Boolean = true,
)

/**
 * Floor grid used for route checks. Obstacles are inflated by half the guest width, so a path of
 * single cells is wide enough for the guest. Turns are checked against the turning diameter.
 */
class FloorGrid(private val room: Room, private val guest: GuestProfile, val cellCm: Double = 5.0) {
    val cols = ceil(room.widthCm / cellCm).toInt()
    val rows = ceil(room.depthCm / cellCm).toInt()
    private val blocked = BooleanArray(cols * rows)
    private val clearance = DoubleArray(cols * rows)

    fun block(polygons: List<List<Pt>>) {
        val margin = guest.widthCm / 2
        for (r in 0 until rows) for (c in 0 until cols) {
            val p = centre(c, r)
            var d = minOf(p.x, p.y, room.widthCm - p.x, room.depthCm - p.y)
            for (poly in polygons) d = minOf(d, distanceToPolygon(p, poly))
            val i = r * cols + c
            clearance[i] = d
            blocked[i] = d < margin
        }
    }

    private fun centre(c: Int, r: Int) = Pt((c + 0.5) * cellCm, (r + 0.5) * cellCm)

    private fun cellOf(p: Pt): Int {
        val c = (p.x / cellCm).toInt().coerceIn(0, cols - 1)
        val r = (p.y / cellCm).toInt().coerceIn(0, rows - 1)
        return r * cols + c
    }

    companion object {
        const val CLEARANCE_WEIGHT = 6.0
        const val HEADING_SPAN_CM = 20.0
        const val TURN_ANGLE_DEG = 30.0
        const val END_MARGIN_CM = 150.0
        /** How far a grid step may sit off the straightened line, in centimetres. */
        const val SIMPLIFY_TOLERANCE_CM = 8.0
        /** How far from a smoothed corner the matching grid-path cell may be, in centimetres. */
        const val TURN_MATCH_CM = 30.0
    }

    fun isFree(p: Pt) = !blocked[cellOf(p)]

    /** True if the cell is too close to a wall or obstacle for the guest's centre. */
    fun isBlocked(c: Int, r: Int) = blocked[r * cols + c]

    fun clearanceAt(p: Pt) = clearance[cellOf(p)]

    fun cellCentre(c: Int, r: Int) = centre(c, r)

    fun route(from: Pt, to: Pt): RouteResult {
        val start = cellOf(from)
        val goal = cellOf(to)
        if (blocked[start] || blocked[goal]) return RouteResult(false, emptyList(), 0.0, 0.0, 0)
        val dist = DoubleArray(cols * rows) { Double.POSITIVE_INFINITY }
        val prev = IntArray(cols * rows) { -1 }
        dist[start] = 0.0
        val pq = PriorityQueue<Pair<Int, Double>>(compareBy { it.second })
        pq.add(start to 0.0)
        val dirs = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1, 1 to 1, 1 to -1, -1 to 1, -1 to -1)
        while (pq.isNotEmpty()) {
            val (u, du) = pq.poll()
            if (du > dist[u]) continue
            if (u == goal) break
            val uc = u % cols
            val ur = u / cols
            for ((dc, dr) in dirs) {
                val nc = uc + dc
                val nr = ur + dr
                if (nc !in 0 until cols || nr !in 0 until rows) continue
                val v = nr * cols + nc
                if (blocked[v]) continue
                // Don't cut corners diagonally between two blocked cells.
                if (dc != 0 && dr != 0 && (blocked[ur * cols + nc] || blocked[nr * cols + uc])) continue
                val step = hypot(dc.toDouble(), dr.toDouble()) * cellCm
                val nd = du + step * costFactor(v)
                if (nd < dist[v]) {
                    dist[v] = nd
                    prev[v] = u
                    pq.add(v to nd)
                }
            }
        }
        if (dist[goal].isInfinite()) return RouteResult(false, emptyList(), 0.0, 0.0, 0)
        val cells = mutableListOf<Int>()
        var cur = goal
        while (cur != -1) {
            cells.add(cur)
            cur = prev[cur]
        }
        cells.reverse()
        var minClear = Double.POSITIVE_INFINITY
        for (i in cells) minClear = minOf(minClear, clearance[i])
        // Smooth the staircase of grid steps into straight stretches, then count turns on that.
        val smooth = simplify(cells)
        // Turns are counted and checked on the smoothed path, so only real turns count.
        val turns = countTurns(smooth)
        val checked = smooth.map { widestGridCellNear(it, cells) }
        val doorFits = turnFitsNear(cells.first())
        val seatFits = turnFitsNear(cells.last())
        if (turns > 0 && !turnsFit(checked)) {
            val tight = tightestTurn(checked)
            return RouteResult(
                false, smooth.map { centre(it % cols, it / cols) }, dist[goal], minClear, turns,
                pinch = tight?.let { centre(it % cols, it / cols) },
                gapCm = tight?.let { 2 * clearance[it] } ?: 0.0,
                blockedByTurn = true,
                turnAtDoorFits = doorFits,
                turnAtSeatFits = seatFits,
            )
        }
        return RouteResult(
            true, smooth.map { centre(it % cols, it / cols) }, dist[goal], minClear, turns,
            turnAtDoorFits = doorFits, turnAtSeatFits = seatFits,
        )
    }

    /**
     * Removes extra grid steps. First the staircase is straightened with Douglas-Peucker, which keeps
     * the corners where the grid path turns instead of cutting them toward the walls. Then each
     * result keeps the grid path's shape, so a corner is not pulled toward a wall.
     */
    private fun simplify(cells: List<Int>, freeOnly: Boolean = true): List<Int> {
        if (cells.size < 3) return cells
        val keep = BooleanArray(cells.size)
        keep[0] = true
        keep[cells.lastIndex] = true
        douglasPeucker(cells, 0, cells.lastIndex, keep)
        return cells.filterIndexed { i, _ -> keep[i] }
    }

    private fun douglasPeucker(cells: List<Int>, a: Int, b: Int, keep: BooleanArray) {
        if (b <= a + 1) return
        val pa = centre(cells[a] % cols, cells[a] / cols)
        val pb = centre(cells[b] % cols, cells[b] / cols)
        var worst = -1
        var worstD = SIMPLIFY_TOLERANCE_CM
        for (k in a + 1 until b) {
            val d = distanceToSegment(centre(cells[k] % cols, cells[k] / cols), pa, pb)
            if (d > worstD) { worstD = d; worst = k }
        }
        if (worst < 0) return
        keep[worst] = true
        douglasPeucker(cells, a, worst, keep)
        douglasPeucker(cells, worst, b, keep)
    }

    /** True when every cell the straight line from [a] to [b] passes through is free for the guest. */
    private fun lineFree(a: Int, b: Int, freeOnly: Boolean = true): Boolean {
        val pa = centre(a % cols, a / cols)
        val pb = centre(b % cols, b / cols)
        val len = hypot(pb.x - pa.x, pb.y - pa.y)
        val steps = max(1, ceil(len / (cellCm / 2)).toInt())
        for (k in 0..steps) {
            val t = k.toDouble() / steps
            val p = Pt(pa.x + (pb.x - pa.x) * t, pa.y + (pb.y - pa.y) * t)
            if (freeOnly && !isFree(p)) return false
            if (!freeOnly && clearanceAt(p) < cellCm) return false
        }
        return true
    }

    /** True when some cell within [END_MARGIN_CM] of [cell] has the guest's turning space. */
    private fun turnFitsNear(cell: Int): Boolean {
        val need = guest.turningDiameterCm / 2 - cellCm / 2
        val c0 = centre(cell % cols, cell / cols)
        val reach = (END_MARGIN_CM / cellCm).toInt()
        for (r in max(0, cell / cols - reach)..minOf(rows - 1, cell / cols + reach)) {
            for (c in max(0, cell % cols - reach)..minOf(cols - 1, cell % cols + reach)) {
                val i = r * cols + c
                if (blocked[i]) continue
                val p = centre(c, r)
                if (hypot(p.x - c0.x, p.y - c0.y) <= END_MARGIN_CM && clearance[i] >= need) return true
            }
        }
        return false
    }

    private fun neighbours(u: Int): List<Int> {
        val uc = u % cols
        val ur = u / cols
        val out = mutableListOf<Int>()
        for (dr in -1..1) for (dc in -1..1) {
            if (dc == 0 && dr == 0) continue
            val nc = uc + dc
            val nr = ur + dr
            if (nc in 0 until cols && nr in 0 until rows) out.add(nr * cols + nc)
        }
        return out
    }

    /**
     * The way the guest would go if width did not matter, drawn when no route fits. Cells inside or
     * touching furniture are left out, and cells too narrow for the guest cost more, so the path
     * follows the passages. The pinch is the tightest cell of the blocked stretch, moved toward the
     * middle of the gap.
     */
    fun blockedRoute(from: Pt, to: Pt): RouteResult {
        val start = cellOf(from)
        val goal = cellOf(to)
        val margin = guest.widthCm / 2
        val dist = DoubleArray(cols * rows) { Double.POSITIVE_INFINITY }
        val prev = IntArray(cols * rows) { -1 }
        val pq = PriorityQueue<Pair<Int, Double>>(compareBy { it.second })
        dist[start] = 0.0
        pq.add(start to 0.0)
        while (pq.isNotEmpty()) {
            val (u, du) = pq.poll()
            if (du > dist[u]) continue
            if (u == goal) break
            for (v in neighbours(u)) {
                if (clearance[v] < cellCm) continue
                val tight = max(0.0, margin - clearance[v]) / margin
                val step = hypot((v % cols - u % cols).toDouble(), (v / cols - u / cols).toDouble()) * cellCm
                val nd = du + step * (1 + 20 * tight)
                if (nd < dist[v]) {
                    dist[v] = nd
                    prev[v] = u
                    pq.add(v to nd)
                }
            }
        }
        if (dist[goal].isInfinite()) return RouteResult(false, emptyList(), 0.0, 0.0, 0)
        val cells = mutableListOf<Int>()
        var cur = goal
        while (cur != -1) {
            cells.add(cur)
            cur = prev[cur]
        }
        cells.reverse()
        var p = cells.filter { blocked[it] }.minByOrNull { clearance[it] } ?: cells.minByOrNull { clearance[it] } ?: start
        repeat((margin / cellCm).toInt()) {
            val n = neighbours(p).maxByOrNull { clearance[it] } ?: return@repeat
            if (clearance[n] > clearance[p] + 1e-6 && clearance[n] < margin) p = n
        }
        return RouteResult(
            false, simplify(cells, freeOnly = false).map { centre(it % cols, it / cols) }, dist[goal], clearance[p], 0,
            pinch = centre(p % cols, p / cols), gapCm = 2 * clearance[p],
        )
    }

    private fun tightestTurn(cells: List<Int>): Int? {
        val need = guest.turningDiameterCm / 2
        return turnPoints(cells).filter { bestClearanceNear(cells[it]) < need - cellCm / 2 }.minByOrNull { bestClearanceNear(cells[it]) }?.let { cells[it] }
    }

    /**
     * Cells with less free space than the turning radius cost more to cross, so the route keeps to the
     * open middle of a passage where a turn can fit, instead of hugging furniture.
     */
    private fun costFactor(i: Int): Double {
        val need = guest.turningDiameterCm / 2
        if (need <= 0.0) return 1.0
        val short = max(0.0, need - clearance[i]) / need
        return 1.0 + CLEARANCE_WEIGHT * short
    }

    /**
     * Points along the route where the direction of travel changes by more than [TURN_ANGLE_DEG].
     * Headings are measured over a stretch of about [HEADING_SPAN_CM], so the staircase steps of a
     * diagonal grid path do not count as turns. A change that happens within [END_MARGIN_CM] of
     * the start or the end is left out: there the guest sets off or pulls in beside the seat, and the
     * seat approach is checked separately.
     */
    private fun turnPoints(cells: List<Int>): List<Int> {
        val pts = cells.map { centre(it % cols, it / cols) }
        val n = pts.size
        if (n < 3) return emptyList()
        val arc = DoubleArray(n)
        for (i in 1 until n) arc[i] = arc[i - 1] + hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
        val total = arc[n - 1]
        val span = HEADING_SPAN_CM
        fun heading(a: Int, b: Int) = Math.toDegrees(Math.atan2(pts[b].y - pts[a].y, pts[b].x - pts[a].x))
        val raw = mutableListOf<Int>()
        for (i in 1 until n - 1) {
            var a = i
            while (a > 0 && arc[i] - arc[a] < span) a--
            var b = i
            while (b < n - 1 && arc[b] - arc[i] < span) b++
            if (a == i || b == i) continue
            var diff = heading(i, b) - heading(a, i)
            while (diff > 180) diff -= 360
            while (diff < -180) diff += 360
            if (kotlin.math.abs(diff) > TURN_ANGLE_DEG) raw.add(i)
        }
        // Group neighbouring flagged points into one turn, kept at the middle of the group.
        val turns = mutableListOf<Int>()
        var k = 0
        while (k < raw.size) {
            var j = k
            while (j + 1 < raw.size && arc[raw[j + 1]] - arc[raw[j]] <= span) j++
            turns.add(raw[(k + j) / 2])
            k = j + 1
        }
        val margin = END_MARGIN_CM
        return turns.filter { arc[it] >= margin && total - arc[it] >= margin }
    }

    private fun countTurns(cells: List<Int>): Int = turnPoints(cells).size

    /**
     * The grid path rounds a corner over several cells, and the turning check reads the space where
     * the direction changes. On the smoothed path the same corner is one sharp point, which can sit a
     * cell or two closer to the wall. So each smoothed turn is checked at the widest grid-path cell
     * within [TURN_MATCH_CM] of it.
     */
    private fun widestGridCellNear(turn: Int, grid: List<Int>): Int {
        val p = centre(turn % cols, turn / cols)
        var best = turn
        for (g in grid) {
            val q = centre(g % cols, g / cols)
            if (hypot(q.x - p.x, q.y - p.y) <= TURN_MATCH_CM && clearance[g] > clearance[best]) best = g
        }
        return best
    }

    /** At each real turn, the guest needs turning space: free radius of half the turning diameter.
     *  The space at a turn is the best free radius within one grid step of it. */
    private fun turnsFit(cells: List<Int>): Boolean {
        val need = guest.turningDiameterCm / 2
        return turnPoints(cells).all { bestClearanceNear(cells[it]) >= need - cellCm / 2 }
    }

    private fun bestClearanceNear(cell: Int): Double {
        var best = clearance[cell]
        for (n in neighbours(cell)) best = max(best, clearance[n])
        return best
    }
}

internal fun distanceToPolygon(p: Pt, poly: List<Pt>): Double {
    var best = Double.POSITIVE_INFINITY
    for (i in poly.indices) {
        val a = poly[i]
        val b = poly[(i + 1) % poly.size]
        best = minOf(best, distanceToSegment(p, a, b))
    }
    return if (insidePolygon(p, poly)) 0.0 else best
}

private fun distanceToSegment(p: Pt, a: Pt, b: Pt): Double {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val len2 = dx * dx + dy * dy
    val t = if (len2 == 0.0) 0.0 else max(0.0, minOf(1.0, ((p.x - a.x) * dx + (p.y - a.y) * dy) / len2))
    return hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
}

private fun insidePolygon(p: Pt, poly: List<Pt>): Boolean {
    var inside = false
    var j = poly.size - 1
    for (i in poly.indices) {
        val a = poly[i]
        val b = poly[j]
        if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) inside = !inside
        j = i
    }
    return inside
}
