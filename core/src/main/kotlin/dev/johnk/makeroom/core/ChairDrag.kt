package dev.johnk.makeroom.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin

/** Outcome of dragging a chair in 3D space, projected onto its tuck and slide axes. */
data class ChairDragResult(
    val chairId: String,
    val tucked: Boolean,
    val shiftCm: Double,
)

/**
 * Converts a 3D drag delta in view metres into room-floor centimetres.
 *
 * View coordinates match [Tabletop]: +x is room +x, +z is toward the doorway (room -y),
 * and the room is pitched toward the viewer by [pitchDeg] about X and scaled by [metersPerCm].
 */
fun spatialDeltaToFloorCm(
    dxMeters: Double,
    dyMeters: Double,
    dzMeters: Double,
    metersPerCm: Double,
    pitchDeg: Double,
): Pt {
    if (metersPerCm <= 0.0) return Pt(0.0, 0.0)
    val dx = dxMeters / metersPerCm
    val dy = dyMeters / metersPerCm
    val dz = dzMeters / metersPerCm
    val rad = Math.toRadians(pitchDeg)
    val sinA = sin(rad)
    val cosA = cos(rad)
    val dzFloor = -dy * sinA + dz * cosA
    return Pt(dx, -dzFloor)
}

/**
 * Projects a floor drag vector onto a chair's tuck/pull axis and sideways slide axis.
 *
 * Dragging inward past half of [Chair.pullOutCm] tucks the chair; dragging outward pulls it out.
 * Sideways motion shifts the chair within +/- [Chair.maxShiftCm], snapping cleanly to 0 or the limit.
 */
fun resolveChairDrag(
    chair: Chair,
    currentlyTucked: Boolean,
    currentShiftCm: Double,
    dragFloorDxCm: Double,
    dragFloorDyCm: Double,
): ChairDragResult {
    val away = rotate(Pt(0.0, 1.0), chair.facingDeg)
    val side = rotate(Pt(1.0, 0.0), chair.facingDeg)

    val dotAway = dragFloorDxCm * away.x + dragFloorDyCm * away.y
    val dotSide = dragFloorDxCm * side.x + dragFloorDyCm * side.y

    val startPullOut = if (currentlyTucked) 0.0 else chair.pullOutCm
    val nextPullOut = (startPullOut + dotAway).coerceIn(0.0, chair.pullOutCm)
    val tucked = nextPullOut < chair.pullOutCm * 0.5

    val maxShift = chair.maxShiftCm
    val rawShift = (currentShiftCm + dotSide).coerceIn(-maxShift, maxShift)
    val snapped = when {
        abs(rawShift) < 2.0 -> 0.0
        abs(maxShift - rawShift) < 2.0 -> maxShift
        abs(-maxShift - rawShift) < 2.0 -> -maxShift
        else -> round(rawShift)
    }

    return ChairDragResult(
        chairId = chair.id,
        tucked = tucked,
        shiftCm = snapped,
    )
}
