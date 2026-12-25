package dev.johnk.makeroom.ui

import dev.johnk.makeroom.core.Pt
import dev.johnk.makeroom.core.Room
import dev.johnk.makeroom.core.SceneSnapshot
import dev.johnk.makeroom.core.drawnPath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan

/**
 * Dimensions and heights are full-size centimetres.
 * Up is the vertical centre of each box.
 *
 * Small differences in height keep floor markings separate.
 */
internal enum class Layer3D(
    val hex: String,
    val up: Double,
    val height: Double = 0.2,
) {
    WALL("#E0E5EB", 15.0, 30.0),
    BAND("#7899C7", 0.4),
    OUT("#011F5B", 1.0),
    BACK("#011F5B", 1.3),
    BLOCKED("#990000", 1.6),
    HALO("#FFFFFF", 1.9),
    RING("#990000", 2.2),
}

/**
 * A rectangular piece lying in the room's floor coordinate system.
 *
 * Length runs along local X.
 * Width runs across the strip.
 * Yaw is the rotation in degrees.
 */
internal data class FloorPiece(
    val layer: Layer3D,
    val centre: Pt,
    val length: Double,
    val width: Double,
    val yaw: Double = 0.0,
)

/**
 * The walls follow the same outside edges as the canvas.
 * The entrance wall has a clear opening of 90 cm.
 */
internal fun Room.modelWalls(): List<FloorPiece> {
    val walls = mutableListOf<FloorPiece>()

    val w = widthCm
    val d = depthCm
    val thickness = 6.0

    val doorWidth = 90.0.coerceIn(1.0, w)
    val half = doorWidth / 2.0

    val doorCentre = entrance.x.coerceIn(
        half,
        w - half,
    )

    val left = doorCentre - half
    val right = doorCentre + half

    fun wall(
        x0: Double,
        y0: Double,
        x1: Double,
        y1: Double,
    ) {
        if (x1 <= x0 || y1 <= y0) return

        walls += FloorPiece(
            layer = Layer3D.WALL,
            centre = Pt(
                (x0 + x1) / 2.0,
                (y0 + y1) / 2.0,
            ),
            length = x1 - x0,
            width = y1 - y0,
        )
    }

    // Left, right and rear walls.
    wall(
        -thickness,
        -thickness,
        0.0,
        d + thickness,
    )

    wall(
        w,
        -thickness,
        w + thickness,
        d + thickness,
    )

    wall(
        0.0,
        d,
        w,
        d + thickness,
    )

    // Nothing spans the doorway.
    wall(
        0.0,
        -thickness,
        left,
        0.0,
    )

    wall(
        right,
        -thickness,
        w,
        0.0,
    )

    return walls
}

/**
 * Remove repeated points and combine consecutive straight runs.
 * Preserve turns and changes of direction.
 */
private fun routeCorners(
    path: List<Pt>,
): List<Pt> {
    val out = mutableListOf<Pt>()

    for (p in path) {
        val b = out.lastOrNull()

        if (b == p) continue

        if (b != null && out.size >= 2) {
            val a = out[out.size - 2]

            val ux = b.x - a.x
            val uy = b.y - a.y
            val vx = p.x - b.x
            val vy = p.y - b.y

            val cross = ux * vy - uy * vx
            val dot = ux * vx + uy * vy

            if (abs(cross) < 0.0000001 && dot > 0.0) {
                out.removeAt(out.lastIndex)
            }
        }

        out += p
    }

    return out
}

/**
 * Find the fractions along a segment where it crosses
 * horizontal or vertical grid boundaries.
 */
private fun gridCrossings(
    a: Pt,
    b: Pt,
    cellCm: Double,
): List<Double> {
    val cuts = sortedSetOf(0.0, 1.0)

    fun axis(
        from: Double,
        to: Double,
    ) {
        if (from == to) return

        val first = floor(
            minOf(from, to) / cellCm,
        ).toInt() + 1

        val end = ceil(
            maxOf(from, to) / cellCm,
        ).toInt()

        for (k in first until end) {
            val fraction = (k * cellCm - from) / (to - from)

            if (fraction > 0.0 && fraction < 1.0) {
                cuts += fraction
            }
        }
    }

    axis(a.x, b.x)
    axis(a.y, b.y)

    return cuts.toList()
}

/**
 * Generate the route, full-width guest band and pinch marker.
 */
internal fun SceneSnapshot.modelMarks(
    guestWidthCm: Double,
): List<FloorPiece> {
    val pieces = mutableListOf<FloorPiece>()

    val blocked: Set<Pair<Int, Int>> =
        if (check.ok) {
            emptySet()
        } else {
            blockedCells.toHashSet()
        }

    // Avoid painting identical guest bands twice when the
    // return route follows the outbound route in reverse.
    val covered = mutableSetOf<Pair<Pt, Pt>>()

    val ribbonWidthCm = 14.0

    fun cellAt(p: Pt): Pair<Int, Int> =
        floor(p.x / cellCm).toInt() to
            floor(p.y / cellCm).toInt()

    val legs = listOf(
        check.toSeat,
        check.backToDoor,
    )

    for ((legIndex, leg) in legs.withIndex()) {
        val path = routeCorners(drawnPath(leg, this.blockedCells, this.cellCm))
        val pinchCell = leg.pinch?.let { cellAt(it) }

        var walked = 0.0

        for (i in 0 until path.lastIndex) {
            val a = path[i]
            val b = path[i + 1]

            val dx = b.x - a.x
            val dy = b.y - a.y

            val length = hypot(dx, dy)

            if (length <= 0.0000001) continue

            // Positive room Y becomes negative model Z.
            val yaw = Math.toDegrees(
                atan2(dy, dx),
            )

            fun pointAt(distance: Double): Pt =
                Pt(
                    a.x + dx * distance / length,
                    a.y + dy * distance / length,
                )

            fun strip(
                layer: Layer3D,
                width: Double,
                from: Double,
                to: Double,
            ) {
                if (to - from <= 0.0000001) return

                pieces += FloorPiece(
                    layer = layer,
                    centre = pointAt((from + to) / 2.0),
                    length = to - from,
                    width = width,
                    yaw = yaw,
                )
            }

            // Extend interior ends so turns have no open seams.
            // Keep the actual start and finish positions intact.
            fun joinedStrip(
                layer: Layer3D,
                width: Double,
            ) {
                val start = if (i == 0) {
                    0.0
                } else {
                    -width / 2.0
                }

                val end = if (i + 1 == path.lastIndex) {
                    length
                } else {
                    length + width / 2.0
                }

                strip(
                    layer,
                    width,
                    start,
                    end,
                )
            }

            val freshSegment =
                (b to a) !in covered && covered.add(a to b)

            if (freshSegment) {
                joinedStrip(
                    Layer3D.BAND,
                    guestWidthCm,
                )
            }

            if (legIndex == 1 && check.ok) {
                // A 16 cm dash followed by a 10 cm gap.
                // Continue the spacing across changes of direction.
                var start = -(walked % 26.0)

                while (start < length) {
                    strip(
                        layer = Layer3D.BACK,
                        width = ribbonWidthCm,
                        from = maxOf(0.0, start),
                        to = minOf(length, start + 16.0),
                    )

                    start += 26.0
                }
            } else if (freshSegment) {
                joinedStrip(
                    Layer3D.OUT,
                    ribbonWidthCm,
                )
            }

            walked += length

            if (leg.found) continue

            // A failed leg is drawn red along its whole length, so the blocked route reads as blocked
            // even where the gap is only too narrow and no cell is fully blocked.
            joinedStrip(
                Layer3D.BLOCKED,
                ribbonWidthCm + 4.0,
            )
            continue

            // Inspect only the failed leg.
            // Split it at grid boundaries so a blocked section
            // does not colour the entire route red.
            val cuts = gridCrossings(
                a,
                b,
                cellCm,
            )

            var redFrom = -1.0

            for (j in 0 until cuts.lastIndex) {
                val from = cuts[j]
                val to = cuts[j + 1]

                val middle = pointAt(
                    (from + to) * length / 2.0,
                )

                val cell = cellAt(middle)

                // A narrow gap can block the guest without any cell being fully blocked,
                // so the stretch around the pinch counts as the blocked segment too.
                val nearPinch = leg.pinch?.let { kotlin.math.hypot(middle.x - it.x, middle.y - it.y) <= 40.0 } ?: false
                val isBlocked =
                    cell in blocked ||
                        (pinchCell != null && cell == pinchCell) ||
                        nearPinch

                if (isBlocked) {
                    if (redFrom < 0.0) {
                        redFrom = from
                    }
                } else if (redFrom >= 0.0) {
                    strip(
                        layer = Layer3D.BLOCKED,
                        width = ribbonWidthCm,
                        from = redFrom * length,
                        to = from * length,
                    )

                    redFrom = -1.0
                }
            }

            if (redFrom >= 0.0) {
                strip(
                    layer = Layer3D.BLOCKED,
                    width = ribbonWidthCm,
                    from = redFrom * length,
                    to = length,
                )
            }
        }
    }

    // Use exactly the same failed-leg selection as the canvas.
    blockedLeg()?.pinch?.let { centre ->
        addPinchRing(
            pieces,
            centre,
        )
    }

    return pieces
}

/**
 * Approximate the circular marker with 24 tangent boxes.
 *
 * The red ring has a 10.5 cm outer radius and a 6.5 cm
 * inner radius. A white border keeps it visible over the route.
 */
private fun addPinchRing(
    pieces: MutableList<FloorPiece>,
    centre: Pt,
) {
    val count = 24
    val radius = 8.5

    val tangentLength = 2.0 * tan(PI / count)

    for (i in 0 until count) {
        val angle = 2.0 * PI * i / count

        val p = Pt(
            centre.x + radius * cos(angle),
            centre.y + radius * sin(angle),
        )

        val yaw = Math.toDegrees(angle) + 90.0

        pieces += FloorPiece(
            layer = Layer3D.HALO,
            centre = p,
            length = 13.0 * tangentLength,
            width = 9.0,
            yaw = yaw,
        )

        pieces += FloorPiece(
            layer = Layer3D.RING,
            centre = p,
            length = 10.5 * tangentLength,
            width = 4.0,
            yaw = yaw,
        )
    }
    // An X across the pinch, above the route.
    for (deg in listOf(45.0, 135.0)) {
        pieces += FloorPiece(
            layer = Layer3D.RING,
            centre = centre,
            length = 30.0,
            width = 5.0,
            yaw = deg,
        )
    }
}
