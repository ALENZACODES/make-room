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
    private val grids = HashMap<List<List<Pt>>, FloorGrid>()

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
        val grid = grids.getOrPut(polys) { FloorGrid(room, guest, cellCm).also { it.block(polys) } }
        val blocked = mutableListOf<Pair<Int, Int>>()
        for (r in 0 until grid.rows) for (c in 0 until grid.cols) if (grid.isBlocked(c, r)) blocked.add(c to r)
        val seat = room.chairs.first { it.id == seatId }
        return SceneSnapshot(
            moment = moment,
            withPlan = withPlan,
            chairs = placements,
            check = solver.check(moment, seat, applied, explain = true),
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

enum class BoxKind { FLOOR, TABLE, FURNITURE, CHAIR, CHAIR_BACK, GUEST_SEAT, KEPT_TUCKED, ROUTE, BLOCKED_ROUTE, PINCH }

/**
 * A box for the 3D model, in metres. x runs across the room, y is up, and z runs away from the door
 * wall. [rotationDeg] turns the box about the vertical axis, the same way as the chair facing.
 */
data class Box3(
    val id: String,
    val kind: BoxKind,
    val cx: Double,
    val cy: Double,
    val cz: Double,
    val sx: Double,
    val sy: Double,
    val sz: Double,
    val rotationDeg: Double = 0.0,
)

/** Heights used for the model, in centimetres. Design values for the drawing, not measured furniture. */
object ModelHeights {
    const val FLOOR_CM = 2.0
    const val TABLE_TOP_CM = 75.0
    const val TABLE_THICKNESS_CM = 4.0
    const val FURNITURE_CM = 85.0
    const val SEAT_CM = 45.0
    const val SEAT_THICKNESS_CM = 6.0
    const val BACK_TOP_CM = 90.0
    const val BACK_THICKNESS_CM = 5.0
    const val ROUTE_CM = 1.5
}

/**
 * The scene as boxes for a 3D model. [scale] 0.1 gives a 1:10 tabletop model centred on the room;
 * [scale] 1.0 with [origin] at the doorway gives a life-size model with the doorway at the origin.
 */
fun SceneSnapshot.boxes(
    room: Room,
    scale: Double = 0.1,
    origin: Pt = Pt(room.widthCm / 2, room.depthCm / 2),
    routeWidthCm: Double = 10.0,
): List<Box3> {
    val m = scale / 100.0
    fun box(id: String, kind: BoxKind, c: Pt, bottomCm: Double, w: Double, d: Double, h: Double, rot: Double = 0.0) =
        Box3(id, kind, (c.x - origin.x) * m, (bottomCm + h / 2) * m, -(c.y - origin.y) * m, w * m, h * m, d * m, rot)
    val out = mutableListOf<Box3>()
    out += box("floor", BoxKind.FLOOR, Pt(room.widthCm / 2, room.depthCm / 2), -ModelHeights.FLOOR_CM, room.widthCm, room.depthCm, ModelHeights.FLOOR_CM)
    out += box(
        "table", BoxKind.TABLE, room.table.centre, ModelHeights.TABLE_TOP_CM - ModelHeights.TABLE_THICKNESS_CM,
        room.table.widthCm, room.table.depthCm, ModelHeights.TABLE_THICKNESS_CM, room.table.rotationDeg,
    )
    // Table legs.
    val legIn = 8.0
    val legXs = listOf(room.table.centre.x - room.table.widthCm / 2 + legIn, room.table.centre.x + room.table.widthCm / 2 - legIn)
    val legYs = listOf(room.table.centre.y - room.table.depthCm / 2 + legIn, room.table.centre.y + room.table.depthCm / 2 - legIn)
    for ((i, x) in legXs.withIndex()) for ((j, y) in legYs.withIndex()) {
        out += box("leg$i$j", BoxKind.TABLE, Pt(x, y), 0.0, 5.0, 5.0, ModelHeights.TABLE_TOP_CM - ModelHeights.TABLE_THICKNESS_CM)
    }
    room.obstacles.forEach { out += box(it.id, BoxKind.FURNITURE, it.centre, 0.0, it.widthCm, it.depthCm, ModelHeights.FURNITURE_CM, it.rotationDeg) }
    chairs.forEach { cp ->
        val kind = when {
            cp.isGuestSeat -> BoxKind.GUEST_SEAT
            cp.keptTucked -> BoxKind.KEPT_TUCKED
            else -> BoxKind.CHAIR
        }
        val ch = cp.chair
        out += box(ch.id, kind, cp.centre, ModelHeights.SEAT_CM - ModelHeights.SEAT_THICKNESS_CM, ch.widthCm, ch.depthCm, ModelHeights.SEAT_THICKNESS_CM, ch.facingDeg)
        // Four legs and a backrest on the side away from the table.
        val away = rotate(Pt(0.0, 1.0), ch.facingDeg)
        val side = rotate(Pt(1.0, 0.0), ch.facingDeg)
        val lx = ch.widthCm / 2 - 3.0
        val lz = ch.depthCm / 2 - 3.0
        var k = 0
        for (a in listOf(-1.0, 1.0)) for (b in listOf(-1.0, 1.0)) {
            val c = Pt(cp.centre.x + side.x * a * lx + away.x * b * lz, cp.centre.y + side.y * a * lx + away.y * b * lz)
            out += box(ch.id + "-leg" + k, kind, c, 0.0, 4.0, 4.0, ModelHeights.SEAT_CM - ModelHeights.SEAT_THICKNESS_CM)
            k++
        }
        val backOff = ch.depthCm / 2 - ModelHeights.BACK_THICKNESS_CM / 2
        val bc = Pt(cp.centre.x + away.x * backOff, cp.centre.y + away.y * backOff)
        out += box(
            ch.id + "-back", if (kind == BoxKind.CHAIR) BoxKind.CHAIR_BACK else kind, bc, ModelHeights.SEAT_CM,
            ch.widthCm, ModelHeights.BACK_THICKNESS_CM, ModelHeights.BACK_TOP_CM - ModelHeights.SEAT_CM, ch.facingDeg,
        )
    }
    val kind = if (check.ok) BoxKind.ROUTE else BoxKind.BLOCKED_ROUTE
    val step = maxOf(1, (routeWidthCm / cellCm / 2).toInt())
    check.toSeat.path.forEachIndexed { i, p ->
        if (i % step == 0) out += box("route$i", kind, p, 0.0, routeWidthCm, routeWidthCm, ModelHeights.ROUTE_CM)
    }
    check.toSeat.pinch?.let { p ->
        out += box("pinch", BoxKind.PINCH, p, 0.0, routeWidthCm * 2, routeWidthCm * 2, ModelHeights.ROUTE_CM * 1.5)
    }
    return out
}

/**
 * The Move Sheet as a few short lines: who is asked, what they keep tucked in, how many moments
 * are open, whether turning space is still limited, and how many plans were checked.
 */
fun moveSheetSummary(result: DinnerResult): List<String> {
    val out = mutableListOf<String>()
    val best = result.best
    fun list(ids: List<String>) = when (ids.size) {
        0 -> ""
        1 -> ids[0]
        else -> ids.dropLast(1).joinToString(", ") + " and " + ids.last()
    }
    fun turningTight(plan: Plan) = plan.checks.any {
        !it.toSeat.turnAtDoorFits || !it.toSeat.turnAtSeatFits || !it.backToDoor.turnAtDoorFits || !it.backToDoor.turnAtSeatFits || !it.seatSpaceFits
    }
    if (result.current.works) {
        out.add("Nothing needs to change.")
        out.add("4 of 4 moments open.")
        if (turningTight(result.current)) out.add("Turning space remains limited.")
        return out
    }
    if (best == null) {
        out.add("No plan within the limits opens the route for this seat.")
        out.add(result.plansTried.toString() + " plans evaluated.")
        return out
    }
    val n = best.peopleAsked
    out.add(n.toString() + (if (n == 1) " person." else " people.") + " Nobody gets up.")
    val tucked = best.changes.filterIsInstance<ChairChange.KeepTucked>().map { it.chairId }
    if (tucked.isNotEmpty()) out.add("Keep " + list(tucked) + " tucked in.")
    best.changes.filterIsInstance<ChairChange.Shift>().forEach { out.add(MoveSheetText.line(it) + ".") }
    val open = best.checks.count { it.ok }
    out.add(open.toString() + " of " + best.checks.size + " moments open.")
    val fewest = best.peopleAsked
    if (fewest > 0 && result.ranked.none { it.peopleAsked < fewest }) {
        out.add(
            if (fewest == 1) "No plan that asks nobody opens every moment."
            else "No plan that asks fewer than " + fewest + " people opens every moment."
        )
    }
    if (turningTight(best)) out.add("Turning space remains limited.")
    out.add(result.plansTried.toString() + " plans evaluated.")
    return out
}
