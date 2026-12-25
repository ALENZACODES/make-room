package dev.johnk.makeroom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.SegmentSlider
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.dsl.Form
import com.pico.spatial.ui.foundation.dsl.Placement
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.WindowContainer
import com.pico.spatial.ui.foundation.dsl.WindowContainerSize
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.platform.LengthUnit
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import dev.johnk.makeroom.core.BoxKind
import dev.johnk.makeroom.core.Pt
import dev.johnk.makeroom.core.Room
import dev.johnk.makeroom.core.SceneSnapshot
import dev.johnk.makeroom.core.boxes
import dev.johnk.makeroom.core.Ada2010
import dev.johnk.makeroom.core.ChairChange
import dev.johnk.makeroom.core.DinnerResult
import dev.johnk.makeroom.core.Moment
import dev.johnk.makeroom.core.MoveSheetText
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

const val TIMELINE_WINDOW = "TimelineWindow"
/** Set to true once the life-size view has been checked on the emulator. */
const val LIFE_SIZE_READY = true

const val MOVE_SHEET_WINDOW = "MoveSheetWindow"

private const val MODEL_WINDOW = "ModelWindow"

private const val MODEL_SCALE = 0.1
private const val METRES_PER_CM = MODEL_SCALE / 100.0

// Change this only if the device expects radians.
private const val USE_DEGREES = true

internal fun SpatialAppScope.registerModelWindow() {
    WindowContainer(
        id = MODEL_WINDOW,
        form = Form.Volumetric,
        properties = {
            defaultSize = WindowContainerSize(
                0.6f,
                0.6f,
                0.6f,
                LengthUnit.Meters,
            )
            enableMaterialBackground = false
        },
    ) {
        ModelWindow()
    }
}

@Composable
private fun ModelWindow() {
    val navigator = LocalSpatialNavigator.current
    val state = DinnerState
    val room = state.room
    val scene = state.scene()
    val guestWidthCm = state.guest.widthCm
    val select: (String) -> Unit = { state.chooseSeat(it) }

    key(room) {
        val canvas = remember { mutableStateOf(false) }

        Column(Modifier.fillMaxSize()) {
          Box(Modifier.weight(1f).fillMaxWidth()) {
            if (canvas.value) {
                BoxModelView(
                    room = room,
                    scene = scene,
                    guestWidthCm = guestWidthCm,
                    onBoxTap = select,
                    modifier = Modifier.fillMaxSize(),
                    mode = RoomViewMode.MODEL,
                    yawDeg = 35.0,
                    pitchDeg = 35.0,
                    doorWidthCm = 90.0,
                )
            } else {
                val model = remember { Tabletop(room) }
                val context = LocalContext.current

                DisposableEffect(model) {
                    onDispose {
                        model.clear()
                    }
                }

                fun drawModel(content: SpatialViewContent) {
                    try {
                        model.show(content, scene, guestWidthCm)
                    } catch (_: Exception) {
                        canvas.value = true
                    }
                }

                SpatialView(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(model, context) {
                            detectSpatialTapGesture(
                                context,
                                TargetEntity.any(),
                            ) { tap ->
                                if (model.isClosePad(tap.targetEntity)) {
                                    navigator.closeWindowContainer(MODEL_WINDOW)
                                } else {
                                    model.chairFor(tap.targetEntity)
                                        ?.let(select)
                                }
                            }
                        },
                    initial = { content, _ ->
                        drawModel(content)
                    },
                    update = { content, _ ->
                        drawModel(content)
                    },
                )

                val issue = scene.blockedLeg()

                if (!state.solving && issue?.pinch != null) {
                    BasicText(
                        text = cm1(issue.gapCm) + " cm here, " +
                            cm1(guestWidthCm) + " cm needed",
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 16.dp)
                            .background(
                                Palette.white,
                                RoundedCornerShape(10.dp),
                            )
                            .padding(12.dp),
                        style = TextStyle(
                            color = Palette.red,
                            fontSize = 40.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                }
            }

          }
          Box(Modifier.fillMaxWidth().background(Palette.white).padding(vertical = 10.dp)) {
            BasicText(
                text = "Close",
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .background(
                        Palette.white,
                        RoundedCornerShape(10.dp),
                    )
                    .clickable {
                        navigator.closeWindowContainer()
                    }
                    .padding(12.dp),
                style = TextStyle(
                    color = Palette.navy,
                    fontSize = 44.sp,
                ),
            )
          }
        }
    }
}

private fun modelAngle(degrees: Double): Float =
    if (USE_DEGREES) {
        degrees.toFloat()
    } else {
        Math.toRadians(degrees).toFloat()
    }

private fun modelVector(
    x: Double,
    y: Double,
    z: Double,
): Vector3 = Vector3(
    x.toFloat(),
    y.toFloat(),
    z.toFloat(),
)

private fun Entity.editPose(
    edit: TransformComponent.() -> Unit,
) {
    val pose = components.get(TransformComponent::class.java)
        ?: TransformComponent()

    pose.edit()
    components.set(pose)
}

/**
 * Each chair owns its translation and its seat material.
 * All six child meshes keep their local transforms.
 */
private class ChairNode(
    val parent: Entity,
    val finish: UnlitMaterial,
) {
    var centre: Pt? = null
    var tint: String? = null
}

/**
 * One tabletop belongs to one room and one spatial view.
 */
private class Tabletop(
    private val room: Room,
) {
    private val mesh by lazy {
        MeshResource.createBox(
            Vector3(1f, 1f, 1f),
            0f,
        )
    }

    private val paints = mutableMapOf<String, UnlitMaterial>()
    private val chairs = mutableMapOf<String, ChairNode>()
    private val targets = mutableMapOf<Entity, String>()

    private var owner: SpatialViewContent? = null
    private var root: Entity? = null
    private var marks: Entity? = null
    private var closePad: Entity? = null

    /** True when the tapped entity is the 3D close pad. */
    fun isClosePad(hit: Entity?): Boolean {
        val pad = closePad ?: return false
        var node = hit
        while (node != null) {
            if (node === pad) return true
            node = node.getParent()
        }
        return false
    }

    private fun addClosePad(content: SpatialViewContent) {
        if (closePad != null) return
        val pad = ModelEntity(mesh, solid("#011F5B"))
        pad.editPose {
            position = Vector3(0f, -0.25f, 0.12f)
            scaleVector = Vector3(0.20f, 0.05f, 0.06f)
        }
        pad.components.set(InteractableComponent())
        pad.createCollisionShapes(true)
        content.addEntity(pad)
        closePad = pad
    }

    // Top-level pieces handed to the view. On this emulator an empty
    // root entity added to the view never draws its children, while the
    // same pieces draw when each one is added to the view directly.
    private val shown = mutableListOf<Entity>()
    private val tilted = mutableMapOf<Entity, Pair<Vector3, EulerAngles>>()

    private var lastScene: SceneSnapshot? = null
    private var lastWidth = 0.0

    private fun solid(hex: String): UnlitMaterial =
        paints.getOrPut(hex) {
            UnlitMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4.fromSRGBHex(hex))
            }
        }

    private val band by lazy {
        try {
            UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                setBaseColor(
                    Color4.fromSRGBHex(Layer3D.BAND.hex),
                )
                setOpacity(0.25f)
            }
        } catch (_: Exception) {
            solid("#D5DFEE")
        }
    }

    /**
     * Convert a point in room centimetres to tabletop metres.
     * The entrance wall is on the positive Z side.
     */
    private fun positionOf(
        point: Pt,
        upCm: Double,
    ): Vector3 = modelVector(
        (point.x - room.widthCm / 2) * METRES_PER_CM,
        upCm * METRES_PER_CM,
        (room.depthCm / 2 - point.y) * METRES_PER_CM,
    )

    /**
     * Every visible object shares the same unit box mesh.
     * Dimensions and translation are already in metres.
     */
    private fun box(
        parent: Entity,
        paint: UnlitMaterial,
        centre: Vector3,
        size: Vector3,
        yaw: Double,
    ): Entity {
        val part = ModelEntity(mesh, paint)

        part.editPose {
            position = centre
            scaleVector = size
            eulerAngles = EulerAngles(
                0f,
                modelAngle(yaw),
                0f,
            )
        }

        check(parent.addChild(part))
        return part
    }

    /**
     * Walls and floor markings arrive in full-size centimetres.
     */
    private fun piece(
        parent: Entity,
        p: FloorPiece,
    ) {
        val layer = p.layer
        val m = METRES_PER_CM

        val paint = if (layer == Layer3D.BAND) {
            band
        } else {
            solid(layer.hex)
        }

        box(
            parent = parent,
            paint = paint,
            centre = positionOf(p.centre, layer.up),
            size = modelVector(
                p.length * m,
                layer.height * m,
                p.width * m,
            ),
            yaw = p.yaw,
        )
    }

    /**
     * Build the permanent room geometry once.
     */
    private fun build(
        parent: Entity,
        scene: SceneSnapshot,
    ) {
        val boxes = scene.boxes(
            room,
            scale = MODEL_SCALE,
        )

        // The core has already scaled these dimensions.
        for (b in boxes) {
            val hex = when (b.kind) {
                BoxKind.FLOOR -> "#F8F9FB"

                BoxKind.TABLE -> {
                    if (b.id == "table") {
                        "#CED3D9"
                    } else {
                        "#939DA9"
                    }
                }

                BoxKind.FURNITURE -> "#B8C1CB"

                else -> continue
            }

            box(
                parent = parent,
                paint = solid(hex),
                centre = modelVector(b.cx, b.cy, b.cz),
                size = modelVector(b.sx, b.sy, b.sz),
                yaw = b.rotationDeg,
            )
        }

        room.modelWalls().forEach {
            piece(parent, it)
        }

        val byId = boxes.associateBy { it.id }

        for (placement in scene.chairs) {
            val id = placement.chair.id
            val seat = byId.getValue(id)

            val group = Entity()
            check(parent.addChild(group))

            val finish = UnlitMaterial.create(
                BlendingMode.OPAQUE,
            )

            val node = ChairNode(group, finish)
            chairs[id] = node
            targets[group] = id

            val partIds = listOf(
                id,
                "$id-back",
            ) + List(4) { "$id-leg$it" }

            for (partId in partIds) {
                val b = byId.getValue(partId)

                val paint = if (
                    partId == id || partId == "$id-back"
                ) {
                    finish
                } else {
                    solid("#7D8A9A")
                }

                // The chair origin sits on the floor beneath
                // the seat centre. Child offsets stay constant.
                val child = box(
                    parent = group,
                    paint = paint,
                    centre = modelVector(
                        b.cx - seat.cx,
                        b.cy,
                        b.cz - seat.cz,
                    ),
                    size = modelVector(
                        b.sx,
                        b.sy,
                        b.sz,
                    ),
                    yaw = b.rotationDeg,
                )

                child.components.set(InteractableComponent())
                targets[child] = id
            }

            // Generate collision shapes only for chair meshes.
            group.createCollisionShapes(true)
        }
    }

    /**
     * A tap can report the mesh or its containing chair.
     */
    fun chairFor(hit: Entity?): String? {
        var node = hit

        while (node != null) {
            targets[node]?.let { return it }
            node = node.getParent()
        }

        return null
    }

    /**
     * Chair movement changes only the parent translation.
     * Selection and tucked status change the chair material.
     */
    private fun updateChairs(scene: SceneSnapshot) {
        for (placement in scene.chairs) {
            val id = placement.chair.id
            val node = chairs.getValue(id)

            if (node.centre != placement.centre) {
                tilted.remove(node.parent)
                node.parent.editPose {
                    position = positionOf(
                        placement.centre,
                        0.0,
                    )
                }
                if (node.parent in shown) {
                    tiltIntoView(node.parent)
                }

                node.centre = placement.centre
            }

            val tint = when {
                placement.isGuestSeat -> "#011F5B"
                placement.keptTucked -> "#697E99"
                else -> "#AFB9C5"
            }

            if (node.tint != tint) {
                node.finish.setBaseColor(
                    Color4.fromSRGBHex(tint),
                )

                node.tint = tint
            }
        }
    }

    /**
     * Floor markings have their own replaceable parent.
     */
    private fun updateMarks(
        parent: Entity,
        scene: SceneSnapshot,
        guestWidthCm: Double,
    ) {
        val previous = lastScene

        if (
            previous != null &&
            previous.check == scene.check &&
            previous.cellCm == scene.cellCm &&
            previous.blockedCells == scene.blockedCells &&
            lastWidth == guestWidthCm
        ) {
            return
        }

        marks?.let { old ->
            if (shown.remove(old)) {
                owner?.removeEntity(old)
            } else {
                parent.removeChild(old)
            }
            tilted.remove(old)
            old.destroy(true)
        }

        val layer = Entity()
        marks = layer

        check(parent.addChild(layer))

        scene.modelMarks(guestWidthCm).forEach {
            piece(layer, it)
        }
    }

    /**
     * Both spatial callbacks use this method. Repeated calls
     * with the same snapshot leave the entity tree alone.
     */
    fun show(
        content: SpatialViewContent,
        scene: SceneSnapshot,
        guestWidthCm: Double,
    ) {
        if (owner !== content) {
            clear()
        }

        val firstBuild = root == null

        val parent = root ?: Entity().also { modelRoot ->
            root = modelRoot
            owner = content

            modelRoot.editPose {
                position = Vector3(0f, 0f, 0f)

                eulerAngles = EulerAngles(
                    modelAngle(-50.0),
                    0f,
                    0f,
                )
            }

            build(modelRoot, scene)
        }

        if (
            !firstBuild &&
            lastScene == scene &&
            lastWidth == guestWidthCm
        ) {
            return
        }

        updateChairs(scene)
        updateMarks(parent, scene, guestWidthCm)

        if (firstBuild) {
            addClosePad(content)
            content.addEntity(parent)
            for (piece in parent.getChildren().toList()) {
                parent.removeChild(piece)
                tiltIntoView(piece)
                content.addEntity(piece)
                shown.add(piece)
            }
        } else {
            marks?.let { layer ->
                if (layer !in shown) {
                    parent.removeChild(layer)
                    tiltIntoView(layer)
                    content.addEntity(layer)
                    shown.add(layer)
                }
            }
        }

        lastScene = scene
        lastWidth = guestWidthCm
    }

    /**
     * Release the hierarchy when the window closes,
     * the room changes or the canvas is selected.
     */
    /**
     * Turns one top-level piece by the tabletop pitch around the
     * room centre, so the model is seen from above and in front.
     */
    private fun tiltIntoView(piece: Entity) {
        if (piece in tilted) return
        val pose: TransformComponent = piece.components.get(TransformComponent::class.java)
            ?: TransformComponent()
        val base = pose.position
        val baseRot = pose.eulerAngles
        tilted[piece] = base to baseRot
        val a = Math.toRadians(50.0)
        val c = Math.cos(a).toFloat()
        val sn = Math.sin(a).toFloat()
        pose.position = Vector3(
            base.x,
            base.y * c - base.z * sn,
            base.y * sn + base.z * c,
        )
        pose.eulerAngles = EulerAngles(
            baseRot.pitch + modelAngle(50.0),
            baseRot.yaw,
            baseRot.roll,
        )
        piece.components.set(pose)
    }

    fun clear() {
        for (piece in shown) {
            runCatching {
                owner?.removeEntity(piece)
            }
            runCatching {
                piece.destroy(true)
            }
        }
        shown.clear()
        tilted.clear()
        closePad?.let { pad ->
            runCatching { owner?.removeEntity(pad) }
            runCatching { pad.destroy(true) }
        }
        closePad = null
        root?.let { modelRoot ->

            runCatching {
                modelRoot.destroy(true)
            }
        }

        targets.clear()
        chairs.clear()

        marks = null
        root = null
        owner = null
        lastScene = null
        lastWidth = 0.0
    }
}

private fun cm(v: Double): String = v.roundToInt().toString()

private fun cm1(v: Double): String {
    val r = Math.round(v * 10) / 10.0
    return if (r == r.toLong().toDouble()) r.toLong().toString() else r.toString()
}

@Composable
private fun ActionButton(label: String, onClick: () -> Unit) {
    Button(onClick = onClick) { Text(label) }
}

/** Show the plan: always filled navy, so it reads as the main action. */
@Composable
private fun PlanButton(label: String, selected: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(if (selected) Palette.navy else Palette.navy, Palette.white),
    ) { Text(if (selected) "\u2713 " + label else label) }
}

/** A choice button that is filled when it is the current choice. */
@Composable
private fun ChoiceButton(label: String, selected: Boolean, onClick: () -> Unit) {
    if (selected) {
        Button(
            onClick = onClick,
            colors = ButtonDefaults.buttonColors(Palette.navy, Palette.white),
        ) { Text(label) }
    } else {
        Button(onClick = onClick) { Text(label) }
    }
}

@Composable
private fun Body(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier = modifier, style = PicoTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal))

private val introText = listOf(
    "1 of 3. Pick the guest's seat with the seat buttons, or tap a chair in the room.",
    "2 of 3. Step through the dinner in the Timeline on your left.",
    "3 of 3. Press Show the plan to see who keeps a chair tucked in.",
)

@Composable
private fun Intro() {
    val state = DinnerState
    val step = state.introStep
    if (step > 2) return
    LaunchedEffect(step) {
        delay(7000)
        state.advanceIntro(step)
    }
    Column(Modifier.fillMaxWidth().background(Palette.floor, RoundedCornerShape(12.dp)).padding(12.dp)) {
        Text(introText[step], style = PicoTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (step < 2) ActionButton("Next") { state.advanceIntro(step) }
            ActionButton("Skip") { state.skipIntro() }
        }
    }
}


/** Fixed strip under the canvas: route status and turning numbers. */
@Composable
private fun StatusStrip(scene: SceneSnapshot) {
    val state = DinnerState
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .background(Palette.floor, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        if (state.solving) {
            Body("Working out the plan for seat " + state.seatId + "...")
            return@Column
        }
        Body(momentStatus(scene.check, state.showPlan))
        if (!scene.check.ok) {
            scene.blockedLeg()?.takeIf { it.pinch != null }?.let {
                Text(
                    "Tightest point: " + cm1(it.gapCm) + " cm here, " + cm1(state.guest.widthCm) + " cm needed.",
                    color = Palette.red,
                    style = PicoTheme.typography.titleMedium,
                )
            }
        } else {
            turningLines(scene.check, state.guest.turningDiameterCm).forEach { Body(it) }
        }
        if (!scene.check.seatSpaceFits) {
            Body(
                "Space at the seat: a " + cm1(state.guest.widthCm) + " x " + cm1(state.guest.lengthCm) +
                    " cm clear space does not fit beside the seat.",
            )
        }
    }
}

/** Room window: the dining room as a 3D tabletop model or a flat map, with the controls. */
@Composable
fun RoomWindow(modifier: Modifier = Modifier) {
    val state = DinnerState
    val navigator = LocalSpatialNavigator.current
    // The side windows sit mostly outside the emulator frame, so the
    // Timeline and the Move Sheet open as panels inside the Room.
    val panel = remember { mutableStateOf(0) }
    var volumeOpen by remember { mutableStateOf(false) }
    val scene = state.scene()
    Row(modifier = modifier.fillMaxSize().background(Palette.white).padding(20.dp)) {
        Column(modifier = Modifier.width(330.dp).fillMaxHeight().verticalScroll(rememberScrollState())) {
            Text("Make Room", style = PicoTheme.typography.titleLarge)
            Body("Same table. Same seat. Nobody has to get up.")
            Spacer(Modifier.height(12.dp))

            Text("Room", style = PicoTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.rooms.forEachIndexed { i, room ->
                    ChoiceButton(room.name, i == state.roomIndex) { state.chooseRoom(i) }
                }
            }
            Spacer(Modifier.height(12.dp))

            Text("Guest seat: " + state.seatId, style = PicoTheme.typography.titleMedium)
            Body("Pick a seat with the buttons, or tap a chair in the room.")
            for (row in listOf("B", "A")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.room.chairs.filter { it.id.startsWith(row) }.forEach { chair ->
                        ChoiceButton(chair.id, chair.id == state.seatId) { state.chooseSeat(chair.id) }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
            Spacer(Modifier.height(8.dp))

            Text("Moment: " + state.moment.label, style = PicoTheme.typography.titleMedium)
            for (row in Moment.entries.chunked(2)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { m ->
                        val plan = if (state.showPlan) state.result?.best else state.result?.current
                        val check = plan?.checks?.firstOrNull { it.moment == m }
                        val word = when {
                            check == null -> ""
                            check.ok -> " open"
                            else -> " blocked"
                        }
                        ChoiceButton(m.label + word, m == state.moment) { state.chooseMoment(m) }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
            Body(
                when {
                    state.solving -> "Working out the plan for seat " + state.seatId + "..."
                    else -> momentStatus(scene.check, state.showPlan)
                },
            )
            if (!state.solving && !scene.check.ok) {
                scene.blockedLeg()?.takeIf { it.pinch != null }?.let {
                    Text(
                        "Tightest point: " + cm1(it.gapCm) + " cm here, " + cm1(state.guest.widthCm) + " cm needed.",
                        color = Palette.red,
                        style = PicoTheme.typography.titleMedium,
                    )
                }
            }
            if (!state.solving && scene.check.ok) {
                turningLines(scene.check, state.guest.turningDiameterCm).forEach { Body(it) }
            }
            if (!state.solving && !scene.check.seatSpaceFits) {
                Body(
                    "Space at the seat: a " + cm1(state.guest.widthCm) + " x " + cm1(state.guest.lengthCm) +
                        " cm clear space does not fit beside the seat.",
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PlanButton(if (state.showPlan) "Showing the plan" else "Show the plan", state.showPlan) { state.setPlanShown(!state.showPlan) }
            }
            Spacer(Modifier.height(12.dp))
            Text("View", style = PicoTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceButton("3D model", state.view == RoomView.MODEL) { state.chooseView(RoomView.MODEL) }
                ChoiceButton("Flat map", state.view == RoomView.FLAT) { state.chooseView(RoomView.FLAT) }
            }
            Spacer(Modifier.height(6.dp))

            val volumeFailed = remember { mutableStateOf(false) }

            ActionButton("Open 3D model window") {
                volumeFailed.value = false

                try {
                    navigator.openWindowContainer(MODEL_WINDOW)
                } catch (_: Exception) {
                    volumeFailed.value = true
                }
            }

            if (volumeFailed.value) {
                Body("The 3D window is unavailable. The Room view is still available.")
            }

            if (LIFE_SIZE_READY) {
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceButton("Stand in the room", state.view == RoomView.LIFE_SIZE) { state.chooseView(RoomView.LIFE_SIZE) }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceButton("Timeline", panel.value == 1) { panel.value = if (panel.value == 1) 0 else 1 }
                ChoiceButton("Move Sheet", panel.value == 2) { panel.value = if (panel.value == 2) 0 else 2 }
            }
            Spacer(Modifier.height(16.dp))
            Legend(state.view, scene, planShown = state.showPlan)
        }
        Spacer(Modifier.width(12.dp))
        val mode = when (state.view) {
            RoomView.MODEL -> RoomViewMode.MODEL
            RoomView.FLAT -> RoomViewMode.MAP
            RoomView.LIFE_SIZE -> if (LIFE_SIZE_READY) RoomViewMode.STAND else RoomViewMode.MODEL
        }
        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        if (panel.value == 1) {
            TimelineWindow()
        } else if (panel.value == 2) {
            MoveSheetWindow()
        } else {
        BoxModelView(
            room = state.room,
            scene = scene,
            guestWidthCm = state.guest.widthCm,
            mode = mode,
            onBoxTap = { state.chooseSeat(it) },
            modifier = Modifier.fillMaxSize(),
            yawDeg = 35.0,
            pitchDeg = 35.0,
            doorWidthCm = 90.0,
        )
        if (state.introStep <= 2) {
            Box(Modifier.align(Alignment.BottomCenter).padding(12.dp).width(420.dp)) { Intro() }
        }
        }
        }
        StatusStrip(scene)
        }
    }
}

private fun momentStatus(check: dev.johnk.makeroom.core.MomentCheck, withPlan: Boolean): String {
    val layout = if (withPlan) "With the plan" else "As it is"
    if (!check.ok) return layout + ": the route is blocked."
    val tight = tightTurns(check)
    return if (tight.isEmpty()) layout + ": the route to the seat and back is open."
    else layout + ": the route is open. Turning " + tight + " is tight."
}

/** Turning space at the door and at the seat, with the free diameter and the diameter needed. */
fun turningLines(check: dev.johnk.makeroom.core.MomentCheck, needCm: Double): List<String> {
    val out = mutableListOf<String>()
    val door = !check.toSeat.turnAtDoorFits || !check.backToDoor.turnAtDoorFits
    val seat = !check.toSeat.turnAtSeatFits || !check.backToDoor.turnAtSeatFits
    if (door) out.add("Turning at the door: " + cm1(minOf(check.toSeat.doorTurnCm, check.backToDoor.doorTurnCm)) + " cm free, " + cm1(needCm) + " cm needed.")
    if (seat) out.add("Turning at the seat: " + cm1(minOf(check.toSeat.seatTurnCm, check.backToDoor.seatTurnCm)) + " cm free, " + cm1(needCm) + " cm needed.")
    return out
}

/** Which ends of an open route have no turning space within 150 cm, or an empty string. */
fun tightTurns(check: dev.johnk.makeroom.core.MomentCheck): String {
    val door = !check.toSeat.turnAtDoorFits || !check.backToDoor.turnAtDoorFits
    val seat = !check.toSeat.turnAtSeatFits || !check.backToDoor.turnAtSeatFits
    return when {
        door && seat -> "at the door and at the seat"
        door -> "at the door"
        seat -> "at the seat"
        else -> ""
    }
}

@Composable
private fun Legend(view: RoomView, scene: dev.johnk.makeroom.core.SceneSnapshot, planShown: Boolean) {
    val blocked = !scene.check.ok
    Text("Legend", style = PicoTheme.typography.titleMedium)
    Body("Navy line: route to the seat.")
    Body("Light navy band: the guest's full width along the route.")
    if (!blocked) Body("Dashed navy line: route back to the door.")
    Body("Pale red floor: the guest does not fit there.")
    if (blocked) {
        Body("Red line and red band: the way the guest would go where it does not fit.")
        Body("Short red marks across the band near B3: the band edge where the guest's width meets a pulled-out chair.")
        Body("Red dimension line: the narrowest gap, with its width.")
    }
    Body("Dark navy chair: the guest's seat.")
    val tucked = scene.chairs.any { it.keptTucked }
    if (planShown && tucked) Body("Chair marked \"in\": kept tucked in.")
    val moved = planShown && scene.chairs.any { cp ->
        if (cp.isGuestSeat) false else {
            val original = dev.johnk.makeroom.core.chairFootprint(cp.chair, scene.moment)
            original.indices.any { i ->
                kotlin.math.abs(original[i].x - cp.footprint[i].x) > 0.1 || kotlin.math.abs(original[i].y - cp.footprint[i].y) > 0.1
            }
        }
    }
    if (moved) Body("Dashed red outline: where a moved chair was.")
    if (view != RoomView.LIFE_SIZE) Body("Door: the doorway in the near wall.")
}

/** Timeline window: step through arrival, seated, mid-meal and return. */
@Composable
fun TimelineWindow(modifier: Modifier = Modifier) {
    val state = DinnerState
    val moments = Moment.entries
    Column(modifier = modifier.fillMaxSize().background(Palette.white).padding(24.dp).verticalScroll(rememberScrollState())) {
        Text("Timeline", style = PicoTheme.typography.titleLarge)
        Body("Seat " + state.seatId + " in the " + state.room.name.lowercase() + ".")
        Spacer(Modifier.height(12.dp))
        // Keyed on the moment so the slider follows the buttons as well as drags.
        key(state.moment) {
            SegmentSlider(
                initialStep = state.moment.ordinal,
                segmentCount = moments.size,
                onStepChange = { i -> state.chooseMoment(moments[i.coerceIn(0, moments.size - 1)]) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            moments.forEach { m -> Body(m.label) }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionButton("Previous") { state.stepMoment(-1) }
            moments.forEach { m ->
                ChoiceButton(m.label, m == state.moment) { state.chooseMoment(m) }
            }
            ActionButton("Next") { state.stepMoment(1) }
        }
        Spacer(Modifier.height(12.dp))
        Body(momentNote(state.moment))
        Spacer(Modifier.height(12.dp))

        val result = state.result
        if (result == null) {
            Text("Working out the plan for seat " + state.seatId + "...", style = PicoTheme.typography.titleMedium)
        } else {
            TimelineTable(result)
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlanButton(if (state.showPlan) "Showing the plan" else "Show the plan", state.showPlan) { state.setPlanShown(!state.showPlan) }
        }
    }
}

@Composable
private fun TimelineTable(result: DinnerResult) {
    val state = DinnerState
    StatusRow("Moment", "As it is", "With the plan", false, header = true)
    for (m in Moment.entries) {
        val c = result.current.checks.first { it.moment == m }
        val b = result.best?.checks?.first { it.moment == m }
        StatusRow(
            m.label,
            openLabel(c),
            if (b == null) "no plan" else openLabel(b),
            m == state.moment,
        )
    }
}

private fun openLabel(c: dev.johnk.makeroom.core.MomentCheck): String =
    if (!c.ok) "blocked" else if (tightTurns(c).isEmpty()) "open" else "open, tight turn"

@Composable
private fun StatusChip(status: String) {
    val (bg, fg, mark) = when (status) {
        "open" -> Triple(Palette.tucked, Palette.white, "\u2713 open")
        "blocked" -> Triple(Palette.red, Palette.white, "\u2715 blocked")
        else -> Triple(Palette.floor, Palette.navy, status)
    }
    Text(mark, color = fg, modifier = Modifier.background(bg, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 2.dp), style = PicoTheme.typography.titleMedium)
}

@Composable
private fun StatusRow(a: String, b: String, c: String, current: Boolean, header: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().background(if (current) Palette.floor else Palette.white, RoundedCornerShape(8.dp)).padding(vertical = 6.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (header) {
            Text(a, Modifier.width(150.dp), style = PicoTheme.typography.titleMedium)
            Text(b, Modifier.width(140.dp), style = PicoTheme.typography.titleMedium)
            Text(c, Modifier.width(140.dp), style = PicoTheme.typography.titleMedium)
        } else {
            Body((if (current) "\u25B6 " else "") + a, Modifier.width(150.dp))
            Row(Modifier.width(140.dp)) { StatusChip(b) }
            Row(Modifier.width(140.dp)) { StatusChip(c) }
        }
    }
}

private fun momentNote(m: Moment): String =
    when (m) {
        Moment.ARRIVAL -> "Arrival: guests come in and the chairs are still tucked in."
        Moment.SEATED -> "Seated: everyone is at the table with chairs tucked in."
        Moment.MID_MEAL -> "Mid-meal: occupied chairs are pulled out from the table."
        Moment.RETURN -> "Return: the guest comes back to the same seat, with chairs still pulled out."
    }

/** Move Sheet window: the chosen plan as a short list, with before and after counts, and the guest size. */
@Composable
fun MoveSheetWindow(modifier: Modifier = Modifier) {
    val state = DinnerState
    Column(modifier = modifier.fillMaxSize().background(Palette.white).padding(24.dp).verticalScroll(rememberScrollState())) {
        Text("Move Sheet", style = PicoTheme.typography.titleLarge)
        Body("Seat " + state.seatId + ", " + state.room.name.lowercase() + ".")
        Spacer(Modifier.height(12.dp))

        val result = state.result
        if (result == null) {
            Text("Working out the plan for seat " + state.seatId + "...", style = PicoTheme.typography.titleMedium)
        } else {
            PlanDetails(result)
        }

        Spacer(Modifier.height(20.dp))
        GuestSizeEditor()
    }
}

/** True when every open moment of [plan] has turning space at the door and at the seat, and room beside the seat. */
private fun turnsAndSeatFit(plan: dev.johnk.makeroom.core.Plan): Boolean =
    plan.checks.all { it.toSeat.turnAtDoorFits && it.toSeat.turnAtSeatFits && it.backToDoor.turnAtDoorFits && it.backToDoor.turnAtSeatFits && it.seatSpaceFits }

@Composable
private fun RankedPlans(result: DinnerResult) {
    val best = result.best ?: return
    if (result.ranked.size > 1 || !turnsAndSeatFit(best)) {
        Spacer(Modifier.height(8.dp))
        Text("Plans by people asked", style = PicoTheme.typography.titleMedium)
        result.ranked.forEach { p ->
            val what = if (p.changes.isEmpty()) "no change" else p.changes.joinToString(", ") { MoveSheetText.line(it).replaceFirstChar { c -> c.lowercase() } }
            Body(p.peopleAsked.toString() + (if (p.peopleAsked == 1) " person: " else " people: ") + what + ". Route open" + (if (turnsAndSeatFit(p)) ", turning space fits." else ", turning tight."))
        }
    }
    if (!turnsAndSeatFit(best)) {
        val more = result.ranked.firstOrNull { it.peopleAsked > best.peopleAsked && turnsAndSeatFit(it) }
        Spacer(Modifier.height(6.dp))
        if (more != null) {
            Body("Asking " + more.peopleAsked + " people instead of " + best.peopleAsked + " gives room to turn and space beside the seat.")
        } else {
            Body("No plan within the limits gives full turning space at the door and the seat.")
        }
    }
}

@Composable
private fun PlanDetails(result: DinnerResult) {
    val state = DinnerState
    val best = result.best
    val before = MoveSheetText.blockedMoments(result.current)
    Body("Before: " + if (before.isEmpty()) "the route is open at all four moments." else "the route is blocked at " + before.joinToString(" and ") { it.label.lowercase() } + ".")
    Spacer(Modifier.height(8.dp))

    when {
        result.current.works -> {
            Body("Nothing needs to change. The guest can reach this seat, leave and come back at every moment.")
        }
        best == null -> {
            Body("No plan within the limits opens the route for this seat.")
        }
        else -> {
            Text("The plan", style = PicoTheme.typography.titleMedium)
            if (best.changes.isEmpty()) Body("No change needed.")
            best.changes.forEachIndexed { i, ch -> Body((i + 1).toString() + ". " + MoveSheetText.line(ch)) }
            Spacer(Modifier.height(8.dp))
            Body("People asked to keep a chair tucked in: " + best.peopleAsked + ". Nobody has to get up.")
            if (best.totalShiftCm > 0) Body("Total chair movement: " + cm(best.totalShiftCm) + " cm.")
            val after = MoveSheetText.blockedMoments(best)
            Body("After: " + if (after.isEmpty()) "the route is open at all four moments." else "still blocked at " + after.joinToString(" and ") { it.label.lowercase() } + ".")
            Body("Plans checked: " + result.plansTried + ".")
            RankedPlans(result)
            if (best.changes.any { it is ChairChange.KeepTucked }) {
                Body("Keeping a chair tucked in means that person does not pull it out during the meal.")
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    if (best != null && !result.current.works) {
        Text("Same table. Same seat. Nobody has to get up.", style = PicoTheme.typography.titleMedium)
    }
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PlanButton(if (state.showPlan) "Showing the plan" else "Show the plan in the room", state.showPlan) { state.setPlanShown(!state.showPlan) }
    }
}

@Composable
private fun GuestSizeEditor() {
    val state = DinnerState
    val g = state.guest
    Text("Guest space", style = PicoTheme.typography.titleMedium)
    Body("The guest is described only by the space they need. Change the width or the turning space and the plan is worked out again.")
    Spacer(Modifier.height(6.dp))
    SizeRow("Width", g.widthCm, Ada2010.NAME + " " + Ada2010.clearWidth.clause) { d -> state.setGuest(widthCm = g.widthCm + d) }
    SizeRow("Turning space", g.turningDiameterCm, Ada2010.NAME + " " + Ada2010.turningSpace.clause) { d -> state.setGuest(turningCm = g.turningDiameterCm + d) }
    Body("Length: " + cm1(g.lengthCm) + " cm, " + Ada2010.NAME + " " + Ada2010.clearFloorLength.clause + ". Shown for reference; the route check does not use it.")
    Spacer(Modifier.height(6.dp))
    ActionButton("Reset to the standard values") { state.resetGuest() }
    Spacer(Modifier.height(6.dp))
    Body("Defaults: clear width 36 inches (915 mm) from 403.5.1, clear floor space 48 inches (1220 mm) long from 305.3, and turning space 60 inches (1525 mm) across from 304.3.1.")
}

@Composable
private fun SizeRow(label: String, value: Double, note: String, onStep: (Double) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Body(label + ": " + cm1(value) + " cm", Modifier.width(230.dp))
        ActionButton("-5") { onStep(-5.0) }
        ActionButton("+5") { onStep(5.0) }
    }
    Body(note)
    Spacer(Modifier.height(6.dp))
}
