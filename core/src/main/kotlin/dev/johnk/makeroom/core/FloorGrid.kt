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

    fun isFree(p: Pt) = !blocked[cellOf(p)]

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
                val nd = du + hypot(dc.toDouble(), dr.toDouble()) * cellCm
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
        val turns = countTurns(cells)
        var minClear = Double.POSITIVE_INFINITY
        for (i in cells) minClear = minOf(minClear, clearance[i])
        if (turns > 0 && !turnsFit(cells)) return RouteResult(false, cells.map { centre(it % cols, it / cols) }, dist[goal], minClear, turns)
        return RouteResult(true, cells.map { centre(it % cols, it / cols) }, dist[goal], minClear, turns)
    }

    private class Run(val dx: Int, val dy: Int, val cells: MutableList<Int>)

    /** Groups the cell path into straight runs, dropping runs shorter than 15 cm as grid jitter. */
    private fun runs(cells: List<Int>): List<Run> {
        val out = mutableListOf<Run>()
        for (i in 1 until cells.size) {
            val dx = (cells[i] % cols) - (cells[i - 1] % cols)
            val dy = (cells[i] / cols) - (cells[i - 1] / cols)
            val last = out.lastOrNull()
            if (last != null && last.dx == dx && last.dy == dy) last.cells.add(cells[i])
            else out.add(Run(dx, dy, mutableListOf(cells[i - 1], cells[i])))
        }
        val minCells = (15.0 / cellCm).toInt()
        var changed = true
        while (changed && out.size > 1) {
            changed = false
            for (i in out.indices) {
                if (out[i].cells.size - 1 < minCells && out.size > 1) {
                    out.removeAt(i)
                    changed = true
                    break
                }
            }
            // Merge neighbours that now share a direction.
            var j = 1
            while (j < out.size) {
                if (out[j].dx == out[j - 1].dx && out[j].dy == out[j - 1].dy) {
                    out[j - 1].cells.addAll(out[j].cells.drop(1))
                    out.removeAt(j)
                } else j++
            }
        }
        return out
    }

    private fun countTurns(cells: List<Int>): Int = max(0, runs(cells).size - 1)

    /** At each real turn, the guest needs turning space: free radius of half the turning diameter. */
    private fun turnsFit(cells: List<Int>): Boolean {
        val need = guest.turningDiameterCm / 2
        val rs = runs(cells)
        for (i in 1 until rs.size) {
            val joint = rs[i].cells.first()
            if (clearance[joint] < need) return false
        }
        return true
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
