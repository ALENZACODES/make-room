package dev.johnk.makeroom.core

/** A chair as drawn at one moment: where it is now, and where it would be without the plan. */
data class ChairPlacement(
    val chair: Chair,
    val footprint: List<Pt>,
    val centre: Pt,
    /** True when the plan asks this person to keep the chair tucked in. */
    val keptTucked: Boolean,
    /** Sideways shift applied by the plan, in centimetres. */
    val shiftCm: Double,
    val isGuestSeat: Boolean,
)

/** Everything the Room window draws for one moment, with or without the chosen plan. */
data class SceneSnapshot(
    val moment: Moment,
    val withPlan: Boolean,
    val chairs: List<ChairPlacement>,
    val check: MomentCheck,
    /** Floor cells the guest's centre cannot reach, as [column, row] pairs on a grid of [cellCm]. */
    val blockedCells: List<Pair<Int, Int>>,
    val cols: Int,
    val rows: Int,
    val cellCm: Double,
)

/** Builds the drawn scene from the same rules the solver uses, so the picture matches the result. */
class DinnerScene(val room: Room, val guest: GuestProfile, private val cellCm: Double = 5.0) {
    private val solver = DinnerSolver(room, guest, cellCm)

    fun snapshot(moment: Moment, seatId: String, changes: List<ChairChange>, withPlan: Boolean): SceneSnapshot {
        val applied = if (withPlan) changes else emptyList()
        val tucked = applied.filterIsInstance<ChairChange.KeepTucked>().map { it.chairId }.toSet()
        val shifts = applied.filterIsInstance<ChairChange.Shift>().associate { it.chairId to it.shiftCm }
        val polys = mutableListOf<List<Pt>>()
        polys.add(footprint(room.table.centre, room.table.widthCm, room.table.depthCm, room.table.rotationDeg))
        room.obstacles.forEach { polys.add(footprint(it.centre, it.widthCm, it.depthCm, it.rotationDeg)) }
        val placements = room.chairs.map { ch ->
            val isSeat = ch.id == seatId
            val keep = !isSeat && ch.id in tucked
            val shift = if (isSeat) 0.0 else shifts[ch.id] ?: 0.0
            val m = if (keep) Moment.SEATED else moment
            val fp = chairFootprint(ch, m, shift)
            if (!isSeat) polys.add(fp)
            ChairPlacement(ch, fp, centroid(fp), keep, shift, isSeat)
        }
        val grid = FloorGrid(room, guest, cellCm)
        grid.block(polys)
        val blocked = mutableListOf<Pair<Int, Int>>()
        for (r in 0 until grid.rows) for (c in 0 until grid.cols) if (grid.isBlocked(c, r)) blocked.add(c to r)
        val seat = room.chairs.first { it.id == seatId }
        return SceneSnapshot(
            moment = moment,
            withPlan = withPlan,
            chairs = placements,
            check = solver.check(moment, seat, applied),
            blockedCells = blocked,
            cols = grid.cols,
            rows = grid.rows,
            cellCm = cellCm,
        )
    }

    private fun centroid(poly: List<Pt>) = Pt(poly.sumOf { it.x } / poly.size, poly.sumOf { it.y } / poly.size)
}

/** Plain sentences for the Move Sheet. */
object MoveSheetText {
    fun line(change: ChairChange): String =
        when (change) {
            is ChairChange.KeepTucked -> "Chair ${change.chairId} stays tucked in"
            is ChairChange.Shift -> {
                val dir = if (change.shiftCm > 0) "right" else "left"
                "Chair ${change.chairId} slides ${fmt(kotlin.math.abs(change.shiftCm))} cm to its $dir along the table"
            }
        }

    fun blockedMoments(plan: Plan): List<Moment> = plan.checks.filter { !it.ok }.map { it.moment }

    private fun fmt(v: Double): String = if (v == v.toLong().toDouble()) v.toLong().toString() else "%.1f".format(v)
}
