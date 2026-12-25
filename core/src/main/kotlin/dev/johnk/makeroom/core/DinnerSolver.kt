package dev.johnk.makeroom.core

import kotlin.math.abs

/** A change to one chair. */
sealed class ChairChange {
    abstract val chairId: String

    /** Ask the person in this chair to keep it tucked in during the meal. Nobody stands up. */
    data class KeepTucked(override val chairId: String) : ChairChange()

    /** Slide this chair sideways along the table by [shiftCm]. */
    data class Shift(override val chairId: String, val shiftCm: Double) : ChairChange()
}

data class MomentCheck(
    val moment: Moment,
    val toSeat: RouteResult,
    val backToDoor: RouteResult,
    /** True when a clear space the guest's width by length fits beside the chosen seat. */
    val seatSpaceFits: Boolean = true,
) {
    val ok: Boolean get() = toSeat.found && backToDoor.found
    val minClearanceCm: Double get() = minOf(toSeat.minClearanceCm, backToDoor.minClearanceCm)
}

data class Plan(
    val changes: List<ChairChange>,
    val checks: List<MomentCheck>,
) {
    val peopleAsked: Int get() = changes.count { it is ChairChange.KeepTucked }
    val totalShiftCm: Double get() = changes.filterIsInstance<ChairChange.Shift>().sumOf { abs(it.shiftCm) }
    val works: Boolean get() = checks.all { it.ok }
    val minClearanceCm: Double get() = checks.minOf { it.minClearanceCm }
}

data class DinnerResult(
    val seatId: String,
    /** Layout as it is, with every occupied chair pulled out mid-meal. */
    val current: Plan,
    /** Best plan found, or null if no plan within the limits works. */
    val best: Plan?,
    val plansTried: Int,
    /** The best working plan for each number of people asked, fewest people first. */
    val ranked: List<Plan> = emptyList(),
)

private val noRoute = RouteResult(false, emptyList(), 0.0, 0.0, 0)

class DinnerSolver(private val room: Room, private val guest: GuestProfile, private val cellCm: Double = 5.0) {

    fun seatPoint(chair: Chair): Pt = chair.centre

    private val memo = HashMap<Pair<String, List<List<Pt>>>, MomentCheck>()
    private val gridMemo = HashMap<List<List<Pt>>, FloorGrid>()

    /**
     * Checks the route to [seat] and back at [moment]. With [explain], a blocked route also carries
     * the way the guest would go and its tightest point, for drawing. The plan search leaves
     * [explain] off so it stays fast.
     */
    fun check(moment: Moment, seat: Chair, changes: List<ChairChange>, explain: Boolean = false): MomentCheck {
        val tucked = changes.filterIsInstance<ChairChange.KeepTucked>().map { it.chairId }.toSet()
        val shifts = changes.filterIsInstance<ChairChange.Shift>().associate { it.chairId to it.shiftCm }
        val polys = mutableListOf<List<Pt>>()
        polys.add(footprint(room.table.centre, room.table.widthCm, room.table.depthCm, room.table.rotationDeg))
        room.obstacles.forEach { polys.add(footprint(it.centre, it.widthCm, it.depthCm, it.rotationDeg)) }
        for (ch in room.chairs) {
            if (ch.id == seat.id) continue
            val m = if (ch.id in tucked) Moment.SEATED else moment
            polys.add(chairFootprint(ch, m, shifts[ch.id] ?: 0.0))
        }
        val grid = gridMemo.getOrPut(polys) { FloorGrid(room, guest, cellCm).also { it.block(polys) } }
        // Arrival and Seated share one layout, and so do Mid-meal and Return.
        val memoKey = seat.id to polys
        if (!explain) memo[memoKey]?.let { return it.copy(moment = moment) }
        val approach = approachPoint(seat, grid)
        val spaceFits = approach != null && seatSpaceFits(seat, approach, polys)
        if (!explain) {
            val result = if (approach == null) MomentCheck(moment, noRoute, noRoute)
            else MomentCheck(moment, grid.route(room.entrance, approach), grid.route(approach, room.entrance).withDoorAndSeatEnds(), spaceFits)
            memo[memoKey] = result
            return result
        }
        val away = rotate(Pt(0.0, 1.0), seat.facingDeg)
        val back = seat.depthCm / 2 + guest.widthCm / 2
        val stop = approach ?: Pt(seat.centre.x + away.x * back, seat.centre.y + away.y * back)
        fun go(a: Pt, b: Pt): RouteResult = grid.route(a, b).let { if (it.found || it.path.isNotEmpty()) it else grid.blockedRoute(a, b) }
        return MomentCheck(moment, go(room.entrance, stop), go(stop, room.entrance).withDoorAndSeatEnds(), spaceFits)
    }

    /**
     * Checks a clear space the guest's width by length at the seat stop, lined up with the chair:
     * the width runs along the table edge and the length runs away from the table. Every corner and
     * edge midpoint of the rectangle must be clear of the raw furniture, chairs and walls.
     */
    private fun seatSpaceFits(seat: Chair, stop: Pt, polys: List<List<Pt>>): Boolean {
        val away = rotate(Pt(0.0, 1.0), seat.facingDeg)
        val side = rotate(Pt(1.0, 0.0), seat.facingDeg)
        val hw = guest.widthCm / 2
        val hl = guest.lengthCm / 2
        for (u in listOf(-1.0, 0.0, 1.0)) for (v in listOf(-1.0, 0.0, 1.0)) {
            if (u == 0.0 && v == 0.0) continue
            val p = Pt(stop.x + side.x * u * hw + away.x * v * hl, stop.y + side.y * u * hw + away.y * v * hl)
            if (p.x < 0 || p.y < 0 || p.x > room.widthCm || p.y > room.depthCm) return false
            for (poly in polys) if (distanceToPolygon(p, poly) <= 0.0) return false
        }
        return true
    }

    /**
     * Where the guest stops beside the chosen seat: the nearest free spot behind the chair,
     * or to either side if the space behind is taken by a wall or furniture.
     */
    private fun approachPoint(seat: Chair, grid: FloorGrid): Pt? {
        val away = rotate(Pt(0.0, 1.0), seat.facingDeg)
        val side = rotate(Pt(1.0, 0.0), seat.facingDeg)
        val back = seat.depthCm / 2 + guest.widthCm / 2
        val lateral = seat.widthCm / 2 + guest.widthCm / 2
        val candidates = listOf(
            Pt(seat.centre.x + away.x * back, seat.centre.y + away.y * back),
            Pt(seat.centre.x + side.x * lateral, seat.centre.y + side.y * lateral),
            Pt(seat.centre.x - side.x * lateral, seat.centre.y - side.y * lateral),
            Pt(seat.centre.x + away.x * (back + 20), seat.centre.y + away.y * (back + 20)),
        )
        return candidates.firstOrNull { grid.isFree(it) }
    }

    fun solve(seatId: String): DinnerResult {
        val seat = room.chairs.first { it.id == seatId }
        val others = room.chairs.filter { it.id != seatId && it.occupied }
        val current = Plan(emptyList(), Moment.entries.map { check(it, seat, emptyList()) })

        val candidates = mutableListOf<List<ChairChange>>()
        candidates.add(emptyList())
        // Plans that ask people to keep chairs tucked: every subset, ranked later by how many people.
        val n = others.size
        for (mask in 1 until (1 shl n)) {
            candidates.add(others.filterIndexed { i, _ -> (mask shr i) and 1 == 1 }.map { ChairChange.KeepTucked(it.id) })
        }
        // Sideways shifts of single chairs.
        for (ch in others) {
            var s = 5.0
            while (s <= ch.maxShiftCm) {
                candidates.add(listOf(ChairChange.Shift(ch.id, s)))
                candidates.add(listOf(ChairChange.Shift(ch.id, -s)))
                s += 5.0
            }
        }

        var best: Plan? = null
        val byPeople = sortedMapOf<Int, Plan>()
        for (c in candidates) {
            val plan = Plan(c, Moment.entries.map { check(it, seat, c) })
            if (!plan.works) continue
            if (best == null || better(plan, best)) best = plan
            val k = plan.peopleAsked
            val old = byPeople[k]
            if (old == null || better(plan, old)) byPeople[k] = plan
        }
        return DinnerResult(seatId, current, best, candidates.size, byPeople.values.toList())
    }

    /** Fewer people asked first, then less furniture movement, then more spare clearance. */
    private fun better(a: Plan, b: Plan): Boolean {
        if (a.peopleAsked != b.peopleAsked) return a.peopleAsked < b.peopleAsked
        if (a.totalShiftCm != b.totalShiftCm) return a.totalShiftCm < b.totalShiftCm
        return a.minClearanceCm > b.minClearanceCm
    }
}
