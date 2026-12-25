package dev.johnk.makeroom.ui

import android.graphics.Canvas as NativeCanvas
import android.graphics.Color as NativeColor
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.johnk.makeroom.core.ModelHeights as H
import dev.johnk.makeroom.core.Pt
import dev.johnk.makeroom.core.Room
import dev.johnk.makeroom.core.SceneSnapshot
import dev.johnk.makeroom.core.chairFootprint
import dev.johnk.makeroom.core.pinchSpan
import dev.johnk.makeroom.core.drawnPath
import dev.johnk.makeroom.core.rawSolid
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

enum class RoomViewMode {
    MODEL,
    MAP,
    STAND
}

private val NAVY = 0xFF011F5B.toInt()
private val RED = 0xFF990000.toInt()
private val WHITE = 0xFFFFFFFF.toInt()

private val FLOOR = 0xFFF8F9FB.toInt()
private val GRID = 0xFFD3D9E2.toInt()
private val WALL = 0xFFE0E5EB.toInt()

private val TABLE_TOP = 0xFFCED3D9.toInt()
private val TABLE_FRAME = 0xFF939DA9.toInt()

private val SEAT = 0xFFAFB9C5.toInt()
private val BACK = 0xFF98A5B5.toInt()
private val LEGS = 0xFF7D8A9A.toInt()

private val TUCKED = 0xFF697E99.toInt()
private val CABINET = 0xFFB8C1CB.toInt()

private const val NEAR_CM = 5.0
private const val WALL_HEIGHT_CM = 30.0
private const val WALL_THICKNESS_CM = 6.0
private const val GRID_CM = 50.0
private const val RIBBON_HALF_CM = 7.0

private const val EPSILON = 0.000001
private const val TRANSITION_MS = 650

/**
 * Selects the failed leg with a reported pinch point.
 * If both legs fail, prefers the narrower reported gap.
 */
internal fun SceneSnapshot.blockedLeg() =
    listOf(check.toSeat, check.backToDoor)
        .filterNot { it.found }
        .minByOrNull {
            if (it.pinch == null) Double.POSITIVE_INFINITY
            else it.gapCm
        }

private fun formatMeasurement(value: Double): String {
    val rounded = Math.round(value * 10.0) / 10.0
    return rounded.toString().removeSuffix(".0")
}

private fun radians(degrees: Double): Double =
    Math.toRadians(degrees)

private fun mix(a: Double, b: Double, t: Double): Double =
    a + (b - a) * t

private fun normaliseYaw(degrees: Double): Double =
    ((degrees + 180.0) % 360.0 + 360.0) % 360.0 - 180.0

/**
 * One panel, three camera modes.
 *
 * World coordinates are centimetres.
 * X runs across the room.
 * Y runs away from the entrance wall.
 * Z runs vertically upwards.
 */
@Composable
fun BoxModelView(
    room: Room,
    scene: SceneSnapshot,
    guestWidthCm: Double,
    onBoxTap: (String) -> Unit,
    modifier: Modifier = Modifier,
    mode: RoomViewMode = RoomViewMode.MODEL,
    yawDeg: Double = 35.0,
    pitchDeg: Double = 35.0,
    doorWidthCm: Double = 100.0,
    showControls: Boolean = true,
    returnToSeat: Boolean = false,
) {
    val density = LocalDensity.current
    val dpPx = density.density
    val spPx = with(density) { 1.sp.toPx() }

    var viewport by remember {
        mutableStateOf(IntSize.Zero)
    }

    var yaw by remember(room.id, yawDeg) {
        mutableStateOf(normaliseYaw(yawDeg))
    }

    var pitch by remember(room.id, pitchDeg) {
        mutableStateOf(pitchDeg.coerceIn(18.0, 80.0))
    }

    var zoom by remember(room.id) {
        mutableStateOf(1.75)
    }

    val transition = updateTransition(
        targetState = mode,
        label = "Room camera"
    )

    val flatAmount by transition.animateFloat(
        transitionSpec = {
            tween(
                durationMillis = TRANSITION_MS,
                easing = FastOutSlowInEasing
            )
        },
        label = "Overhead position"
    ) {
        if (it == RoomViewMode.MAP) 1f else 0f
    }

    val standAmount by transition.animateFloat(
        transitionSpec = {
            tween(
                durationMillis = TRANSITION_MS,
                easing = FastOutSlowInEasing
            )
        },
        label = "Doorway position"
    ) {
        if (it == RoomViewMode.STAND) 1f else 0f
    }

    // Furniture, floor layers and the depth-ordering tree
    // are rebuilt only when the scene changes.
    val world = remember(
        room,
        scene,
        guestWidthCm,
        doorWidthCm,
        returnToSeat
    ) {
        RoomGeometry(
            room = room,
            scene = scene,
            guestWidthCm = guestWidthCm,
            doorWidthCm = doorWidthCm,
            returnToSeat = returnToSeat
        )
    }

    // Projection, clipping, visible faces and labels are cached
    // independently of the world geometry.
    val frame = remember(
        world,
        viewport,
        yaw,
        pitch,
        zoom,
        flatAmount,
        standAmount,
        dpPx,
        spPx,
        returnToSeat
    ) {
        if (viewport.width <= 0 || viewport.height <= 0) {
            null
        } else {
            val camera = RoomCamera(
                room = room,
                width = viewport.width,
                height = viewport.height,
                density = dpPx,
                yawDeg = yaw,
                pitchDeg = pitch,
                zoom = zoom,
                flatAmount = flatAmount.toDouble(),
                standAmount = standAmount.toDouble()
            )

            RenderedRoom(
                world = world,
                camera = camera,
                density = dpPx,
                sp = spPx,
                returnToSeat = returnToSeat
            )
        }
    }

    val currentFrame by rememberUpdatedState(frame)
    val currentTap by rememberUpdatedState(onBoxTap)

    Box(
        modifier = modifier
            .clipToBounds()
            .background(Color.White)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged {
                    viewport = it
                }
                .semantics {
                    contentDescription = when (mode) {
                        RoomViewMode.MODEL ->
                            "Dining room model. Drag to rotate and pinch to zoom."

                        RoomViewMode.MAP ->
                            "Overhead dining room map."

                        RoomViewMode.STAND ->
                            "Dining room viewed from the doorway."
                    }
                }
                .pointerInput(room.id, mode) {
                    detectTapGestures { position ->
                        currentFrame
                            ?.seatAt(position)
                            ?.let { currentTap(it) }
                    }
                }
                .pointerInput(room.id, mode, dpPx) {
                    if (mode == RoomViewMode.MODEL) {
                        detectTransformGestures(
                            panZoomLock = true
                        ) { _, pan, factor, _ ->
                            yaw = normaliseYaw(
                                yaw + pan.x.toDouble() / dpPx * 0.30
                            )

                            pitch = (
                                pitch + pan.y.toDouble() / dpPx * 0.24
                            ).coerceIn(18.0, 80.0)

                            zoom = (
                                zoom * factor.toDouble()
                            ).coerceIn(0.70, 2.80)
                        }
                    }
                }
        ) {
            frame?.draw(drawContext.canvas.nativeCanvas)
        }

        if (mode == RoomViewMode.MODEL && showControls) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CameraButton(
                    text = "−",
                    description = "Zoom out"
                ) {
                    zoom = (zoom / 1.18).coerceAtLeast(0.70)
                }

                CameraButton(
                    text = "Reset",
                    description = "Reset model camera"
                ) {
                    yaw = normaliseYaw(yawDeg)
                    pitch = pitchDeg.coerceIn(18.0, 80.0)
                    zoom = 1.75
                }

                CameraButton(
                    text = "+",
                    description = "Zoom in"
                ) {
                    zoom = (zoom * 1.18).coerceAtMost(2.80)
                }
            }
        }
    }
}

@Composable
private fun CameraButton(
    text: String,
    description: String,
    action: () -> Unit
) {
    Box(
        modifier = Modifier
            .widthIn(min = 46.dp)
            .heightIn(min = 46.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF011F5B))
            .semantics {
                contentDescription = description
            }
            .clickable(
                role = Role.Button,
                onClick = action
            )
            .padding(horizontal = 13.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = text,
            style = TextStyle(
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
        )
    }
}

// ------------------------------------------------------------
// Vector mathematics
// ------------------------------------------------------------

private class Vec(
    val x: Double,
    val y: Double,
    val z: Double = 0.0
) {
    operator fun plus(other: Vec) =
        Vec(x + other.x, y + other.y, z + other.z)

    operator fun minus(other: Vec) =
        Vec(x - other.x, y - other.y, z - other.z)

    operator fun times(factor: Double) =
        Vec(x * factor, y * factor, z * factor)

    fun dot(other: Vec): Double =
        x * other.x + y * other.y + z * other.z

    fun cross(other: Vec) = Vec(
        y * other.z - z * other.y,
        z * other.x - x * other.z,
        x * other.y - y * other.x
    )

    fun length(): Double =
        sqrt(x * x + y * y + z * z)

    fun unit(): Vec {
        val length = length()
        return if (length < EPSILON) {
            Vec(0.0, 0.0, 0.0)
        } else {
            this * (1.0 / length)
        }
    }

    fun left(): Vec =
        Vec(-y, x, 0.0).unit()

    fun atHeight(height: Double) =
        Vec(x, y, height)
}

private fun point(p: Pt): Vec =
    Vec(p.x, p.y)

private fun interpolate(
    a: Vec,
    b: Vec,
    t: Double
): Vec = a + (b - a) * t

/**
 * Local axes for a rotated chair, table or cabinet.
 */
private class LocalAxes(
    centre: Pt,
    rotationDeg: Double
) {
    private val angle = radians(rotationDeg)
    private val c = cos(angle)
    private val s = sin(angle)

    private val origin = point(centre)

    fun at(
        x: Double,
        y: Double,
        z: Double = 0.0
    ): Vec = Vec(
        origin.x + x * c - y * s,
        origin.y + x * s + y * c,
        z
    )

    fun rectangle(
        width: Double,
        depth: Double,
        x: Double = 0.0,
        y: Double = 0.0,
        corner: Double = 0.0
    ): List<Vec> {
        val a = width / 2.0
        val b = depth / 2.0
        val r = corner.coerceIn(0.0, min(a, b) * 0.8)

        if (r < EPSILON) {
            return listOf(
                at(x - a, y - b),
                at(x + a, y - b),
                at(x + a, y + b),
                at(x - a, y + b)
            )
        }

        return listOf(
            at(x - a + r, y - b),
            at(x + a - r, y - b),
            at(x + a, y - b + r),
            at(x + a, y + b - r),
            at(x + a - r, y + b),
            at(x - a + r, y + b),
            at(x - a, y + b - r),
            at(x - a, y - b + r)
        )
    }
}

private fun rectangle(
    x0: Double,
    y0: Double,
    x1: Double,
    y1: Double
): List<Vec> = listOf(
    Vec(x0, y0),
    Vec(x1, y0),
    Vec(x1, y1),
    Vec(x0, y1)
)

// ------------------------------------------------------------
// Polygon clipping
// ------------------------------------------------------------

/**
 * Sutherland-Hodgman clipping against one half-space.
 *
 * A point is inside when its signed distance is non-negative.
 * This is used for both the spatial ordering tree and the
 * perspective camera's near plane.
 */
private inline fun clipPolygon(
    input: List<Vec>,
    distance: (Vec) -> Double
): List<Vec> {
    if (input.isEmpty()) return emptyList()

    val output = ArrayList<Vec>(input.size + 2)

    var previous = input.last()
    var previousDistance = distance(previous)
    var previousInside = previousDistance >= 0.0

    for (current in input) {
        val currentDistance = distance(current)
        val currentInside = currentDistance >= 0.0

        if (currentInside != previousInside) {
            val divisor = previousDistance - currentDistance

            if (abs(divisor) > EPSILON) {
                val t = (
                    previousDistance / divisor
                ).coerceIn(0.0, 1.0)

                output.add(
                    interpolate(previous, current, t)
                )
            }
        }

        if (currentInside) {
            output.add(current)
        }

        previous = current
        previousDistance = currentDistance
        previousInside = currentInside
    }

    return output
}

// ------------------------------------------------------------
// Lighting
// ------------------------------------------------------------

private val LIGHT_DIRECTION =
    Vec(-0.50, -0.45, 0.85).unit()

private fun illuminated(
    colour: Int,
    normal: Vec
): Int {
    val diffuse = max(
        0.0,
        normal.dot(LIGHT_DIRECTION)
    )

    val factor = (
        0.70 +
            diffuse * 0.31 +
            max(0.0, normal.z) * 0.06
    ).coerceIn(0.54, 1.04)

    fun channel(value: Int): Int =
        (value * factor)
            .roundToInt()
            .coerceIn(0, 255)

    return NativeColor.rgb(
        channel(NativeColor.red(colour)),
        channel(NativeColor.green(colour)),
        channel(NativeColor.blue(colour))
    )
}

// ------------------------------------------------------------
// World faces and painter's ordering
// ------------------------------------------------------------

private class WorldFace(
    val vertices: List<Vec>,
    val normal: Vec,
    val colour: Int,
    val seatId: String?
) {
    private val plane = normal.dot(vertices.first())

    fun distance(p: Vec): Double =
        normal.dot(p) - plane

    fun fragment(points: List<Vec>): WorldFace =
        WorldFace(
            vertices = points,
            normal = normal,
            colour = colour,
            seatId = seatId
        )
}

/**
 * Classifies one polygon against another polygon's plane.
 *
 * 0 = coplanar
 * 1 = positive side
 * 2 = negative side
 * 3 = crosses the plane
 */
private fun classify(
    face: WorldFace,
    plane: WorldFace
): Int {
    var result = 0

    for (p in face.vertices) {
        val d = plane.distance(p)

        if (d > EPSILON) {
            result = result or 1
        } else if (d < -EPSILON) {
            result = result or 2
        }

        if (result == 3) break
    }

    return result
}

/**
 * Samples splitting planes and favours balanced partitions
 * with relatively few polygon splits.
 */
private fun choosePlane(
    faces: List<WorldFace>
): WorldFace {
    if (faces.size <= 3) return faces.first()

    var best = faces.first()
    var bestCost = Int.MAX_VALUE

    val step = max(1, faces.size / 9)

    for (i in faces.indices step step) {
        val candidate = faces[i]

        var positive = 0
        var negative = 0
        var crossings = 0

        for (face in faces) {
            when (classify(face, candidate)) {
                1 -> positive++
                2 -> negative++
                3 -> crossings++
            }
        }

        val cost = crossings * 10 +
            abs(positive - negative)

        if (cost < bestCost) {
            bestCost = cost
            best = candidate
        }

        if (cost == 0) break
    }

    return best
}

/**
 * A binary space partition of the furniture and wall faces.
 *
 * The tree is built once per scene. Traversing its far side
 * before its near side produces painter's order for each camera.
 */
private class FaceTree(
    faces: List<WorldFace>
) {
    private val plane = choosePlane(faces)

    private val coplanar = ArrayList<WorldFace>()

    private val positive: FaceTree?
    private val negative: FaceTree?

    init {
        val front = ArrayList<WorldFace>()
        val back = ArrayList<WorldFace>()

        for (face in faces) {
            when (classify(face, plane)) {
                0 -> coplanar.add(face)

                1 -> front.add(face)

                2 -> back.add(face)

                3 -> {
                    val a = clipPolygon(face.vertices) {
                        plane.distance(it)
                    }

                    val b = clipPolygon(face.vertices) {
                        -plane.distance(it)
                    }

                    if (a.size >= 3) {
                        front.add(face.fragment(a))
                    }

                    if (b.size >= 3) {
                        back.add(face.fragment(b))
                    }
                }
            }
        }

        positive = if (front.isEmpty()) {
            null
        } else {
            FaceTree(front)
        }

        negative = if (back.isEmpty()) {
            null
        } else {
            FaceTree(back)
        }
    }

    fun traverse(
        camera: RoomCamera,
        emit: (WorldFace) -> Unit
    ) {
        val eyeOnPositiveSide =
            camera.facing(plane) >= 0.0

        val far = if (eyeOnPositiveSide) {
            negative
        } else {
            positive
        }

        val near = if (eyeOnPositiveSide) {
            positive
        } else {
            negative
        }

        far?.traverse(camera, emit)

        for (face in coplanar) {
            if (camera.facing(face) > EPSILON) {
                emit(face)
            }
        }

        near?.traverse(camera, emit)
    }
}

// ------------------------------------------------------------
// Floor graphics in world coordinates
// ------------------------------------------------------------

private class FloorLayer(
    val colour: Int
) {
    val polygons = ArrayList<List<Vec>>()

    fun add(points: List<Vec>) {
        if (points.size >= 3) {
            polygons.add(points)
        }
    }

    fun box(
        x0: Double,
        y0: Double,
        x1: Double,
        y1: Double
    ) {
        if (x1 > x0 && y1 > y0) {
            add(rectangle(x0, y0, x1, y1))
        }
    }

    fun stripe(
        a: Vec,
        b: Vec,
        halfWidth: Double
    ) {
        val difference = b - a

        if (difference.length() < EPSILON) return

        val side = difference.left() * halfWidth

        add(
            listOf(
                a - side,
                b - side,
                b + side,
                a + side
            )
        )
    }

    fun disc(
        centre: Vec,
        radius: Double,
        sides: Int = 12
    ) {
        val points = ArrayList<Vec>(sides)

        for (i in 0 until sides) {
            val angle = Math.PI * 2.0 * i / sides

            points.add(
                Vec(
                    centre.x + radius * cos(angle),
                    centre.y + radius * sin(angle)
                )
            )
        }

        add(points)
    }
}

/**
 * Keeps dash spacing continuous across polyline corners.
 * Lengths are measured on the floor in centimetres.
 */
private fun dashedSegments(
    points: List<Vec>,
    onLength: Double,
    offLength: Double,
    emit: (Vec, Vec) -> Unit
) {
    var drawing = true
    var remaining = onLength

    for (i in 0 until points.lastIndex) {
        val a = points[i]
        val b = points[i + 1]

        val delta = b - a
        val length = delta.length()

        if (length < EPSILON) continue

        val direction = delta * (1.0 / length)
        var distance = 0.0

        while (distance < length - EPSILON) {
            val step = min(
                remaining,
                length - distance
            )

            if (drawing && step > EPSILON) {
                emit(
                    a + direction * distance,
                    a + direction * (distance + step)
                )
            }

            distance += step
            remaining -= step

            if (remaining <= EPSILON) {
                drawing = !drawing
                remaining = if (drawing) {
                    onLength
                } else {
                    offLength
                }
            }
        }
    }
}

private fun cleanPoints(
    points: List<Pt>
): List<Vec> {
    val output = ArrayList<Vec>(points.size)

    for (p in points) {
        val v = point(p)

        if (
            output.isEmpty() ||
            (v - output.last()).length() > EPSILON
        ) {
            output.add(v)
        }
    }

    return output
}

/**
 * Offsets the return path slightly so that retraced sections
 * remain distinguishable from the solid outbound route.
 */
private fun offsetPolyline(
    points: List<Vec>,
    offset: Double
): List<Vec> {
    if (points.size < 2) return points

    return points.mapIndexed { i, p ->
        val before = points[max(0, i - 1)]
        val after = points[min(points.lastIndex, i + 1)]

        val normal = (after - before).left()

        p + normal * offset
    }
}

// ------------------------------------------------------------
// Scene construction
// ------------------------------------------------------------

private class SeatAnchor(
    val id: String,
    val seat: Vec,
    val back: Vec,
    val guest: Boolean,
    val tucked: Boolean
)

private class RoomGeometry(
    val room: Room,
    val scene: SceneSnapshot,
    private val guestWidthCm: Double,
    doorWidthCm: Double,
    val returnToSeat: Boolean = false
) {
    val layers = ArrayList<FloorLayer>()
    val seats = ArrayList<SeatAnchor>()

    private val faces = ArrayList<WorldFace>()

    private val blocked = BooleanArray(
        scene.cols * scene.rows
    )

    private val issue = scene.blockedLeg()

    val pinch: Vec? = issue?.pinch?.let {
        point(it)
    }

    val pinchText: String? = issue?.let {
        if (it.pinch == null) {
            null
        } else if (it.blockedByTurn || it.gapCm + 0.05 >= guestWidthCm) {
            "Door turn too tight · " + formatMeasurement(it.doorTurnCm) + " cm available"
        } else {
            "${formatMeasurement(it.gapCm)} cm available · " +
                "${formatMeasurement(guestWidthCm)} cm required · " +
                "${formatMeasurement(guestWidthCm - it.gapCm)} cm short"
        }
    }

    val tree: FaceTree?

    init {
        for ((column, row) in scene.blockedCells) {
            if (
                column in 0 until scene.cols &&
                row in 0 until scene.rows
            ) {
                blocked[row * scene.cols + column] = true
            }
        }

        createFloor()
        createShadows()
        createGhosts()
        createRoutes()

        createWalls(doorWidthCm)
        createTable()
        createFurniture()
        createChairs()

        tree = if (faces.isEmpty()) {
            null
        } else {
            FaceTree(faces)
        }

        faces.clear()
    }

    private fun layer(colour: Int): FloorLayer {
        val layer = FloorLayer(colour)
        layers.add(layer)
        return layer
    }

    private fun solid(
        footprint: List<Vec>,
        bottom: Double,
        top: Double,
        colour: Int,
        seatId: String? = null
    ) {
        if (
            footprint.size < 3 ||
            top <= bottom
        ) return

        val lower = footprint.map {
            it.atHeight(bottom)
        }

        val upper = footprint.map {
            it.atHeight(top)
        }

        fun addFace(
            polygon: List<Vec>,
            normal: Vec
        ) {
            faces.add(
                WorldFace(
                    vertices = polygon,
                    normal = normal,
                    colour = illuminated(colour, normal),
                    seatId = seatId
                )
            )
        }

        addFace(upper, Vec(0.0, 0.0, 1.0))

        addFace(
            lower.asReversed(),
            Vec(0.0, 0.0, -1.0)
        )

        for (i in footprint.indices) {
            val j = (i + 1) % footprint.size

            val edge = lower[j] - lower[i]

            if (edge.length() < EPSILON) continue

            val normal = Vec(
                edge.y,
                -edge.x,
                0.0
            ).unit()

            addFace(
                listOf(
                    lower[i],
                    lower[j],
                    upper[j],
                    upper[i]
                ),
                normal
            )
        }
    }

    private fun createFloor() {
        val width = room.widthCm
        val depth = room.depthCm

        val floor = layer(FLOOR)

        floor.box(
            0.0,
            0.0,
            width,
            depth
        )

        // Merge adjacent blocked cells into horizontal runs.
        // This greatly reduces the number of floor polygons.
        val tint = layer(0x0D990000)

        for (row in 0 until scene.rows) {
            var column = 0

            while (column < scene.cols) {
                val index = row * scene.cols + column

                if (!blocked[index]) {
                    column++
                    continue
                }

                val start = column

                while (
                    column < scene.cols &&
                    blocked[row * scene.cols + column]
                ) {
                    column++
                }

                tint.box(
                    start * scene.cellCm,
                    row * scene.cellCm,
                    min(width, column * scene.cellCm),
                    min(depth, (row + 1) * scene.cellCm)
                )
            }
        }

        val grid = layer(GRID)

        var x = GRID_CM

        while (x < width) {
            grid.box(
                x - 0.32,
                0.0,
                x + 0.32,
                depth
            )

            x += GRID_CM
        }

        var y = GRID_CM

        while (y < depth) {
            grid.box(
                0.0,
                y - 0.32,
                width,
                y + 0.32
            )

            y += GRID_CM
        }
    }

    private fun createShadows() {
        val soft = layer(0x10011F5B)
        val contact = layer(0x18011F5B)

        fun shadow(
            points: List<Vec>,
            dx: Double,
            dy: Double
        ) {
            soft.add(
                points.map {
                    it + Vec(dx, dy)
                }
            )

            contact.add(
                points.map {
                    it + Vec(dx * 0.32, dy * 0.32)
                }
            )
        }

        val table = room.table

        shadow(
            LocalAxes(
                table.centre,
                table.rotationDeg
            ).rectangle(
                table.widthCm,
                table.depthCm,
                corner = 3.0
            ),
            9.0,
            12.0
        )

        for (cp in scene.chairs) {
            shadow(
                cp.footprint.map(::point),
                4.5,
                6.0
            )
        }

        for (obstacle in room.obstacles) {
            shadow(
                LocalAxes(
                    obstacle.centre,
                    obstacle.rotationDeg
                ).rectangle(
                    obstacle.widthCm,
                    obstacle.depthCm
                ),
                7.0,
                9.0
            )
        }
    }

    private fun createGhosts() {
        if (!scene.withPlan) return

        val ghosts = layer(0xB3990000.toInt())

        for (cp in scene.chairs) {
            if (cp.isGuestSeat) continue

            val original = chairFootprint(
                cp.chair,
                scene.moment
            )

            val changed = original.indices.any { i ->
                val a = original[i]
                val b = cp.footprint[i]

                abs(a.x - b.x) > 0.1 ||
                    abs(a.y - b.y) > 0.1
            }

            if (!changed) continue

            val corners = original.map(::point)
            val closed = corners + corners.first()

            dashedSegments(
                points = closed,
                onLength = 9.0,
                offLength = 6.0
            ) { a, b ->
                ghosts.stripe(a, b, 0.85)
            }
        }
    }

    private fun blockedAt(p: Vec): Boolean {
        val column = kotlin.math.floor(
            p.x / scene.cellCm
        ).toInt()

        val row = kotlin.math.floor(
            p.y / scene.cellCm
        ).toInt()

        if (
            column !in 0 until scene.cols ||
            row !in 0 until scene.rows
        ) return true

        return blocked[row * scene.cols + column]
    }

    /**
     * The way back starts at the seat and ends at the door, so the doorway is joined to its last
     * point. Joining it to the first point would draw a line from the door to the seat.
     */
    private fun endAtThreshold(points: List<Vec>): List<Vec> {
        if (points.isEmpty()) return points
        val last = points.last()
        if (last.y <= 0.5) return points
        return points + Vec(room.entrance.x, 0.0)
    }

    private fun fromThreshold(points: List<Vec>): List<Vec> {
        if (points.isEmpty()) return points
        val first = points.first()
        if (first.y <= 0.5) return points
        return listOf(Vec(room.entrance.x, 0.0)) + points
    }

    /** The guest's full width as a band under the route line, navy where it fits and red where it does not. */
    private fun createBand(route: List<Vec>, found: Boolean, isBlocked: (Vec) -> Boolean) {
        if (route.size < 2) return
        val navyBand = layer(0x4D011F5B)
        val redBand = layer(0x4D990000)
        val half = guestWidthCm / 2
        for (i in 0 until route.lastIndex) {
            val a = route[i]
            val b = route[i + 1]
            val length = (b - a).length()
            if (length < EPSILON) continue
            val count = if (found) 1 else max(1, ceil(length / (scene.cellCm * 0.5)).toInt())
            for (j in 0 until count) {
                val p = interpolate(a, b, j.toDouble() / count)
                val q = interpolate(a, b, (j + 1).toDouble() / count)
                val paint = if (isBlocked(interpolate(p, q, 0.5))) redBand else navyBand
                paint.stripe(p, q, half)
            }
        }
        for (i in 1 until route.lastIndex) {
            val paint = if (isBlocked(route[i])) redBand else navyBand
            paint.disc(route[i], half, 20)
        }
    }

    private fun createRoutes() {
        val outbound = scene.check.toSeat
        val returning = scene.check.backToDoor

        val primary = issue ?: outbound

        val route = fromThreshold(cleanPoints(drawnPath(primary, scene.blockedCells, scene.cellCm)))

        val casing = layer(WHITE)
        // On Return the outbound route is faded, so the dashed way back stands out.
        val open = layer(
            if (scene.check.ok && scene.moment == dev.johnk.makeroom.core.Moment.RETURN) 0x66011F5B else NAVY
        )
        val closed = layer(RED)

        fun isBlocked(p: Vec): Boolean {
            if (primary.found) return false

            if (blockedAt(p)) return true

            val bottleneck = pinch ?: return false

            return (p - bottleneck).length() <=
                max(scene.cellCm, RIBBON_HALF_CM)
        }

        createBand(route, primary.found, ::isBlocked)

        if (route.size >= 2) {
            for (i in 0 until route.lastIndex) {
                val a = route[i]
                val b = route[i + 1]

                val length = (b - a).length()

                if (length < EPSILON) continue

                casing.stripe(
                    a,
                    b,
                    RIBBON_HALF_CM + 1.5
                )

                val count = if (primary.found) {
                    1
                } else {
                    max(
                        1,
                        ceil(
                            length / (scene.cellCm * 0.5)
                        ).toInt()
                    )
                }

                for (j in 0 until count) {
                    val p = interpolate(
                        a,
                        b,
                        j.toDouble() / count
                    )

                    val q = interpolate(
                        a,
                        b,
                        (j + 1).toDouble() / count
                    )

                    val midpoint = interpolate(p, q, 0.5)

                    val paint = if (isBlocked(midpoint)) {
                        closed
                    } else {
                        open
                    }

                    paint.stripe(
                        p,
                        q,
                        RIBBON_HALF_CM
                    )
                }
            }

            // Rounded joins preserve the solver's actual path
            // while removing the old square-tile appearance.
            for (i in route.indices) {
                val p = route[i]

                val isCorner = when (i) {
                    0, route.lastIndex -> true

                    else -> {
                        val a = (p - route[i - 1]).unit()
                        val b = (route[i + 1] - p).unit()

                        a.dot(b) < 0.999
                    }
                }

                if (isCorner) {
                    casing.disc(
                        p,
                        RIBBON_HALF_CM + 1.5
                    )

                    val paint = if (isBlocked(p)) {
                        closed
                    } else {
                        open
                    }

                    paint.disc(
                        p,
                        RIBBON_HALF_CM
                    )
                }
            }
        }

        if (scene.check.ok && scene.moment == dev.johnk.makeroom.core.Moment.RETURN) {
            val back = endAtThreshold(cleanPoints(drawnPath(returning, scene.blockedCells, scene.cellCm)))

            if (back.size >= 2) {
                val offset = offsetPolyline(
                    points = back,
                    offset = 0.0
                )

                val whiteDash = layer(WHITE)
                val navyDash = layer(NAVY)

                dashedSegments(
                    points = offset,
                    onLength = 17.0,
                    offLength = 10.0
                ) { a, b ->
                    whiteDash.stripe(a, b, 3.5)
                    navyDash.stripe(a, b, 2.0)
                }

                // Direction arrows along the way back, pointing toward the door.
                val arrow = layer(NAVY)
                var since = 45.0
                for (i in 0 until offset.lastIndex) {
                    val a = offset[i]
                    val b = offset[i + 1]
                    val len = (b - a).length()
                    if (len < EPSILON) continue
                    val dir = (b - a) * (1.0 / len)
                    val side = dir.left()
                    var d = since
                    while (d < len) {
                        // Seat to door: arrows point to the door. Door to seat: they point to the seat.
                        val tip = if (returnToSeat) a + dir * (d - 16.0) else a + dir * d
                        val base = if (returnToSeat) tip + dir * 16.0 else tip - dir * 16.0
                        arrow.add(listOf(tip, base + side * 8.0, base - side * 8.0))
                        d += 90.0
                    }
                    since = d - len
                }
            }
        }

        pinchSpanEnds?.let { (a, b) ->
            // Dimension line across the narrowest gap, with a short tick at each end.
            val dim = layer(RED)
            val halo = layer(WHITE)
            val d = (b - a).unit()
            val t = d.left() * 7.0
            halo.stripe(a, b, 3.0)
            halo.stripe(a - t, a + t, 2.5)
            halo.stripe(b - t, b + t, 2.5)
            dim.stripe(a, b, 1.6)
            dim.stripe(a - t, a + t, 1.4)
            dim.stripe(b - t, b + t, 1.4)
        }
    }

    /** Ends of the dimension line across the pinch, on the two surfaces that make it. */
    val pinchSpanEnds: Pair<Vec, Vec>? = issue?.pinch?.let { p ->
        val (a, b) = pinchSpan(p, rawSolid(room, scene))
        point(a) to point(b)
    }

    val doorCentreX: Double = run {
        val w = doorWidthCm.coerceIn(1.0, room.widthCm)
        room.entrance.x.coerceIn(w / 2.0, room.widthCm - w / 2.0)
    }

    private fun createWalls(
        requestedDoorWidth: Double
    ) {
        val width = room.widthCm
        val depth = room.depthCm
        val t = WALL_THICKNESS_CM

        val doorWidth = requestedDoorWidth.coerceIn(
            1.0,
            width
        )

        val doorCentre = room.entrance.x.coerceIn(
            doorWidth / 2.0,
            width - doorWidth / 2.0
        )

        val left = doorCentre - doorWidth / 2.0
        val right = doorCentre + doorWidth / 2.0

        fun wall(
            x0: Double,
            y0: Double,
            x1: Double,
            y1: Double
        ) {
            if (x1 <= x0 || y1 <= y0) return

            solid(
                footprint = rectangle(
                    x0,
                    y0,
                    x1,
                    y1
                ),
                bottom = 0.0,
                top = WALL_HEIGHT_CM,
                colour = WALL
            )
        }

        // Left, right and rear walls.
        wall(-t, -t, 0.0, depth + t)
        wall(width, -t, width + t, depth + t)
        wall(0.0, depth, width, depth + t)

        // Two separate entrance wall sections.
        // No geometry spans the doorway.
        wall(0.0, -t, left, 0.0)
        wall(right, -t, width, 0.0)

        // Thin threshold marks at the edges of the opening.
        val threshold = layer(NAVY)

        threshold.box(
            left,
            0.0,
            min(left + 2.0, right),
            10.0
        )

        threshold.box(
            max(left, right - 2.0),
            0.0,
            right,
            10.0
        )
    }

    private fun createTable() {
        val table = room.table

        val axes = LocalAxes(
            table.centre,
            table.rotationDeg
        )

        val width = table.widthCm
        val depth = table.depthCm

        val underside =
            H.TABLE_TOP_CM - H.TABLE_THICKNESS_CM

        solid(
            footprint = axes.rectangle(
                width,
                depth,
                corner = 3.0
            ),
            bottom = underside,
            top = H.TABLE_TOP_CM,
            colour = TABLE_TOP
        )

        // Inset apron gives the tabletop a visible thickness.
        if (width > 24.0 && depth > 24.0) {
            solid(
                footprint = axes.rectangle(
                    width - 16.0,
                    depth - 16.0
                ),
                bottom = underside - 8.0,
                top = underside,
                colour = TABLE_FRAME
            )
        }

        val lx = max(0.0, width / 2.0 - 8.0)
        val ly = max(0.0, depth / 2.0 - 8.0)

        for (sx in listOf(-1.0, 1.0)) {
            for (sy in listOf(-1.0, 1.0)) {
                solid(
                    footprint = axes.rectangle(
                        width = 5.5,
                        depth = 5.5,
                        x = sx * lx,
                        y = sy * ly
                    ),
                    bottom = 0.0,
                    top = underside,
                    colour = TABLE_FRAME
                )
            }
        }
    }

    private fun createFurniture() {
        for (item in room.obstacles) {
            val axes = LocalAxes(
                item.centre,
                item.rotationDeg
            )

            solid(
                footprint = axes.rectangle(
                    item.widthCm,
                    item.depthCm
                ),
                bottom = 0.0,
                top = H.FURNITURE_CM - 3.0,
                colour = CABINET
            )

            solid(
                footprint = axes.rectangle(
                    item.widthCm,
                    item.depthCm,
                    corner = 1.5
                ),
                bottom = H.FURNITURE_CM - 3.0,
                top = H.FURNITURE_CM,
                colour = TABLE_TOP
            )
        }
    }

    private fun createChairs() {
        for (cp in scene.chairs) {
            val chair = cp.chair

            val axes = LocalAxes(
                cp.centre,
                chair.facingDeg
            )

            val width = chair.widthCm
            val depth = chair.depthCm

            val kind = when {
                cp.isGuestSeat -> NAVY
                cp.keptTucked -> TUCKED
                else -> SEAT
            }

            val backColour = when {
                cp.isGuestSeat -> NAVY
                cp.keptTucked -> TUCKED
                else -> BACK
            }

            val frameColour = when {
                cp.isGuestSeat -> NAVY
                cp.keptTucked -> TUCKED
                else -> LEGS
            }

            val id = chair.id

            val seatBottom =
                H.SEAT_CM - H.SEAT_THICKNESS_CM

            // Slightly chamfered seat.
            solid(
                footprint = axes.rectangle(
                    width,
                    depth,
                    corner = 2.5
                ),
                bottom = seatBottom,
                top = H.SEAT_CM,
                colour = kind,
                seatId = id
            )

            val legX = max(0.0, width / 2.0 - 3.0)
            val legY = max(0.0, depth / 2.0 - 3.0)

            // Four feet and legs.
            for (sx in listOf(-1.0, 1.0)) {
                for (sy in listOf(-1.0, 1.0)) {
                    solid(
                        footprint = axes.rectangle(
                            width = 4.0,
                            depth = 4.0,
                            x = sx * legX,
                            y = sy * legY
                        ),
                        bottom = 0.0,
                        top = seatBottom,
                        colour = frameColour,
                        seatId = id
                    )
                }
            }

            val backY = depth / 2.0 -
                H.BACK_THICKNESS_CM / 2.0

            val backBottom =
                H.SEAT_CM + 17.0

            // Separate rear supports leave an opening
            // between the seat and the backrest.
            for (sx in listOf(-1.0, 1.0)) {
                solid(
                    footprint = axes.rectangle(
                        width = 3.8,
                        depth = 4.0,
                        x = sx * legX,
                        y = backY
                    ),
                    bottom = H.SEAT_CM,
                    top = backBottom,
                    colour = frameColour,
                    seatId = id
                )
            }

            solid(
                footprint = axes.rectangle(
                    width = width,
                    depth = H.BACK_THICKNESS_CM,
                    y = backY,
                    corner = 1.2
                ),
                bottom = backBottom,
                top = H.BACK_TOP_CM,
                colour = backColour,
                seatId = id
            )

            seats.add(
                SeatAnchor(
                    id = id,
                    seat = axes.at(
                        0.0,
                        -3.0,
                        H.SEAT_CM
                    ),
                    back = axes.at(
                        0.0,
                        backY,
                        (backBottom + H.BACK_TOP_CM) / 2.0
                    ),
                    guest = cp.isGuestSeat,
                    tucked = cp.keptTucked
                )
            )
        }
    }
}

// ------------------------------------------------------------
// Camera and perspective projection
// ------------------------------------------------------------

private class RoomCamera(
    room: Room,
    val width: Int,
    val height: Int,
    density: Float,
    yawDeg: Double,
    pitchDeg: Double,
    zoom: Double,
    flatAmount: Double,
    standAmount: Double
) {
    private val standing =
        standAmount.coerceIn(0.0, 1.0)

    val isFlat: Boolean get() = flat > 0.5
    private val flat =
        flatAmount.coerceIn(0.0, 1.0 - standing)

    private val orbit = 1.0 - flat - standing

    private val yaw = radians(
        normaliseYaw(yawDeg) * orbit
    )

    private val pitch = radians(
        pitchDeg * orbit +
            90.0 * flat +
            15.0 * standing
    )

    private val right = Vec(
        cos(yaw),
        sin(yaw),
        0.0
    )

    private val forward = Vec(
        -sin(yaw) * cos(pitch),
        cos(yaw) * cos(pitch),
        -sin(pitch)
    )

    private val up =
        right.cross(forward).unit()

    private val target = Vec(
        room.widthCm / 2.0,
        room.depthCm / 2.0,
        28.0
    )

    private val eye: Vec

    private val focal: Double
    private val centreX: Double
    private val centreY: Double

    private val perspective = 1.0 - flat

    private val orthographicDepth: Double

    val safeTop: Float

    init {
        val w = width.toDouble()
        val h = height.toDouble()

        val padding = min(
            25.0 * density,
            min(w, h) * 0.08
        )

        val controls = min(
            h * 0.18,
            62.0 * density
        ) * orbit

        safeTop = controls.toFloat()

        val halfWidth = max(
            w * 0.25,
            w / 2.0 - padding
        )

        val halfHeight = max(
            h * 0.25,
            (h - controls) / 2.0 - padding
        )

        val baseFocal =
            h / (2.0 * tan(radians(22.0)))

        var distance = 1.0

        val xs = listOf(
            -WALL_THICKNESS_CM,
            room.widthCm + WALL_THICKNESS_CM
        )

        val ys = listOf(
            -WALL_THICKNESS_CM,
            room.depthCm + WALL_THICKNESS_CM
        )

        val zs = listOf(
            0.0,
            max(H.BACK_TOP_CM, H.FURNITURE_CM)
        )

        // Fit the entire room to the available viewport.
        // This calculation also works at a 90-degree pitch.
        for (x in xs) {
            for (y in ys) {
                for (z in zs) {
                    val delta = Vec(x, y, z) - target

                    val projectedX = abs(delta.dot(right))
                    val projectedY = abs(delta.dot(up))
                    val forwardDistance = delta.dot(forward)

                    val required = max(
                        baseFocal * projectedX / halfWidth,
                        baseFocal * projectedY / halfHeight
                    ) - perspective * forwardDistance

                    distance = max(distance, required)
                }
            }
        }

        distance = max(
            distance * 1.025,
            120.0
        )

        val orbitEye = target - forward * distance

        // The solver's entrance point lies inside the room.
        // The physical entrance wall itself is at Y = 0.
        val doorwayEye = Vec(
            room.entrance.x,
            -60.0,
            120.0
        )

        eye = interpolate(
            orbitEye,
            doorwayEye,
            standing
        )

        orthographicDepth = distance * flat

        // The flat map grows too, but only until the room fills the height, so nothing is cut off.
        val flatZoom = 1.0 + (zoom - 1.0) * 0.22
        val modelFocal = baseFocal *
            (1.0 + (zoom - 1.0) * orbit + (flatZoom - 1.0) * flat)

        // A floor-biased doorway framing keeps the threshold
        // visible without changing the 15-degree eye pitch.
        val doorwayFocal = h * 0.56

        focal = mix(
            modelFocal,
            doorwayFocal,
            standing
        )

        centreX = w / 2.0

        centreY = mix(
            (h + controls) / 2.0,
            h * 0.315,
            standing
        )
    }

    /**
     * Perspective depth blends continuously into an
     * orthographic projection for the overhead map.
     */
    fun depth(p: Vec): Double =
        perspective * (p - eye).dot(forward) +
            orthographicDepth

    /**
     * The same effective eye is used for the painter's tree
     * and back-face rejection during camera transitions.
     */
    fun facing(face: WorldFace): Double =
        perspective * face.distance(eye) -
            orthographicDepth * face.normal.dot(forward)

    fun project(p: Vec): Offset? {
        val z = depth(p)

        if (z < NEAR_CM - EPSILON) {
            return null
        }

        val local = p - eye
        val scale = focal / max(NEAR_CM, z)

        return Offset(
            (
                centreX +
                    local.dot(right) * scale
            ).toFloat(),
            (
                centreY -
                    local.dot(up) * scale
            ).toFloat()
        )
    }

    /**
     * Clip before the perspective divide.
     *
     * Faces extending behind the eye cannot produce huge
     * inverted polygons or cover the rest of the room.
     */
    fun clip(
        polygon: List<Vec>
    ): List<Vec> {
        var anyInside = false
        var anyOutside = false

        for (p in polygon) {
            if (depth(p) >= NEAR_CM) {
                anyInside = true
            } else {
                anyOutside = true
            }
        }

        if (!anyInside) return emptyList()
        if (!anyOutside) return polygon

        return clipPolygon(polygon) {
            depth(it) - NEAR_CM
        }
    }
}

// ------------------------------------------------------------
// Cached screen geometry and hit testing
// ------------------------------------------------------------

private class ScreenFace(
    val path: Path,
    val colour: Int,
    val seatId: String?,
    val coordinates: FloatArray
) {
    private val bounds = RectF()

    init {
        path.computeBounds(bounds, true)
    }

    fun contains(point: Offset): Boolean {
        if (
            !bounds.contains(
                point.x,
                point.y
            )
        ) return false

        var positive = false
        var negative = false

        val count = coordinates.size / 2

        for (i in 0 until count) {
            val j = (i + 1) % count

            val ax = coordinates[i * 2]
            val ay = coordinates[i * 2 + 1]

            val bx = coordinates[j * 2]
            val by = coordinates[j * 2 + 1]

            val cross =
                (bx - ax) * (point.y - ay) -
                    (by - ay) * (point.x - ax)

            if (cross > 0.001f) positive = true
            if (cross < -0.001f) negative = true

            if (positive && negative) return false
        }

        return positive || negative
    }

    fun centre(): Offset {
        var x = 0f
        var y = 0f

        val count = coordinates.size / 2

        for (i in 0 until count) {
            x += coordinates[i * 2]
            y += coordinates[i * 2 + 1]
        }

        return Offset(
            x / count,
            y / count
        )
    }

    fun areaEstimate(): Float =
        bounds.width() * bounds.height()
}

private class ScreenLayer(
    val path: Path,
    val colour: Int
)

private class ScreenLabel(
    val bounds: RectF,
    val lines: List<String>,
    val textSize: Float,
    val foreground: Int,
    val background: Int,
    val border: Int,
    val anchor: Offset?,
    val seatId: String?
)

// ------------------------------------------------------------
// Projection cache and drawing
// ------------------------------------------------------------

private class RenderedRoom(
    private val world: RoomGeometry,
    private val camera: RoomCamera,
    private val density: Float,
    private val sp: Float,
    private val returnToSeat: Boolean = false
) {
    private val width = camera.width.toFloat()
    private val height = camera.height.toFloat()

    private val floor = ArrayList<ScreenLayer>()
    private val faces = ArrayList<ScreenFace>()

    private val labels = ArrayList<ScreenLabel>()

    private val paint = Paint(
        Paint.ANTI_ALIAS_FLAG
    ).apply {
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }

    private val pinchLabel: ScreenLabel?

    init {
        projectFloor()
        projectFurniture()

        pinchLabel = createPinchLabel()

        createSeatLabels()
        createDoorLabel()
    }

    private fun projectFloor() {
        for (layer in world.layers) {
            if (layer.polygons.isEmpty()) continue

            val path = Path()

            path.fillType = Path.FillType.WINDING

            for (polygon in layer.polygons) {
                val clipped = camera.clip(polygon)

                if (clipped.size < 3) continue

                val first = camera.project(
                    clipped.first()
                ) ?: continue

                path.moveTo(first.x, first.y)

                for (i in 1 until clipped.size) {
                    val p = camera.project(
                        clipped[i]
                    ) ?: continue

                    path.lineTo(p.x, p.y)
                }

                path.close()
            }

            if (!path.isEmpty) {
                floor.add(
                    ScreenLayer(
                        path = path,
                        colour = layer.colour
                    )
                )
            }
        }
    }

    private fun projectFurniture() {
        world.tree?.traverse(camera) { face ->
            projectFace(face)
        }
    }

    private fun projectFace(face: WorldFace) {
        val clipped = camera.clip(face.vertices)

        if (clipped.size < 3) return

        val coordinates = FloatArray(clipped.size * 2)

        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY

        for (i in clipped.indices) {
            val p = camera.project(clipped[i]) ?: return

            coordinates[i * 2] = p.x
            coordinates[i * 2 + 1] = p.y

            minX = min(minX, p.x)
            minY = min(minY, p.y)
            maxX = max(maxX, p.x)
            maxY = max(maxY, p.y)
        }

        if (
            maxX < 0f ||
            maxY < 0f ||
            minX > width ||
            minY > height
        ) return

        if (
            maxX - minX < 0.05f ||
            maxY - minY < 0.05f
        ) return

        var twiceArea = 0.0

        for (i in clipped.indices) {
            val j = (i + 1) % clipped.size

            twiceArea +=
                coordinates[i * 2].toDouble() *
                    coordinates[j * 2 + 1] -
                    coordinates[j * 2].toDouble() *
                    coordinates[i * 2 + 1]
        }

        if (abs(twiceArea) < 0.1) return

        val path = Path()

        path.moveTo(
            coordinates[0],
            coordinates[1]
        )

        for (i in 1 until clipped.size) {
            path.lineTo(
                coordinates[i * 2],
                coordinates[i * 2 + 1]
            )
        }

        path.close()

        faces.add(
            ScreenFace(
                path = path,
                colour = face.colour,
                seatId = face.seatId,
                coordinates = coordinates
            )
        )
    }

    /**
     * Faces are stored in far-to-near drawing order.
     * Reverse traversal finds the visible surface under a tap.
     *
     * An opaque wall or table ends the search even though
     * it does not carry a seat ID.
     */
    private fun visibleSeatAt(
        position: Offset
    ): String? {
        for (i in faces.lastIndex downTo 0) {
            val face = faces[i]

            if (face.contains(position)) {
                return face.seatId
            }
        }

        return null
    }

    fun seatAt(
        position: Offset
    ): String? {
        // A chair label under the measurement callout still counts as that chair.
        for (i in labels.lastIndex downTo 0) {
            val label = labels[i]

            if (
                label.seatId != null &&
                label.bounds.contains(
                    position.x,
                    position.y
                )
            ) {
                return label.seatId
            }
        }

        visibleSeatAt(position)?.let { return it }

        // On the flat map, a tap near a chair centre picks that chair, even where the
        // blocked area or the callout is drawn over it.
        if (camera.isFlat) {
            val centres = HashMap<String, Pair<Double, Double>>()
            for (st in world.seats) {
                camera.project(st.seat)?.let { centres[st.id] = it.x.toDouble() to it.y.toDouble() }
            }
            dev.johnk.makeroom.core.chairNearCentre(position.x.toDouble(), position.y.toDouble(), centres)?.let { return it }
        }

        return null
    }

    private fun withinPanel(
        p: Offset
    ): Boolean =
        p.x >= 0f &&
            p.x <= width &&
            p.y >= 0f &&
            p.y <= height

    private fun createPinchLabel(): ScreenLabel? {
        val ends = world.pinchSpanEnds ?: return null
        val text = world.pinchText ?: return null
        val point = (ends.first + ends.second) * 0.5

        val anchor = camera.project(point)
            ?: return null

        val margin = min(
            12f * density,
            width * 0.06f
        )

        val horizontalPadding = 14f * density
        val verticalPadding = 9f * density

        val available = (
            width -
                2f * margin -
                2f * horizontalPadding
        ).coerceAtLeast(1f)

        paint.textSize = 18f * sp

        val lines = if (
            paint.measureText(text) <= available
        ) {
            listOf(text)
        } else {
            val comma = text.indexOf(',')

            if (comma >= 0) {
                listOf(
                    text.substring(0, comma + 1),
                    text.substring(comma + 1).trim()
                )
            } else {
                listOf(text)
            }
        }

        val measuredWidth = lines.maxOf {
            paint.measureText(it)
        }.coerceAtLeast(1f)

        if (measuredWidth > available) {
            paint.textSize *= available / measuredWidth
        }

        val labelWidth = min(
            width - 2f * margin,
            lines.maxOf {
                paint.measureText(it)
            } + 2f * horizontalPadding
        ).coerceAtLeast(1f)

        val labelHeight = (
            paint.fontSpacing * lines.size +
                2f * verticalPadding
        ).coerceAtMost(
            (height - 2f * margin).coerceAtLeast(1f)
        )

        // Keep the callout outside the room outline, on the side with
        // more free panel space, so it never covers furniture.
        val room = world.room
        val corners = listOf(
            Vec(0.0, 0.0),
            Vec(room.widthCm, 0.0),
            Vec(0.0, room.depthCm),
            Vec(room.widthCm, room.depthCm),
        ).mapNotNull { camera.project(it) }
        val roomLeft = corners.minOfOrNull { it.x } ?: anchor.x
        val roomRight = corners.maxOfOrNull { it.x } ?: anchor.x
        val gapToEdge = 18f * density
        val leftOutside = roomLeft - gapToEdge - labelWidth
        val rightOutside = roomRight + gapToEdge
        val roomBottom = corners.maxOfOrNull { it.y } ?: anchor.y
        val fitsBeside = (leftOutside >= margin) || (rightOutside + labelWidth <= width - margin)
        val left = when {
            leftOutside >= margin -> leftOutside
            rightOutside + labelWidth <= width - margin -> rightOutside
            // No room beside the outline: keep the callout at the left edge, off the route.
            else -> margin
        }

        val safeTop = min(
            camera.safeTop + margin,
            max(margin, height - labelHeight - margin)
        )

        val gap = 34f * density

        val preferredTop = if (
            anchor.y - gap - labelHeight >= safeTop
        ) {
            anchor.y - gap - labelHeight
        } else {
            anchor.y + gap
        }

        // Beside the room, vertically centred, so the callout stays off the route and the doorway.
        val roomTop = corners.minOfOrNull { it.y } ?: anchor.y
        // Low on the left, level with the doorway, so the leader does not cross the A1 label.
        val beside = roomBottom - labelHeight - 8f * density
        val top = beside.coerceIn(
            safeTop,
            max(safeTop, height - margin - labelHeight)
        )

        return ScreenLabel(
            bounds = RectF(
                left,
                top,
                left + labelWidth,
                top + labelHeight
            ),
            lines = lines,
            textSize = paint.textSize,
            foreground = RED,
            background = WHITE,
            border = RED,
            anchor = anchor,
            seatId = null
        )
    }

    /** "Door" label just outside the entrance wall, on the flat map and the 3D model. */
    private fun createDoorLabel() {
        val anchor = camera.project(Vec(world.doorCentreX, -34.0)) ?: return
        if (anchor.x < 0f || anchor.x > width || anchor.y < 0f) return
        paint.textSize = 15f * sp
        val text = "Door"
        val w = paint.measureText(text) + 14f * density
        val h = paint.fontSpacing + 7f * density
        val cx = anchor.x.coerceIn(w / 2f + 2f, width - w / 2f - 2f)
        val cy = anchor.y.coerceIn(h / 2f + 2f, height - h / 2f - 2f)
        var bounds = RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)
        // The measurement callout can land under the doorway on the flat map. Keep "Door" clear of it
        // and of the chair labels, in every state, including after Undo.
        fun box(r: RectF) = dev.johnk.makeroom.core.LabelBox(r.left.toDouble(), r.top.toDouble(), r.right.toDouble(), r.bottom.toDouble())
        val placed = dev.johnk.makeroom.core.placeDoorLabel(
            box(bounds),
            pinchLabel?.bounds?.let { box(it) },
            labels.map { box(it.bounds) },
            width.toDouble(),
            height.toDouble(),
            (8f * density).toDouble()
        )
        bounds = RectF(placed.left.toFloat(), placed.top.toFloat(), placed.right.toFloat(), placed.bottom.toFloat())
        if (pinchLabel != null && RectF.intersects(bounds, pinchLabel.bounds)) return
        if (labels.any { RectF.intersects(bounds, it.bounds) }) return
        labels.add(
            ScreenLabel(
                bounds = bounds,
                lines = listOf(text),
                textSize = paint.textSize,
                foreground = NAVY,
                background = WHITE,
                border = NAVY,
                anchor = null,
                seatId = null
            )
        )
    }

    /**
     * A chair label is shown only if its anchor is visible.
     * The selected seat gets first choice of label space.
     */
    private fun createSeatLabels() {
        val ordered = world.seats.sortedByDescending {
            it.guest
        }

        for (seat in ordered) {
            val candidates = ArrayList<Offset>()

            camera.project(seat.seat)?.let {
                candidates.add(it)
            }

            camera.project(seat.back)?.let {
                candidates.add(it)
            }

            val visibleFaces = faces
                .filter {
                    it.seatId == seat.id
                }
                .sortedByDescending {
                    it.areaEstimate()
                }

            for (face in visibleFaces.take(8)) {
                candidates.add(face.centre())
            }

            val text = when {
                seat.tucked -> "${seat.id} · in"
                else -> seat.id
            }

            paint.textSize = if (seat.guest) {
                17f * sp
            } else {
                15f * sp
            }

            val w = paint.measureText(text) +
                14f * density

            val h = paint.fontSpacing +
                7f * density

            for (p in candidates) {
                if (!withinPanel(p)) continue

                if (visibleSeatAt(p) != seat.id) {
                    continue
                }

                val bounds = RectF(
                    p.x - w / 2f,
                    p.y - h / 2f,
                    p.x + w / 2f,
                    p.y + h / 2f
                )

                if (
                    bounds.left < 2f ||
                    bounds.right > width - 2f ||
                    bounds.top < camera.safeTop ||
                    bounds.bottom > height - 2f
                ) continue

                if (
                    pinchLabel != null &&
                    RectF.intersects(
                        bounds,
                        pinchLabel.bounds
                    )
                ) continue

                val overlaps = labels.any {
                    RectF.intersects(
                        bounds,
                        it.bounds
                    )
                }

                if (overlaps) continue

                labels.add(
                    ScreenLabel(
                        bounds = bounds,
                        lines = listOf(text),
                        textSize = paint.textSize,
                        foreground = if (seat.guest) {
                            WHITE
                        } else {
                            NAVY
                        },
                        background = if (seat.guest) {
                            NAVY
                        } else {
                            WHITE
                        },
                        border = if (seat.guest) {
                            WHITE
                        } else {
                            0xFFBBC6D4.toInt()
                        },
                        anchor = null,
                        seatId = seat.id
                    )
                )

                break
            }
        }
    }

    fun draw(canvas: NativeCanvas) {
        val saved = canvas.save()

        canvas.clipRect(
            0f,
            0f,
            width,
            height
        )

        canvas.drawColor(WHITE)

        paint.style = Paint.Style.FILL

        for (layer in floor) {
            paint.color = layer.colour
            canvas.drawPath(layer.path, paint)
        }

        // A narrow same-colour stroke closes subpixel seams
        // between fragments sharing the same original face.
        paint.style = Paint.Style.FILL_AND_STROKE
        paint.strokeWidth = 0.65f

        for (face in faces) {
            paint.color = face.colour
            canvas.drawPath(face.path, paint)
        }

        for (label in labels) {
            drawLabel(
                canvas = canvas,
                label = label
            )
        }

        pinchLabel?.let { label ->
            drawLeader(
                canvas = canvas,
                label = label
            )

            drawLabel(
                canvas = canvas,
                label = label
            )
        }

        canvas.restoreToCount(saved)
    }

    private fun drawLeader(
        canvas: NativeCanvas,
        label: ScreenLabel
    ) {
        val anchor = label.anchor ?: return
        val rect = label.bounds

        val edgeX = anchor.x.coerceIn(
            rect.left,
            rect.right
        )

        val edgeY = anchor.y.coerceIn(
            rect.top,
            rect.bottom
        )

        paint.style = Paint.Style.STROKE

        paint.color = WHITE
        paint.strokeWidth = 5f * density

        canvas.drawLine(
            anchor.x,
            anchor.y,
            edgeX,
            edgeY,
            paint
        )

        paint.color = RED
        paint.strokeWidth = 2.2f * density

        canvas.drawLine(
            anchor.x,
            anchor.y,
            edgeX,
            edgeY,
            paint
        )

    }

    private fun drawLabel(
        canvas: NativeCanvas,
        label: ScreenLabel
    ) {
        val rect = label.bounds
        val isMeasurement = label.anchor != null

        val radius = if (isMeasurement) {
            12f * density
        } else {
            8f * density
        }

        paint.style = Paint.Style.FILL

        if (isMeasurement) {
            paint.color = 0x19011F5B

            canvas.drawRoundRect(
                rect.left + 2f * density,
                rect.top + 3f * density,
                rect.right + 2f * density,
                rect.bottom + 3f * density,
                radius,
                radius,
                paint
            )
        }

        paint.color = label.background

        canvas.drawRoundRect(
            rect,
            radius,
            radius,
            paint
        )

        paint.style = Paint.Style.STROKE
        paint.color = label.border

        paint.strokeWidth = if (isMeasurement) {
            2f * density
        } else {
            1f * density
        }

        canvas.drawRoundRect(
            rect,
            radius,
            radius,
            paint
        )

        paint.style = Paint.Style.FILL
        paint.color = label.foreground
        paint.textSize = label.textSize
        paint.textAlign = Paint.Align.CENTER

        val metrics = paint.fontMetrics
        val spacing = paint.fontSpacing

        val firstBaseline =
            rect.centerY() -
                (
                    (label.lines.size - 1) *
                        spacing
                ) / 2f -
                (metrics.ascent + metrics.descent) / 2f

        for (i in label.lines.indices) {
            canvas.drawText(
                label.lines[i],
                rect.centerX(),
                firstBaseline + i * spacing,
                paint
            )
        }
    }
}
