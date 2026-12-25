package dev.johnk.makeroom.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import dev.johnk.makeroom.core.Box3
import dev.johnk.makeroom.core.BoxKind
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private fun colourOf(kind: BoxKind): Color =
    when (kind) {
        BoxKind.FLOOR -> Color(0xFFE9ECF3)
        BoxKind.TABLE -> Color(0xFFD9C7A3)
        BoxKind.FURNITURE -> Color(0xFFC4AE88)
        BoxKind.CHAIR -> Color(0xFF8C9BB8)
        BoxKind.CHAIR_BACK -> Color(0xFF7382A3)
        BoxKind.GUEST_SEAT -> Palette.navy
        BoxKind.KEPT_TUCKED -> Palette.tucked
        BoxKind.ROUTE -> Palette.navy
        BoxKind.BLOCKED_ROUTE -> Palette.red
        BoxKind.PINCH -> Color(0xFFE03030)
    }

private fun shade(c: Color, f: Float) = Color(c.red * f, c.green * f, c.blue * f, c.alpha)

private class V3(val x: Double, val y: Double, val z: Double)

/** Eight corners of a box, turned about the vertical axis by its rotation. */
private fun corners(b: Box3): List<V3> {
    val r = Math.toRadians(b.rotationDeg)
    val hx = b.sx / 2
    val hy = b.sy / 2
    val hz = b.sz / 2
    val out = mutableListOf<V3>()
    for (sy in listOf(-1.0, 1.0)) for (sz in listOf(-1.0, 1.0)) for (sx in listOf(-1.0, 1.0)) {
        val lx = sx * hx
        val lz = sz * hz
        val x = lx * cos(r) + lz * sin(r)
        val z = -lx * sin(r) + lz * cos(r)
        out.add(V3(b.cx + x, b.cy + sy * hy, b.cz + z))
    }
    return out
}

// Corner order from corners(): index = (sy+1)/2*4 + (sz+1)/2*2 + (sx+1)/2
private val faces = listOf(
    listOf(4, 5, 7, 6), // top
    listOf(0, 1, 3, 2), // bottom
    listOf(2, 3, 7, 6), // +z
    listOf(0, 1, 5, 4), // -z
    listOf(1, 3, 7, 5), // +x
    listOf(0, 2, 6, 4), // -x
)
private val faceShade = listOf(1.0f, 0.6f, 0.86f, 0.8f, 0.72f, 0.66f)

/**
 * Draws the boxes of the 3D model as a shaded perspective-free 3D view on a canvas, seen from the
 * door side and above. Used for the tabletop model and the life-size view.
 */
@Composable
fun BoxModelView(
    boxes: List<Box3>,
    labels: List<Pair<String, Box3>>,
    onBoxTap: (String) -> Unit,
    modifier: Modifier = Modifier,
    yawDeg: Double = 0.0,
    pitchDeg: Double = 38.0,
) {
    val measurer = rememberTextMeasurer()
    val yaw = Math.toRadians(yawDeg)
    val pitch = Math.toRadians(pitchDeg)
    fun project(v: V3): Triple<Double, Double, Double> {
        val x1 = v.x * cos(yaw) + v.z * sin(yaw)
        val z1 = -v.x * sin(yaw) + v.z * cos(yaw)
        val y2 = v.y * cos(pitch) - z1 * sin(pitch)
        val depth = v.y * sin(pitch) + z1 * cos(pitch)
        return Triple(x1, -y2, depth)
    }
    Canvas(
        modifier = modifier.pointerInput(boxes, labels) {
            detectTapGestures { tap ->
                // Hit test against the drawn chair tops, nearest label first.
                val proj = Projector(boxes, size.width.toFloat(), size.height.toFloat(), ::project)
                var best: Pair<String, Float>? = null
                for ((id, b) in labels) {
                    val c = proj.toScreen(V3(b.cx, b.cy + b.sy / 2, b.cz))
                    val d = kotlin.math.hypot(c.x - tap.x, c.y - tap.y)
                    val reach = (max(b.sx, b.sz) * proj.scale * 0.9).toFloat()
                    if (d <= reach && (best == null || d < best.second)) best = id to d
                }
                best?.let { onBoxTap(it.first) }
            }
        },
    ) {
        if (boxes.isEmpty()) return@Canvas
        val proj = Projector(boxes, size.width, size.height, ::project)
        // Painter's order: far boxes first.
        val ordered = boxes.sortedWith(compareBy<Box3> { if (it.kind == BoxKind.FLOOR) 0 else 1 }.thenBy { proj.depth(V3(it.cx, it.cy + it.sy / 2, it.cz)) })
        for (b in ordered) {
            val cs = corners(b)
            val base = colourOf(b.kind)
            val faceOrder = faces.indices.filter { fi -> !(fi == 1 && b.kind == BoxKind.FLOOR) }.sortedBy { fi -> faces[fi].map { proj.depth(cs[it]) }.average() }
            for (fi in faceOrder) {
                val path = Path()
                faces[fi].forEachIndexed { i, ci ->
                    val s = proj.toScreen(cs[ci])
                    if (i == 0) path.moveTo(s.x, s.y) else path.lineTo(s.x, s.y)
                }
                path.close()
                drawPath(path, shade(base, faceShade[fi]))
                if (b.kind != BoxKind.ROUTE && b.kind != BoxKind.BLOCKED_ROUTE) {
                    drawPath(path, shade(base, 0.45f), style = Stroke(width = 1.2f))
                }
            }
        }
        for ((id, b) in labels) {
            val s = proj.toScreen(V3(b.cx, b.cy + b.sy / 2, b.cz))
            val dark = b.kind == BoxKind.GUEST_SEAT || b.kind == BoxKind.KEPT_TUCKED
            val layout = measurer.measure(id, TextStyle(color = if (dark) Color.White else Palette.navy, fontSize = 18.sp, fontWeight = FontWeight.Bold))
            drawText(layout, topLeft = Offset(s.x - layout.size.width / 2f, s.y - layout.size.height / 2f))
        }
    }
}

private class Projector(
    boxes: List<Box3>,
    width: Float,
    height: Float,
    private val project: (V3) -> Triple<Double, Double, Double>,
) {
    val scale: Double
    private val ox: Double
    private val oy: Double

    init {
        var minX = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY
        var minY = Double.POSITIVE_INFINITY
        var maxY = Double.NEGATIVE_INFINITY
        for (b in boxes) for (c in corners(b)) {
            val (x, y, _) = project(c)
            minX = min(minX, x); maxX = max(maxX, x)
            minY = min(minY, y); maxY = max(maxY, y)
        }
        val pad = 24.0
        scale = min((width - 2 * pad) / max(1e-6, maxX - minX), (height - 2 * pad) / max(1e-6, maxY - minY))
        ox = (width - (maxX - minX) * scale) / 2 - minX * scale
        oy = (height - (maxY - minY) * scale) / 2 - minY * scale
    }

    fun toScreen(v: V3): Offset {
        val (x, y, _) = project(v)
        return Offset((ox + x * scale).toFloat(), (oy + y * scale).toFloat())
    }

    fun depth(v: V3): Double = project(v).third
}
