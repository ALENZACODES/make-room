package dev.johnk.makeroom.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import dev.johnk.makeroom.core.Pt
import dev.johnk.makeroom.core.Room
import dev.johnk.makeroom.core.RouteResult
import dev.johnk.makeroom.core.SceneSnapshot
import dev.johnk.makeroom.core.footprint
import kotlin.math.hypot

object Palette {
    val navy = Color(0xFF011F5B)
    val red = Color(0xFF990000)
    val white = Color(0xFFFFFFFF)
    val floor = Color(0xFFF4F6FA)
    val blocked = Color(0x33990000)
    val wood = Color(0xFFD9C7A3)
    val chair = Color(0xFF8C9BB8)
    val guestSeat = Color(0xFF011F5B)
    val tucked = Color(0xFF2E7D32)
    val ghost = Color(0xFF990000)
}

/**
 * Top-down view of the dining room: floor overlay of blocked cells, table, chairs, the doorway,
 * the route to the chosen seat and back, and ghost outlines where the plan moved a chair.
 */
@Composable
fun FloorPlan(
    room: Room,
    scene: SceneSnapshot,
    guestWidthCm: Double,
    showGhosts: Boolean,
    onSeatTap: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(room.id, scene) {
                detectTapGestures { tap ->
                    val t = Transform(room, size.width.toFloat(), size.height.toFloat())
                    val hit = scene.chairs.firstOrNull { cp ->
                        val c = t.toScreen(cp.centre)
                        hypot(c.x - tap.x, c.y - tap.y) <= t.scale * 32f
                    }
                    if (hit != null) onSeatTap(hit.chair.id)
                }
            },
    ) {
        val t = Transform(room, size.width, size.height)
        // Floor and walls.
        drawRect(Palette.floor, topLeft = t.toScreen(Pt(0.0, 0.0)), size = Size((room.widthCm * t.scale).toFloat(), (room.depthCm * t.scale).toFloat()))

        // Blocked cells: where the guest's centre cannot go.
        val cell = (scene.cellCm * t.scale).toFloat()
        for ((c, r) in scene.blockedCells) {
            drawRect(
                Palette.blocked,
                topLeft = t.toScreen(Pt(c * scene.cellCm, r * scene.cellCm)),
                size = Size(cell + 0.5f, cell + 0.5f),
            )
        }

        drawRect(
            Palette.navy,
            topLeft = t.toScreen(Pt(0.0, 0.0)),
            size = Size((room.widthCm * t.scale).toFloat(), (room.depthCm * t.scale).toFloat()),
            style = Stroke(width = 4f),
        )

        // Doorway in the entrance wall.
        val door = t.toScreen(room.entrance)
        drawLine(Palette.white, Offset(door.x - 45f * t.scale, t.toScreen(Pt(0.0, 0.0)).y), Offset(door.x + 45f * t.scale, t.toScreen(Pt(0.0, 0.0)).y), strokeWidth = 8f)

        // Table and other furniture.
        polygon(footprint(room.table.centre, room.table.widthCm, room.table.depthCm, room.table.rotationDeg), t, Palette.wood, Palette.navy)
        for (o in room.obstacles) {
            polygon(footprint(o.centre, o.widthCm, o.depthCm, o.rotationDeg), t, Palette.wood, Palette.navy)
            label(measurer, o.id.replaceFirstChar { it.uppercase() }, t.toScreen(o.centre), Palette.navy)
        }

        // Ghost outlines: where a chair sits without the plan, when the plan changes it.
        if (showGhosts) {
            for (cp in scene.chairs) {
                if (cp.isGuestSeat) continue
                val changed = cp.keptTucked || cp.shiftCm != 0.0
                if (!changed) continue
                val original = dev.johnk.makeroom.core.chairFootprint(cp.chair, scene.moment)
                outline(original, t, Palette.ghost)
            }
        }

        // Chairs.
        for (cp in scene.chairs) {
            val fill = when {
                cp.isGuestSeat -> Palette.guestSeat
                cp.keptTucked -> Palette.tucked
                else -> Palette.chair
            }
            polygon(cp.footprint, t, fill, Palette.navy)
            label(measurer, cp.chair.id, t.toScreen(cp.centre), if (cp.isGuestSeat || cp.keptTucked) Palette.white else Palette.navy)
        }

        // Routes: to the seat, and back to the door.
        // To the seat: navy when open, red when blocked. When blocked the path is the way the guest
        // would go, and a ring marks the tightest point.
        route(scene.check.toSeat, t, if (scene.check.ok) Palette.navy else Palette.red, dashed = false, offset = 0f)
        if (scene.check.ok && scene.moment == dev.johnk.makeroom.core.Moment.RETURN) route(scene.check.backToDoor, t, Palette.navy, dashed = true, offset = 0f)
        val blockedLeg = listOf(scene.check.toSeat, scene.check.backToDoor).firstOrNull { !it.found && it.pinch != null }
        blockedLeg?.pinch?.let { p ->
            val c = t.toScreen(p)
            drawCircle(Palette.red, radius = 16f, center = c, style = Stroke(width = 5f))
            val text = if (blockedLeg.blockedByTurn || blockedLeg.gapCm + 0.05 >= guestWidthCm) {
                "Door turn too tight · " + cmText(blockedLeg.doorTurnCm) + " cm available"
            } else {
                cmText(blockedLeg.gapCm) + " cm available · " + cmText(guestWidthCm) + " cm required · " + cmText(guestWidthCm - blockedLeg.gapCm) + " cm short"
            }
            val layout = measurer.measure(text, TextStyle(color = Palette.red, fontSize = 20.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
            val left = (c.x - layout.size.width / 2f).coerceIn(4f, size.width - layout.size.width - 4f)
            val top = c.y - 30f - layout.size.height
            drawRect(Palette.white, topLeft = Offset(left - 6f, top - 2f), size = Size(layout.size.width + 12f, layout.size.height + 4f))
            drawText(layout, topLeft = Offset(left, top))
        }

        // Door label below the doorway, outside the room, drawn last so no route covers it.
        val doorWall = t.toScreen(Pt(room.entrance.x, 0.0))
        label(measurer, "Door", Offset(doorWall.x, doorWall.y + 22f), Palette.navy)
    }
}

private fun cmText(v: Double): String {
    val r = Math.round(v * 10) / 10.0
    return if (r == r.toLong().toDouble()) r.toLong().toString() else r.toString()
}

private class Transform(room: Room, width: Float, height: Float) {
    private val pad = 56f
    val scale: Float = minOf((width - 2 * pad) / room.widthCm.toFloat(), (height - 2 * pad) / room.depthCm.toFloat())
    private val ox = (width - room.widthCm.toFloat() * scale) / 2
    private val oy = (height - room.depthCm.toFloat() * scale) / 2
    private val depth = room.depthCm

    /** Room y grows away from the door wall; on screen the door is drawn at the bottom. */
    fun toScreen(p: Pt) = Offset(ox + (p.x * scale).toFloat(), oy + ((depth - p.y) * scale).toFloat())
}

private fun DrawScope.polygon(pts: List<Pt>, t: Transform, fill: Color, stroke: Color) {
    val path = Path()
    pts.forEachIndexed { i, p ->
        val s = t.toScreen(p)
        if (i == 0) path.moveTo(s.x, s.y) else path.lineTo(s.x, s.y)
    }
    path.close()
    drawPath(path, fill)
    drawPath(path, stroke, style = Stroke(width = 2f))
}

private fun DrawScope.outline(pts: List<Pt>, t: Transform, color: Color) {
    val path = Path()
    pts.forEachIndexed { i, p ->
        val s = t.toScreen(p)
        if (i == 0) path.moveTo(s.x, s.y) else path.lineTo(s.x, s.y)
    }
    path.close()
    drawPath(path, color, style = Stroke(width = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))
}

private fun DrawScope.route(r: RouteResult, t: Transform, color: Color, dashed: Boolean, offset: Float) {
    if (r.path.size < 2) return
    val pts = r.path.map { t.toScreen(it) }
    val path = Path()
    for (i in pts.indices) {
        // The way back often follows the way there, so the dashed line is drawn a little to one
        // side of the path direction.
        var nx = 0f
        var ny = 0f
        if (offset != 0f) {
            val a = pts[maxOf(0, i - 1)]
            val b = pts[minOf(pts.lastIndex, i + 1)]
            val len = hypot(b.x - a.x, b.y - a.y)
            if (len > 0f) {
                nx = -(b.y - a.y) / len * offset
                ny = (b.x - a.x) / len * offset
            }
        }
        val x = pts[i].x + nx
        val y = pts[i].y + ny
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    val effect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(14f, 10f)) else null
    val c = if (r.found) color else Palette.red
    drawPath(path, c, style = Stroke(width = if (dashed) 4f else 6f, pathEffect = effect))
}

private fun DrawScope.label(measurer: TextMeasurer, text: String, at: Offset, color: Color) {
    val layout = measurer.measure(text, TextStyle(color = color, fontSize = 20.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
    drawText(layout, topLeft = Offset(at.x - layout.size.width / 2f, at.y - layout.size.height / 2f))
}
