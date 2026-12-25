package dev.johnk.makeroom.core

import kotlin.math.cos
import kotlin.math.sin

/** A point on the floor, in centimetres. x runs across the room, y runs from the entrance wall. */
data class Pt(val x: Double, val y: Double)

/** Space the guest needs to move through the room. All values in centimetres, all editable. */
data class GuestProfile(
    val widthCm: Double,
    val lengthCm: Double,
    val turningDiameterCm: Double,
) {
    init {
        require(widthCm > 0 && lengthCm > 0 && turningDiameterCm > 0)
    }
}

enum class ChairState { TUCKED, PULLED_OUT }

/** A chair at a table. The chair faces the table centre side given by [facingDeg]. */
data class Chair(
    val id: String,
    val centre: Pt,
    val widthCm: Double = 45.0,
    val depthCm: Double = 50.0,
    val facingDeg: Double = 0.0,
    val occupied: Boolean = true,
    val state: ChairState = ChairState.TUCKED,
    /** How far the chair slides back from the table when pulled out. */
    val pullOutCm: Double = 40.0,
    /** Largest sideways shift a plan may apply to this chair. */
    val maxShiftCm: Double = 20.0,
)

data class Rect(val id: String, val centre: Pt, val widthCm: Double, val depthCm: Double, val rotationDeg: Double = 0.0)

data class Room(
    val id: String,
    val name: String = id,
    val widthCm: Double,
    val depthCm: Double,
    val entrance: Pt,
    val table: Rect,
    val chairs: List<Chair>,
    val obstacles: List<Rect> = emptyList(),
)

enum class Moment(val label: String) {
    ARRIVAL("Arrival"),
    SEATED("Seated"),
    MID_MEAL("Mid-meal"),
    RETURN("Return"),
}

/** Chair state at each moment of the dinner. */
fun chairStateAt(moment: Moment): ChairState =
    when (moment) {
        Moment.ARRIVAL -> ChairState.TUCKED
        Moment.SEATED -> ChairState.TUCKED
        Moment.MID_MEAL -> ChairState.PULLED_OUT
        Moment.RETURN -> ChairState.PULLED_OUT
    }

internal fun rotate(p: Pt, deg: Double): Pt {
    val r = Math.toRadians(deg)
    return Pt(p.x * cos(r) - p.y * sin(r), p.x * sin(r) + p.y * cos(r))
}

/** Corners of a rectangle footprint, counter-clockwise. */
fun footprint(centre: Pt, widthCm: Double, depthCm: Double, rotationDeg: Double): List<Pt> {
    val hw = widthCm / 2
    val hd = depthCm / 2
    return listOf(Pt(-hw, -hd), Pt(hw, -hd), Pt(hw, hd), Pt(-hw, hd)).map {
        val q = rotate(it, rotationDeg)
        Pt(q.x + centre.x, q.y + centre.y)
    }
}

/** Where a chair sits at a given moment, including a sideways shift from a plan. */
fun chairFootprint(chair: Chair, moment: Moment, shiftCm: Double = 0.0): List<Pt> {
    val back = if (chairStateAt(moment) == ChairState.PULLED_OUT && chair.occupied) chair.pullOutCm else 0.0
    // Facing direction points away from the table, so pulling out moves the chair along it.
    val away = rotate(Pt(0.0, 1.0), chair.facingDeg)
    val side = rotate(Pt(1.0, 0.0), chair.facingDeg)
    val c = Pt(
        chair.centre.x + away.x * back + side.x * shiftCm,
        chair.centre.y + away.y * back + side.y * shiftCm,
    )
    return footprint(c, chair.widthCm, chair.depthCm, chair.facingDeg)
}
