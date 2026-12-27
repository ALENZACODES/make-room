package dev.johnk.makeroom.ui
import androidx.compose.foundation.border

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import com.pico.spatial.ui.platform.resize.VolumeBasePanelType
import dev.johnk.makeroom.core.ModelHeights as H
import dev.johnk.makeroom.core.ChairHitZone
import dev.johnk.makeroom.core.chairHitZones
import dev.johnk.makeroom.core.resolveChairHit
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.ui.draw.clipToBounds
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
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import dev.johnk.makeroom.core.resolveChairDrag
import dev.johnk.makeroom.core.spatialDeltaToFloorCm
import com.pico.spatial.ui.platform.LengthUnit
import androidx.compose.foundation.clickable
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

private const val MODEL_SCALE = 0.1280
private const val METRES_PER_CM = MODEL_SCALE / 100.0

// Display scale of the whole model, and how far it is lifted in the view, in metres.
private const val MODEL_FIT = 1.85f
private const val MODEL_LIFT = 0.09f

// Pitch of the tabletop view, in degrees from flat.
private const val VIEW_PITCH = 42.0

// Life-size 1:1 floor projection: 1 cm in the room equals 1 cm (0.01 m) in physical space.
private const val FLOOR_FIT = (1.0 / MODEL_SCALE).toFloat()
private const val FLOOR_PITCH = 16.0
private const val FLOOR_DROP_M = -0.34f
private const val FLOOR_FORWARD_M = -0.95f

// Change this only if the device expects radians.
private const val USE_DEGREES = true

/** True while the volumetric model window is composed. */
private var modelWindowMounted by mutableStateOf(false)

internal fun SpatialAppScope.registerModelWindow() {
    WindowContainer(
        id = MODEL_WINDOW,
        form = Form.Volumetric,
        properties = {
            defaultSize = WindowContainerSize(
                2.26f,
                1.85f,
                1.85f,
                LengthUnit.Meters,
            )

            enableMaterialBackground = false

            defaultVolumeBasePanelType =
                VolumeBasePanelType.None

        },
    ) {
        ModelWindow()
    }
}


private val modelTaps = dev.johnk.makeroom.core.TapSequence()

@Composable
private fun ModelWindow() {
    val navigator = LocalSpatialNavigator.current
    val context = LocalContext.current

    val state = DinnerState
    val room = state.room
    val scene = state.scene()
    val guestWidthCm = state.guest.widthCm

    val toggle: (String) -> Unit = { id ->
        DinnerState.toggleTucked(id)
    }

    val close: () -> Unit = {
        android.util.Log.i("MakeRoomTap", "Volume close requested")
        // Bring the Room panel back before this window closes, so the app stays open.
        navigator.openWindowContainer("RoomWindow")
        navigator.closeWindowContainer()
    }

    DisposableEffect(Unit) {
        modelWindowMounted = true

        onDispose {
            modelWindowMounted = false
        }
    }

    key(room) {
        var canvas by remember {
            mutableStateOf(false)
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(bottom = 8.dp)) {
        // The model area takes only the space left above the panel, so the SpatialView never
        // reaches down over the panel and cannot catch the panel's taps.
        val lockedModelHeight = (maxHeight - 876.dp).coerceAtLeast(200.dp)
        Column(
            modifier = Modifier.fillMaxSize(),
        ) {
            if (state.floorMode) {
                val floorIssue = scene.blockedLeg()
                val floorDoorFree = minOf(scene.check.toSeat.doorTurnCm, scene.check.backToDoor.doorTurnCm)
                val floorTurnNeed = state.guest.turningDiameterCm
                val floorShort = floorDoorFree > 1.0 && floorDoorFree + 0.05 < floorTurnNeed
                val floorBest = state.result?.best
                val floorTucked = scene.chairs.filter { it.keptTucked }.map { it.chair.id }.toSet()
                val floorRemaining = state.recommendedTucks().filter { it !in floorTucked }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .background(Palette.white, RoundedCornerShape(12.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    BasicText(
                        text = "Make Room  ·  1:1 FLOOR ROUTE  ·  SEAT " + state.seatId,
                        style = TextStyle(color = Palette.navy, fontSize = 56.sp, fontWeight = FontWeight.Bold),
                    )
                    val floorHeadline = when {
                        !scene.check.ok -> "Route blocked · " + cm1(guestWidthCm - (floorIssue?.gapCm ?: 0.0)) + " cm short · 91.5 cm corridor shown 1:1 on floor"
                        floorShort -> "Path open · Door turn " + cm1(floorTurnNeed - floorDoorFree) + " cm short · 152.5 cm circle shown 1:1"
                        else -> "Path open · Door turn fits (" + cm1(floorDoorFree - floorTurnNeed) + " cm spare) · 1:1 floor scale"
                    }
                    BasicText(
                        text = floorHeadline,
                        style = TextStyle(
                            color = if (!scene.check.ok || floorShort) Palette.red else Palette.navy,
                            fontSize = 48.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicText(
                            text = "Tabletop",
                            modifier = Modifier.background(Palette.navy, RoundedCornerShape(50.dp)).clickable {
                                state.chooseFloorMode(false)
                            }.padding(horizontal = 16.dp, vertical = 6.dp),
                            style = TextStyle(color = Palette.white, fontSize = 48.sp, fontWeight = FontWeight.Bold),
                        )
                        if (floorRemaining.isNotEmpty() && floorBest != null) {
                            BasicText(
                                text = "Apply all " + floorBest.peopleAsked,
                                modifier = Modifier.border(2.dp, Palette.navy, RoundedCornerShape(50.dp)).background(Palette.white, RoundedCornerShape(50.dp)).clickable {
                                    state.applyRecommended()
                                }.padding(horizontal = 16.dp, vertical = 6.dp),
                                style = TextStyle(color = Palette.navy, fontSize = 48.sp, fontWeight = FontWeight.Bold),
                            )
                        }
                        if (floorRemaining.isEmpty() && (floorShort || state.a3SlideCm != 0.0)) {
                            BasicText(
                                text = if (state.a3SlideCm != 0.0) "Slide A3 back" else "Slide A3 20 cm",
                                modifier = Modifier.border(2.dp, Palette.navy, RoundedCornerShape(50.dp)).background(Palette.white, RoundedCornerShape(50.dp)).clickable {
                                    state.toggleA3Slide()
                                }.padding(horizontal = 16.dp, vertical = 6.dp),
                                style = TextStyle(color = Palette.navy, fontSize = 48.sp, fontWeight = FontWeight.Bold),
                            )
                        }
                        BasicText(
                            text = "Back to Room",
                            modifier = Modifier.border(2.dp, Palette.navy, RoundedCornerShape(50.dp)).background(Palette.white, RoundedCornerShape(50.dp)).clickable { close() }.padding(horizontal = 16.dp, vertical = 6.dp),
                            style = TextStyle(color = Palette.navy, fontSize = 48.sp, fontWeight = FontWeight.Bold),
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds(),
            ) {
                if (canvas) {
                    BoxModelView(
                        room = room,
                        scene = scene,
                        guestWidthCm = guestWidthCm,
                        onBoxTap = toggle,
                        modifier = Modifier.fillMaxSize(),
                        mode = RoomViewMode.MAP,
                        yawDeg = 35.0,
                        pitchDeg = 35.0,
                        doorWidthCm = 90.0,
                        showControls = false,
                    )
                } else {
                    val model = remember {
                        Tabletop(room)
                    }

                    DisposableEffect(model) {
                        onDispose {
                            model.clear()
                        }
                    }

                    var modelRetried = false
                    fun drawModel(
                        content: SpatialViewContent,
                    ) {
                        try {
                            val planned = state.result?.best?.changes ?: emptyList()
                            val plannedScene = dev.johnk.makeroom.core.DinnerScene(room, state.guest)
                                .snapshot(state.moment, state.seatId, planned, true)
                            val centres = plannedScene.chairs
                                .filter { it.keptTucked }
                                .associate { it.chair.id to it.centre }
                            model.show(
                                content,
                                scene,
                                guestWidthCm,
                                preview = state.previewPlan,
                                previewCentres = centres,
                                doorTurnCm = minOf(scene.check.toSeat.doorTurnCm, scene.check.backToDoor.doorTurnCm),
                                turnNeedCm = state.guest.turningDiameterCm,
                                door = room.entrance,
                                slideHint = state.previewPlan && state.a3SlideCm == 0.0 &&
                                    state.recommendedTucks().isNotEmpty() &&
                                    state.recommendedTucks().all { id -> scene.chairs.any { it.chair.id == id && it.keptTucked } },
                                whyOpen = state.whyOpen,
                                floorMode = state.floorMode,
                                grabbedChairId = state.grabbedChairId,
                            )
                        } catch (e: Exception) {
                            android.util.Log.i(
                                "MakeRoomTap",
                                "Spatial model failed: $e",
                            )
                            // Rebuild once from a clean tabletop. A second failure falls back to the flat view.
                            if (!modelRetried) {
                                modelRetried = true
                                model.clear()
                                drawModel(content)
                            } else {
                                canvas = true
                            }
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
                                    val hit = tap.targetEntity
                                    android.util.Log.i(
                                        "MakeRoomTap",
                                        "Spatial tap position=" + tap.position,
                                    )

                                    android.util.Log.i(
                                        "MakeRoomTap",
                                        "Spatial tap hit=" + hit?.getName() +
                                            " closePad=" + model.isClosePad(hit),
                                    )
                                    val pose = hit?.components?.get(TransformComponent::class.java)
                                    android.util.Log.i(
                                        "MakeRoomTap",
                                        "Spatial hit pose=" + pose?.position + " parent=" + hit?.getParent()?.getName(),
                                    )

                                    val stamp = tap.position.toString() + "@" + (android.os.SystemClock.uptimeMillis() / 400)
                                    if (!modelTaps.accept(stamp)) {
                                        android.util.Log.i("MakeRoomTap", "Repeated spatial tap ignored")
                                    } else if (model.isClosePad(hit)) {
                                        close()
                                    } else {
                                        val id =
                                            model.chairFor(hit)

                                        android.util.Log.i(
                                            "MakeRoomTap",
                                            "Spatial hit=" +
                                                hit?.getName() +
                                                " chair=" + id,
                                        )

                                        id?.let(toggle)
                                    }
                                }
                            }
                            .pointerInput(model, context) {
                                var dragId: String? = null
                                var startTucked = false
                                var startShift = 0.0
                                var accX = 0.0
                                var accY = 0.0
                                var accZ = 0.0
                                detectSpatialDragGesture(
                                    context = context,
                                    targetedToEntity = TargetEntity.any(),
                                    onDragStart = { _, value ->
                                        val id = model.chairFor(value.targetEntity)
                                        if (id != null && DinnerState.startChairGrab(id)) {
                                            val snap = DinnerState.scene()
                                            val placement = snap.chairs.firstOrNull { it.chair.id == id }
                                            dragId = id
                                            startTucked = placement?.keptTucked == true
                                            startShift = placement?.shiftCm ?: 0.0
                                            accX = 0.0
                                            accY = 0.0
                                            accZ = 0.0
                                            android.util.Log.i("MakeRoomTap", "Spatial grab start chair=" + id)
                                        } else {
                                            dragId = null
                                        }
                                    },
                                    onDrag = { value ->
                                        val id = dragId ?: return@detectSpatialDragGesture
                                        val chair = DinnerState.room.chairs.firstOrNull { it.id == id }
                                            ?: return@detectSpatialDragGesture
                                        accX += value.dragAmount.x.toDouble()
                                        accY += value.dragAmount.y.toDouble()
                                        accZ += value.dragAmount.z.toDouble()
                                        val metersPerCm = if (DinnerState.floorMode) 0.01 else METRES_PER_CM * MODEL_FIT
                                        val pitch = if (DinnerState.floorMode) FLOOR_PITCH else VIEW_PITCH
                                        val floorDelta = spatialDeltaToFloorCm(accX, accY, accZ, metersPerCm, pitch)
                                        val res = resolveChairDrag(
                                            chair = chair,
                                            currentlyTucked = startTucked,
                                            currentShiftCm = startShift,
                                            dragFloorDxCm = floorDelta.x,
                                            dragFloorDyCm = floorDelta.y,
                                        )
                                        DinnerState.applyChairDrag(id, res.tucked, res.shiftCm)
                                    },
                                    onDragEnd = {
                                        if (dragId != null) {
                                            android.util.Log.i("MakeRoomTap", "Spatial grab end chair=" + dragId)
                                            DinnerState.endChairGrab()
                                            dragId = null
                                        }
                                    },
                                    onDragCancel = {
                                        if (dragId != null) {
                                            DinnerState.endChairGrab()
                                            dragId = null
                                        }
                                    },
                                )
                            },
                        initial = { content, _ ->
                            drawModel(content)
                        },
                        update = { content, _ ->
                            drawModel(content)
                        },
                    )
                }
            }

            if (!state.floorMode) {
            Spacer(modifier = Modifier.height(if (state.whyOpen) 4.dp else 16.dp))
            val issue = scene.blockedLeg()
            val best = state.result?.best
            val moves = best?.peopleAsked ?: 0
            val allOpen = dev.johnk.makeroom.core.Moment.entries.all { state.sceneFor(it).check.ok }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(860.dp)
                    .padding(horizontal = 10.dp, vertical = 2.dp)
                    .background(Palette.white, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 4.dp),
            ) {
                BasicText(
                    text = if (state.floorMode) {
                        "Make Room  ·  1:1 FLOOR  ·  SEAT " + state.seatId
                    } else {
                        "Make Room  ·  " + state.moment.label.uppercase() + "  ·  SEAT " + state.seatId
                    },
                    style = TextStyle(color = Palette.navy, fontSize = 61.sp, fontWeight = FontWeight.Bold),
                )
                state.grabbedChairId?.let { gid ->
                    val gPlacement = scene.chairs.firstOrNull { it.chair.id == gid }
                    val gShift = gPlacement?.shiftCm ?: 0.0
                    val gDesc = buildString {
                        append("Grabbed ").append(gid)
                        if (gPlacement?.keptTucked == true) append(" · tucked") else append(" · pulled out")
                        if (kotlin.math.abs(gShift) >= 0.5) append(" · slid ").append(cm(kotlin.math.abs(gShift))).append(" cm")
                        append(" · route live")
                    }
                    BasicText(
                        text = gDesc,
                        style = TextStyle(color = Palette.navy, fontSize = 48.sp, fontWeight = FontWeight.Bold),
                    )
                }
                val widthShort = issue?.pinch != null && issue.blockedByTurn.not() && issue.gapCm + 0.05 < guestWidthCm
                val doorFree = minOf(scene.check.toSeat.doorTurnCm, scene.check.backToDoor.doorTurnCm)
                val turnNeed = state.guest.turningDiameterCm
                val openMoments = dev.johnk.makeroom.core.Moment.entries.count { state.sceneFor(it).check.ok }
                val tuckedIdsEarly = scene.chairs.filter { it.keptTucked }.map { it.chair.id }.toSet()
                val remainingEarly = state.recommendedTucks().filter { it !in tuckedIdsEarly }
                val verdict = dev.johnk.makeroom.core.accessVerdict(
                    routeOpenMoments = openMoments,
                    momentCount = dev.johnk.makeroom.core.Moment.entries.size,
                    currentRouteOpen = scene.check.ok,
                    doorFreeCm = doorFree,
                    turnNeedCm = turnNeed,
                    movesApplied = (moves - remainingEarly.size).coerceAtLeast(0),
                    movesTotal = moves,
                    routeShortCm = if (widthShort) guestWidthCm - issue!!.gapCm else null,
                    blockedByTurn = issue?.blockedByTurn == true,
                )
                val tuckedNow = scene.chairs.filter { it.keptTucked }.map { it.chair.id }.toSet()
                val tucksDone = state.recommendedTucks().isNotEmpty() && state.recommendedTucks().all { it in tuckedNow }
                BasicText(
                    text = if (tucksDone && verdict.turningShort) "Path open · Door turn short" else if (tucksDone) "Path open · Door turn fits" else if (issue?.blockedByTurn == true) "Route blocked at B3" else verdict.overall,
                    style = TextStyle(
                        color = if (!scene.check.ok || verdict.turningShort) Palette.red else Palette.navy,
                        fontSize = 62.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
                val routeLine = if (tucksDone) "Route open across all 4 moments" else if (issue?.blockedByTurn == true) "" else verdict.route
                if (routeLine.isNotEmpty() && !state.whyOpen) BasicText(
                    text = routeLine,
                    style = TextStyle(
                        color = if (scene.check.ok) Palette.navy else Palette.red,
                        fontSize = 55.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
                if (!state.whyOpen) BasicText(
                    text = dev.johnk.makeroom.core.Moment.entries.joinToString("   ") { m ->
                        m.label + if (state.sceneFor(m).check.ok) " ✓" else " ✗"
                    },
                    style = TextStyle(color = Palette.navy, fontSize = 46.sp, fontWeight = FontWeight.Bold),
                )
                if (widthShort && !scene.check.ok) {
                    BasicText(
                        text = cm1(issue.gapCm) + " cm available · " + cm1(guestWidthCm) + " cm required",
                        style = TextStyle(color = Palette.red, fontSize = 55.sp, fontWeight = FontWeight.Bold),
                    )
                }
                val tuckedIds = scene.chairs.filter { it.keptTucked }.map { it.chair.id }.toSet()
                val remaining = state.recommendedTucks().filter { it !in tuckedIds }
                val doneCount = moves - remaining.size
                val partial = !state.solving && best != null && doneCount > 0 && remaining.isNotEmpty()
                val statusLine = if (partial) {
                            "Done: " + state.recommendedTucks().filter { it in tuckedIds }.joinToString(", ") +
                                " tucked · " + doneCount + " of " + moves +
                                if (remaining.size == 1) {
                                    " · Next move · Tuck " + remaining[0]
                                } else if (remaining.isNotEmpty()) {
                                    " · " + remaining.mapIndexed { i, id -> (i + 1).toString() + " Tuck " + id }.joinToString(", ")
                                } else ""
                        } else if (moves > 0 && remaining.isEmpty() && state.a3SlideCm != 0.0) {
                            moves.toString() + " tucks + 1 slide"
                        } else if (moves > 0 && remaining.isEmpty()) {
                            ""
                        } else if (state.showPlan && allOpen) {
                            moves.toString() + " chairs moved · Minimum solution"
                        } else {
                            moves.toString() + " tucks open the route across all 4 moments. No pair works."
                        }
                if (!state.solving && best != null && statusLine.isNotEmpty() && !state.whyOpen) {
                    BasicText(
                        text = statusLine,
                        style = TextStyle(color = Palette.navy, fontSize = 61.sp, fontWeight = FontWeight.Bold),
                    )
                }
                if (doorFree > 1.0) BasicText(
                    text = if (tucksDone && verdict.turningShort) "Door turn · " + cm1(doorFree) + " / " + cm1(turnNeed) + " cm" else if (tucksDone) "Door turn · " + cm1(doorFree) + " / " + cm1(turnNeed) + " cm · " + cm1(doorFree - turnNeed) + " cm spare" else if (verdict.turningShort) "Door turn · " + cm1(turnNeed - doorFree) + " cm short" else if (doorFree > 1.0) "Door turn · " + cm1(doorFree - turnNeed) + " cm spare" else verdict.turning,
                    style = TextStyle(
                        color = if (verdict.turningShort) Palette.red else Palette.navy,
                        fontSize = 52.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
                if (verdict.turningShort && !state.whyOpen && verdict.moves != null) {
                    BasicText(
                        text = "Slide A3 left 20 cm to clear the turn.",
                        style = TextStyle(color = Palette.navy, fontSize = 77.sp, fontWeight = FontWeight.Bold),
                    )
                }
                if (state.previewPlan && best != null && !partial) {
                    val steps = remaining.map { dev.johnk.makeroom.core.ChairChange.KeepTucked(it) }
                    if (steps.isNotEmpty()) {
                        BasicText(
                            text = steps.mapIndexed { i, change -> (i + 1).toString() + " Tuck " + change.chairId }.joinToString("   "),
                            style = TextStyle(color = Palette.navy, fontSize = 57.sp, fontWeight = FontWeight.Bold),
                        )
                    }
                }
                val rows = listOf(
                    scene.chairs.filter { it.chair.id.startsWith("B") },
                    scene.chairs.filter { it.chair.id.startsWith("A") },
                )
                if (!state.floorMode) for (rowChairs in rows) {
                    // Own row, separated from Back to Room so a selector tap cannot close the window.
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = if (state.whyOpen) 4.dp else 14.dp, bottom = if (state.whyOpen) 2.dp else 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (placement in rowChairs) {
                            val id = placement.chair.id
                            val active = id in state.handTucked || placement.keptTucked
                            BasicText(
                                text = if (active && id == "A3" && placement.shiftCm != 0.0) "A3 IN ←20" else if (active) id + " IN" else id,
                                modifier = Modifier
                                    .weight(1f)
                                    .border(2.dp, Palette.navy, RoundedCornerShape(50.dp))
                                    .background(if (active) Palette.navy else Palette.white, RoundedCornerShape(50.dp))
                                    .clickable { toggle(id) }
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                                style = TextStyle(
                                    color = if (active) Palette.white else Palette.navy,
                                    fontSize = 42.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                ),
                            )
                        }
                    }
                }
                val applied = allOpen && (state.showPlan || state.handTucked.isNotEmpty())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val planReady = !state.solving && best != null
                    if (!applied && planReady) BasicText(
                        text = if (state.previewPlan) "Hide preview" else "Preview moves",
                        modifier = Modifier.border(2.dp, Palette.navy, RoundedCornerShape(50.dp)).background(Palette.white, RoundedCornerShape(50.dp)).clickable {
                            state.setPreview(!state.previewPlan)
                        }.padding(horizontal = 14.dp, vertical = if (state.whyOpen) 1.dp else 6.dp),
                        style = TextStyle(color = Palette.navy, fontSize = 57.sp, fontWeight = FontWeight.Bold),
                    )
                    if (!applied && planReady) BasicText(
                        text = if (remaining.size == 1) "Tuck " + remaining[0] else if (remaining.size == moves) "Apply all " + moves else "Apply remaining " + remaining.size,
                        modifier = Modifier.background(Palette.navy, RoundedCornerShape(50.dp)).clickable {
                            state.applyRecommended()
                        }.padding(horizontal = 14.dp, vertical = if (state.whyOpen) 1.dp else 6.dp),
                        style = TextStyle(color = Palette.white, fontSize = 57.sp, fontWeight = FontWeight.Bold),
                    )
                    if (applied) {
                        BasicText(
                            text = if (state.previewPlan) "Hide moves" else if (state.a3SlideCm != 0.0) "Review solution" else "Review moves",
                            modifier = (if (state.a3SlideCm != 0.0 && !state.previewPlan) Modifier.background(Palette.navy, RoundedCornerShape(50.dp)) else Modifier.border(2.dp, Palette.navy, RoundedCornerShape(50.dp)).background(Palette.white, RoundedCornerShape(50.dp))).clickable {
                                state.setPreview(!state.previewPlan)
                            }.padding(horizontal = 14.dp, vertical = if (state.whyOpen) 1.dp else 6.dp),
                            style = TextStyle(color = if (state.a3SlideCm != 0.0 && !state.previewPlan) Palette.white else Palette.navy, fontSize = 57.sp, fontWeight = FontWeight.Bold),
                        )
                    }
                    if (applied && remaining.isEmpty() && (verdict.turningShort || state.a3SlideCm != 0.0)) {
                        BasicText(
                            text = if (state.a3SlideCm != 0.0) "Slide A3 back" else "Slide A3 20 cm",
                            modifier = (if (state.a3SlideCm != 0.0) Modifier.border(2.dp, Palette.navy, RoundedCornerShape(50.dp)).background(Palette.white, RoundedCornerShape(50.dp)) else Modifier.background(Palette.navy, RoundedCornerShape(50.dp))).clickable {
                                state.toggleA3Slide()
                            }.padding(horizontal = 14.dp, vertical = if (state.whyOpen) 1.dp else 6.dp),
                            style = TextStyle(color = if (state.a3SlideCm != 0.0) Palette.navy else Palette.white, fontSize = 57.sp, fontWeight = FontWeight.Bold),
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (state.canUndo) {
                    BasicText(
                        text = "Undo",
                        modifier = Modifier.border(2.dp, Palette.navy, RoundedCornerShape(50.dp)).background(Palette.white, RoundedCornerShape(50.dp)).clickable {
                            state.undoTuck()
                        }.padding(horizontal = 18.dp, vertical = if (state.whyOpen) 1.dp else 6.dp),
                        style = TextStyle(color = Palette.navy, fontSize = 57.sp, fontWeight = FontWeight.Bold),
                    )
                }
                BasicText(
                    text = if (state.floorMode) "Tabletop" else "Floor 1:1",
                    modifier = (if (state.floorMode) Modifier.background(Palette.navy, RoundedCornerShape(50.dp)) else Modifier.border(2.dp, Palette.navy, RoundedCornerShape(50.dp)).background(Palette.white, RoundedCornerShape(50.dp))).clickable {
                        state.chooseFloorMode(!state.floorMode)
                    }.padding(horizontal = 14.dp, vertical = if (state.whyOpen) 1.dp else 6.dp),
                    style = TextStyle(color = if (state.floorMode) Palette.white else Palette.navy, fontSize = 57.sp, fontWeight = FontWeight.Bold),
                )
                BasicText(
                    text = if (state.whyOpen) "Hide why" else "Why three chairs?",
                    modifier = Modifier.border(2.dp, Palette.navy, RoundedCornerShape(50.dp)).background(Palette.white, RoundedCornerShape(50.dp)).clickable { state.showWhy(!state.whyOpen) }.padding(horizontal = 14.dp, vertical = if (state.whyOpen) 1.dp else 6.dp),
                    style = TextStyle(color = Palette.navy, fontSize = 57.sp, fontWeight = FontWeight.Bold),
                )
                BasicText(
                    text = "Back to Room",
                    modifier = Modifier.border(2.dp, Palette.navy, RoundedCornerShape(50.dp)).background(Palette.white, RoundedCornerShape(50.dp)).clickable { close() }.padding(horizontal = 14.dp, vertical = if (state.whyOpen) 1.dp else 6.dp),
                    style = TextStyle(color = Palette.navy, fontSize = 57.sp, fontWeight = FontWeight.Bold),
                )
                }
                if (state.whyOpen) {
                    // One short line, so the panel stays low enough that the back chair labels stay in view.
                    val names = state.recommendedTucks().joinToString(", ")
                    val why = if (state.a3SlideCm != 0.0) "No pair opens all 4 moments. With A2 and A3 tucked, B3 still blocks the bend. A3 moved 20 cm left · 11 cm spare." else "No pair opens all 4 moments. All 3 chairs are tucked. Slide A3 left 20 cm to clear the door turn."
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp)
                            .border(2.dp, Palette.navy, RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 2.dp)
                            .padding(bottom = 16.dp),
                    ) {
                        BasicText(text = "Why three chairs?", style = TextStyle(color = Palette.navy, fontSize = 40.sp, fontWeight = FontWeight.Bold, lineHeight = 44.sp))
                        BasicText(text = why, style = TextStyle(color = Palette.navy, fontSize = 40.sp, fontWeight = FontWeight.Bold, lineHeight = 44.sp))
                    }
                }
            }
            }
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

private class ChairNode(
    val parent: Entity,
    val finish: UnlitMaterial,
) {
    var centre: Pt? = null
    var tint: String? = null

    var hitZone: ChairHitZone? = null
    var hitEntity: Entity? = null
    var label: Entity? = null
    var labelText: String = ""
    val legs = mutableListOf<Entity>()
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

/**
 * Dedicated collision meshes, cached by physical radius.
 *
 * Mesh dimensions are authored at their final size so
 * collision generation does not depend on scaling a
 * one-metre unit cube.
 */
private val hitMeshes =
    mutableMapOf<Double, MeshResource>()

private fun hitMaterial(): UnlitMaterial =
    UnlitMaterial.create(
        BlendingMode.TRANSPARENT,
    ).apply {
        setBaseColor(
            Color4.fromSRGBHex("#011F5B"),
        )

        setOpacity(0.01f)
    }

private fun hitMesh(
    radiusCm: Double,
): MeshResource {
    return hitMeshes.getOrPut(radiusCm) {
        val side =
            radiusCm * 2.0 * METRES_PER_CM

        val height =
            H.BACK_TOP_CM * METRES_PER_CM

        MeshResource.createBox(
            modelVector(
                side,
                height,
                side,
            ),
            0f,
        )
    }
}

    private var owner: SpatialViewContent? = null
    private var root: Entity? = null
    private var marks: Entity? = null
    private var closePad: Entity? = null

fun isClosePad(hit: Entity?): Boolean {
    val pad = closePad ?: return false

    var current = hit

    while (current != null) {
        if (
            current === pad ||
            current.getName() == "make-room-close" ||
            current.getName() == "make-room-close-stroke"
        ) {
            return true
        }

        current = current.getParent()
    }

    return false
}




private fun widePlate(parent: Entity, head: String, text: String, short: Boolean, markX: Boolean = false): Entity {
    val bmp = android.graphics.Bitmap.createBitmap(768, 150, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    canvas.drawColor(android.graphics.Color.WHITE)
    val ink = if (short) android.graphics.Color.rgb(110, 0, 0) else android.graphics.Color.rgb(1, 31, 91)
    val border = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    border.color = ink
    border.style = android.graphics.Paint.Style.STROKE
    border.strokeWidth = 8f
    canvas.drawRect(4f, 4f, 764f, 146f, border)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    paint.color = ink
    paint.textSize = 54f
    paint.typeface = android.graphics.Typeface.DEFAULT_BOLD
    paint.isFakeBoldText = true
    paint.style = android.graphics.Paint.Style.FILL_AND_STROKE
    paint.strokeWidth = 2.5f
    paint.textAlign = android.graphics.Paint.Align.CENTER
    // The bend label carries its own red X at the left end, because a separate disc did not show.
    val textX = if (markX) 430f else 384f
    canvas.drawText(head, textX, if (text.isEmpty()) 92f else 64f, paint)
    paint.textSize = 46f
    paint.strokeWidth = 1.6f
    canvas.drawText(text, textX, 124f, paint)
    if (markX) {
        val red = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        red.color = android.graphics.Color.rgb(153, 0, 0)
        red.style = android.graphics.Paint.Style.STROKE
        red.strokeWidth = 8f
        canvas.drawCircle(78f, 75f, 52f, red)
        red.strokeWidth = 12f
        canvas.drawLine(48f, 45f, 108f, 105f, red)
        canvas.drawLine(108f, 45f, 48f, 105f, red)
    }
    val mat = UnlitMaterial.create(BlendingMode.OPAQUE)
    mat.setBaseColor(Color4.fromSRGBHex("#FFFFFF"))
    mat.setBaseColorTexture(TextureResource.create(bmp))
    val plate = ModelEntity(MeshResource.createPlane(0.34f, 0.066f, 0.004f), mat)
    plate.setName("make-room-turn-label")
    check(parent.addChild(plate))
    return plate
}

private fun footprintPlate(parent: Entity, widthM: Float, depthM: Float): Entity {
    val bmp = android.graphics.Bitmap.createBitmap(256, 220, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    canvas.drawColor(android.graphics.Color.rgb(214, 222, 236))
    val border = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    border.color = android.graphics.Color.rgb(1, 31, 91)
    border.style = android.graphics.Paint.Style.STROKE
    border.strokeWidth = 18f
    border.pathEffect = android.graphics.DashPathEffect(floatArrayOf(22f, 14f), 0f)
    canvas.drawRect(8f, 8f, 248f, 212f, border)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    paint.color = android.graphics.Color.rgb(1, 31, 91)
    paint.textSize = 62f
    paint.typeface = android.graphics.Typeface.DEFAULT_BOLD
    paint.textAlign = android.graphics.Paint.Align.CENTER
    // The words are a separate label beside the footprint, so the floor mark stays a plain outline.
    val mat = UnlitMaterial.create(BlendingMode.OPAQUE)
    mat.setBaseColor(Color4.fromSRGBHex("#FFFFFF"))
    mat.setBaseColorTexture(TextureResource.create(bmp))
    val w = (if (widthM > 0.01f) widthM else 0.046f) * 1.35f
    val d = (if (depthM > 0.01f) depthM else 0.044f) * 1.35f
    val plate = ModelEntity(MeshResource.createPlane(w, d, 0.002f), mat)
    plate.setName("make-room-label")
    check(parent.addChild(plate))
    return plate
}



private fun pinchPlate(parent: Entity): Entity {
    // White disc with a red X, so the pinch reads on top of the red route and the chair labels.
    val bmp = android.graphics.Bitmap.createBitmap(256, 256, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    canvas.drawColor(android.graphics.Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
    val disc = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    disc.color = android.graphics.Color.WHITE
    disc.style = android.graphics.Paint.Style.FILL
    canvas.drawCircle(128f, 128f, 120f, disc)
    val red = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    red.color = android.graphics.Color.rgb(153, 0, 0)
    red.style = android.graphics.Paint.Style.STROKE
    red.strokeWidth = 16f
    canvas.drawCircle(128f, 128f, 108f, red)
    red.strokeWidth = 34f
    canvas.drawLine(62f, 62f, 194f, 194f, red)
    canvas.drawLine(194f, 62f, 62f, 194f, red)
    val mat = UnlitMaterial.create(BlendingMode.TRANSPARENT)
    mat.setBaseColor(Color4.fromSRGBHex("#FFFFFF"))
    mat.setBaseColorTexture(TextureResource.create(bmp))
    val plate = ModelEntity(MeshResource.createPlane(0.055f, 0.055f, 0.002f), mat)
    plate.setName("make-room-turn-label")
    check(parent.addChild(plate))
    return plate
}

private fun destinationPlate(parent: Entity): Entity {
    // Chair-shaped landing mark: pale navy seat with a backrest bar, thick navy border, and a navy arrow
    // from the current A3 spot on the right toward the chair on the left.
    val bmp = android.graphics.Bitmap.createBitmap(900, 560, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    canvas.drawColor(android.graphics.Color.WHITE)
    val navy = android.graphics.Color.rgb(1, 31, 91)
    val fill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    fill.color = android.graphics.Color.rgb(176, 192, 222)
    fill.style = android.graphics.Paint.Style.FILL
    val border = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    border.color = navy
    border.style = android.graphics.Paint.Style.STROKE
    border.strokeWidth = 30f
    // Chair only, filling the plate: backrest bar on top, seat below.
    canvas.drawRoundRect(150f, 24f, 750f, 150f, 28f, 28f, fill)
    canvas.drawRoundRect(150f, 24f, 750f, 150f, 28f, 28f, border)
    canvas.drawRoundRect(110f, 180f, 790f, 536f, 36f, 36f, fill)
    canvas.drawRoundRect(110f, 180f, 790f, 536f, 36f, 36f, border)
    val mat = UnlitMaterial.create(BlendingMode.OPAQUE)
    mat.setBaseColor(Color4.fromSRGBHex("#FFFFFF"))
    mat.setBaseColorTexture(TextureResource.create(bmp))
    val plate = ModelEntity(MeshResource.createPlane(0.11f, 0.075f, 0.002f), mat)
    plate.setName("make-room-label")
    check(parent.addChild(plate))
    return plate
}

private fun slideCallout(parent: Entity): Entity {
    val bmp = android.graphics.Bitmap.createBitmap(640, 220, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    canvas.drawColor(android.graphics.Color.WHITE)
    val navy = android.graphics.Color.rgb(1, 31, 91)
    val border = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    border.color = navy
    border.style = android.graphics.Paint.Style.STROKE
    border.strokeWidth = 10f
    canvas.drawRect(5f, 5f, 635f, 215f, border)
    val text = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    text.color = navy
    text.typeface = android.graphics.Typeface.DEFAULT_BOLD
    text.isFakeBoldText = true
    text.textAlign = android.graphics.Paint.Align.CENTER
    text.textSize = 78f
    canvas.drawText("A3 here", 320f, 92f, text)
    text.textSize = 70f
    canvas.drawText("\u2190 20 cm left", 320f, 180f, text)
    val mat = UnlitMaterial.create(BlendingMode.OPAQUE)
    mat.setBaseColor(Color4.fromSRGBHex("#FFFFFF"))
    mat.setBaseColorTexture(TextureResource.create(bmp))
    val plate = ModelEntity(MeshResource.createPlane(0.20f, 0.069f, 0.004f), mat)
    plate.setName("make-room-label")
    check(parent.addChild(plate))
    return plate
}



private fun cmPlate(parent: Entity): Entity {
    val bmp = android.graphics.Bitmap.createBitmap(640, 140, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    canvas.drawColor(android.graphics.Color.WHITE)
    val ink = android.graphics.Color.rgb(153, 0, 0)
    val border = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    border.color = ink
    border.style = android.graphics.Paint.Style.STROKE
    border.strokeWidth = 10f
    canvas.drawRect(5f, 5f, 635f, 135f, border)
    val text = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    text.color = ink
    text.typeface = android.graphics.Typeface.DEFAULT_BOLD
    text.isFakeBoldText = true
    text.textAlign = android.graphics.Paint.Align.CENTER
    text.textSize = 84f
    text.textSize = 78f
    canvas.drawText("◀── 20 cm", 320f, 96f, text)
    val mat = UnlitMaterial.create(BlendingMode.OPAQUE)
    mat.setBaseColor(Color4.fromSRGBHex("#FFFFFF"))
    mat.setBaseColorTexture(TextureResource.create(bmp))
    val plate = ModelEntity(MeshResource.createPlane(0.35f, 0.062f, 0.004f), mat)
    plate.setName("make-room-slide-arrow")
    check(parent.addChild(plate))
    return plate
}

private fun slideArrowPlate(parent: Entity): Entity {
    // White plate: navy arrow pointing left, with "20 cm left" above the shaft.
    val bmp = android.graphics.Bitmap.createBitmap(1024, 420, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    canvas.drawColor(android.graphics.Color.WHITE)
    val navy = android.graphics.Color.rgb(1, 31, 91)
    val border = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    border.color = navy
    border.style = android.graphics.Paint.Style.STROKE
    border.strokeWidth = 10f
    canvas.drawRect(5f, 5f, 1019f, 415f, border)
    val ink = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    ink.color = navy
    ink.style = android.graphics.Paint.Style.FILL
    canvas.drawRect(300f, 262f, 900f, 322f, ink)
    val head = android.graphics.Path()
    head.moveTo(330f, 200f)
    head.lineTo(150f, 292f)
    head.lineTo(330f, 384f)
    head.close()
    canvas.drawPath(head, ink)
    val text = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    text.color = navy
    text.typeface = android.graphics.Typeface.DEFAULT_BOLD
    text.isFakeBoldText = true
    text.textAlign = android.graphics.Paint.Align.CENTER
    text.textSize = 120f
    canvas.drawText("20 cm left", 560f, 150f, text)
    val mat = UnlitMaterial.create(BlendingMode.OPAQUE)
    mat.setBaseColor(Color4.fromSRGBHex("#FFFFFF"))
    mat.setBaseColorTexture(TextureResource.create(bmp))
    val plate = ModelEntity(MeshResource.createPlane(0.20f, 0.082f, 0.004f), mat)
    plate.setName("make-room-slide-arrow")
    check(parent.addChild(plate))
    return plate
}

private fun connectorPlate(parent: Entity): Entity {
    val bmp = android.graphics.Bitmap.createBitmap(220, 120, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    canvas.drawColor(android.graphics.Color.WHITE)
    val navy = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    navy.color = android.graphics.Color.rgb(1, 31, 91)
    navy.style = android.graphics.Paint.Style.FILL
    canvas.drawRect(8f, 46f, 140f, 74f, navy)
    val head = android.graphics.Path()
    head.moveTo(128f, 14f)
    head.lineTo(212f, 60f)
    head.lineTo(128f, 106f)
    head.close()
    canvas.drawPath(head, navy)
    val mat = UnlitMaterial.create(BlendingMode.OPAQUE)
    mat.setBaseColor(Color4.fromSRGBHex("#FFFFFF"))
    mat.setBaseColorTexture(TextureResource.create(bmp))
    val plate = ModelEntity(MeshResource.createPlane(0.07f, 0.038f, 0.004f), mat)
    plate.setName("make-room-turn-label")
    check(parent.addChild(plate))
    return plate
}

private fun arrowLabel(parent: Entity, text: String): Entity {
    val bmp = android.graphics.Bitmap.createBitmap(420, 80, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    canvas.drawColor(android.graphics.Color.WHITE)
    val border = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    border.color = android.graphics.Color.rgb(1, 31, 91)
    border.style = android.graphics.Paint.Style.STROKE
    border.strokeWidth = 6f
    canvas.drawRect(3f, 3f, 417f, 77f, border)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    paint.color = android.graphics.Color.rgb(1, 31, 91)
    paint.textSize = 52f
    paint.typeface = android.graphics.Typeface.DEFAULT_BOLD
    paint.textAlign = android.graphics.Paint.Align.CENTER
    canvas.drawText(text, 210f, 58f, paint)
    val mat = UnlitMaterial.create(BlendingMode.OPAQUE)
    mat.setBaseColor(Color4.fromSRGBHex("#FFFFFF"))
    mat.setBaseColorTexture(TextureResource.create(bmp))
    val plate = ModelEntity(MeshResource.createPlane(0.26f, 0.05f, 0.004f), mat)
    plate.setName("make-room-label")
    check(parent.addChild(plate))
    return plate
}


/** Small name plate fixed flush to the camera-facing face of this chair's backrest. */
private fun placeChairLabel(label: Entity?, id: String) {
    val plate = label ?: return
    val m = METRES_PER_CM
    // A backs face the camera, so the visible face is the outer face. B backs face away, so the visible face is the side toward the table.
    val zCm = if (id.startsWith("A")) 25.4 else -19.6
    plate.editPose {
        position = Vector3(0f, (67.5 * m).toFloat(), (zCm * m).toFloat())
        eulerAngles = EulerAngles(0f, 0f, 0f)
        scaleVector = Vector3(0.72f, 0.72f, 1f)
    }
}

private fun labelPlate(parent: Entity, text: String, tucked: Boolean, wide: Boolean = false): Entity {
    val bmpW = if (wide) 236 else 78
    val bmp = android.graphics.Bitmap.createBitmap(bmpW, 64, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    val navy = android.graphics.Color.rgb(1, 31, 91)
    if (tucked) {
        canvas.drawColor(navy)
    } else {
        canvas.drawColor(android.graphics.Color.WHITE)
        val edge = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        edge.color = navy
        edge.style = android.graphics.Paint.Style.STROKE
        edge.strokeWidth = 6f
        canvas.drawRect(3f, 3f, bmpW - 3f, 61f, edge)
    }
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    paint.color = if (tucked) android.graphics.Color.WHITE else navy
    paint.textSize = 44f
    paint.isFakeBoldText = true
    paint.textAlign = android.graphics.Paint.Align.CENTER
    canvas.drawText(text, bmpW / 2f, 46f, paint)
    val mat = UnlitMaterial.create(BlendingMode.OPAQUE)
    mat.setBaseColor(Color4.fromSRGBHex("#FFFFFF"))
    mat.setBaseColorTexture(TextureResource.create(bmp))
    val plate = ModelEntity(MeshResource.createPlane(if (wide) 0.20f else 0.067f, 0.055f, 0.004f), mat)
    plate.setName("make-room-label")
    plate.editPose {
        position = Vector3(0f, (H.BACK_TOP_CM * METRES_PER_CM * 1.05).toFloat(), 0.03f)
        eulerAngles = EulerAngles(0f, 0f, 0f)
        scaleVector = Vector3(1f, 1f, 1f)
    }
    check(parent.addChild(plate))
    return plate
}

private fun addClosePad(
    content: SpatialViewContent,
) {
    if (closePad != null) return

    val padMesh = MeshResource.createBox(
        Vector3(
            0.24f,
            0.07f,
            0.016f,
        ),
        0f,
    )

    val pad = ModelEntity(
        padMesh,
        solid("#011F5B"),
    )

    pad.setName("make-room-close")

    pad.editPose {
        // Above and to the right of the panel, so the pad does not cover the panel or the chair buttons.
        position = Vector3(
            0.62f,
            -0.02f,
            0.22f,
        )

        scaleVector = Vector3(
            1f,
            1f,
            1f,
        )

        eulerAngles = EulerAngles(
            0f,
            0f,
            0f,
        )
    }

    pad.components.set(
        InteractableComponent(),
    )

    pad.createCollisionShapes(true)

    val labelBmp = android.graphics.Bitmap.createBitmap(512, 128, android.graphics.Bitmap.Config.ARGB_8888)
    val labelCanvas = android.graphics.Canvas(labelBmp)
    labelCanvas.drawColor(android.graphics.Color.rgb(1, 31, 91))
    val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    labelPaint.color = android.graphics.Color.WHITE
    labelPaint.textSize = 64f
    labelPaint.isFakeBoldText = true
    labelPaint.textAlign = android.graphics.Paint.Align.CENTER
    labelCanvas.drawText("Back to Room", 256f, 86f, labelPaint)
    val labelMat = UnlitMaterial.create(BlendingMode.OPAQUE)
    labelMat.setBaseColor(Color4.fromSRGBHex("#FFFFFF"))
    labelMat.setBaseColorTexture(TextureResource.create(labelBmp))
    val label = ModelEntity(MeshResource.createPlane(0.16f, 0.040f, 0.002f), labelMat)
    label.setName("make-room-close-stroke")
    label.editPose {
        position = Vector3(0f, 0f, 0.012f)
        scaleVector = Vector3(1f, 1f, 1f)
        eulerAngles = EulerAngles(0f, 0f, 0f)
    }
    label.components.set(InteractableComponent())
    check(pad.addChild(label))

    content.addEntity(pad)

    closePad = pad
}


    // Top-level pieces handed to the view. On this emulator an empty
    // root entity added to the view never draws its children, while the
    // same pieces draw when each one is added to the view directly.
    private val shown = mutableListOf<Entity>()
    private val tilted = mutableMapOf<Entity, Pair<Vector3, EulerAngles>>()
    private val roomShell = mutableSetOf<Entity>()
    private var grabLayer: Entity? = null
    private var lastFloorMode = false
    private var lastGrabbedId: String? = null

    private var lastScene: SceneSnapshot? = null
    private var lastWidth = 0.0

    private fun edgePaintForBack(paint: UnlitMaterial): UnlitMaterial = paint

    private fun solid(hex: String): UnlitMaterial =
        paints.getOrPut(hex) {
            UnlitMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4.fromSRGBHex(hex))
            }
        }

    private val band by lazy {
        // Opaque pale fill. Overlapping translucent band pieces stacked
        // into fan-shaped streaks along the curved part of the route.
        solid("#D5DFEE")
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
    ): Entity {
        val layer = p.layer
        val m = METRES_PER_CM

        val paint = if (layer == Layer3D.BAND) {
            band
        } else {
            solid(layer.hex)
        }

        return box(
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

            val built = box(
                parent = parent,
                paint = solid(hex),
                centre = modelVector(b.cx, b.cy, b.cz),
                size = modelVector(b.sx, b.sy, b.sz),
                yaw = b.rotationDeg,
            )
            if (b.kind == BoxKind.FLOOR || b.kind == BoxKind.TABLE || b.kind == BoxKind.FURNITURE) roomShell.add(built)
        }

        room.modelWalls().forEach {
            val w = piece(parent, it)
            roomShell.add(w)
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
            node.label = labelPlate(group, id, false)
            placeChairLabel(node.label, id)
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
                if (partId.contains("-leg")) node.legs.add(child)
            }

            // Generate collision shapes only for chair meshes.
            group.createCollisionShapes(true)
        }
    }

/**
 * Create or replace a chair's enlarged picking entity.
 *
 * The picking entity is added directly to SpatialViewContent
 * to avoid relying on collision propagation through an
 * otherwise empty parent entity.
 */
private fun syncChairHitEntity(
    content: SpatialViewContent,
    node: ChairNode,
    zone: ChairHitZone,
) {
    if (
        node.hitZone == zone &&
        node.hitEntity != null
    ) {
        return
    }

    node.hitEntity?.let { old ->
        targets.remove(old)
        tilted.remove(old)
        shown.remove(old)

        content.removeEntity(old)
        old.destroy(false)
    }

    node.hitEntity = null
    node.hitZone = null

    if (zone.radiusCm <= 0.0) return

    val proxy = ModelEntity(
        hitMesh(zone.radiusCm),
        hitMaterial(),
    )

    proxy.setName("make-room-hit/${zone.id}")

    proxy.editPose {
        position = positionOf(
            zone.centre,
            H.BACK_TOP_CM / 2.0,
        )

        scaleVector = Vector3(
            1f,
            1f,
            1f,
        )

        eulerAngles = EulerAngles(
            0f,
            0f,
            0f,
        )
    }

    // Apply the identical tabletop pitch used by the room.
    tiltIntoView(proxy)

    proxy.components.set(
        InteractableComponent(),
    )

    proxy.createCollisionShapes(true)

    targets[proxy] = zone.id

    content.addEntity(proxy)
    shown.add(proxy)

    node.hitEntity = proxy
    node.hitZone = zone
}

    fun chairFor(hit: Entity?): String? {
    val direct = resolveChairHit(
        hit = hit,
        targets = targets,
        parentOf = { entity ->
            entity.getParent()
        },
    )

    if (direct != null) return direct

    // Secondary lookup if the SDK returns a different
    // wrapper for a registered native entity.
    var current = hit

    while (current != null) {
        val name = current.getName()

        for ((id, node) in chairs) {
            if (
                node.hitEntity != null &&
                name == "make-room-hit/$id"
            ) {
                return id
            }

            if (name == "make-room-chair/$id") {
                return id
            }
        }

        current = current.getParent()
    }

    return null
}



    private val slideHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var slideTick: Runnable? = null
    private var sliding: Entity? = null

    /** Short move from the previous A3 pose to the new one, so the slide is visible. */
    private fun animateSlide(entity: Entity, from: Vector3) {
        val pose = entity.components.get(TransformComponent::class.java) ?: return
        val to = pose.position
        slideTick?.let { slideHandler.removeCallbacks(it) }
        val start = android.os.SystemClock.uptimeMillis()
        val duration = 700L
        val tick = object : Runnable {
            override fun run() {
                val t = ((android.os.SystemClock.uptimeMillis() - start).toFloat() / duration).coerceIn(0f, 1f)
                val e = 1f - (1f - t) * (1f - t)
                val current = entity.components.get(TransformComponent::class.java) ?: return
                current.position = Vector3(
                    from.x + (to.x - from.x) * e,
                    from.y + (to.y - from.y) * e,
                    from.z + (to.z - from.z) * e,
                )
                entity.components.set(current)
                if (t < 1f) slideHandler.postDelayed(this, 16L) else sliding = null
            }
        }
        sliding = entity
        slideTick = tick
        pose.position = from
        entity.components.set(pose)
        slideHandler.post(tick)
    }

private fun updateChairs(
    scene: SceneSnapshot,
) {
    val content = owner ?: return

    val zones = scene
        .chairHitZones()
        .associateBy { it.id }

    for (placement in scene.chairs) {
        val id = placement.chair.id
        val node = chairs.getValue(id)
        val zone = zones.getValue(id)

        node.parent.setName("make-room-chair/$id")

        if (node.centre != placement.centre) {
            val slideFrom = if (id == "A3" && node.parent in shown) {
                node.parent.components.get(TransformComponent::class.java)?.position
            } else null
            tilted.remove(node.parent)

            node.parent.editPose {
                position = positionOf(
                    placement.centre,
                    0.0,
                )

                // Reset the previous tabletop rotation.
                eulerAngles = EulerAngles(
                    0f,
                    0f,
                    0f,
                )

                scaleVector = Vector3(
                    1f,
                    1f,
                    1f,
                )
            }

            if (node.parent in shown) {
                tiltIntoView(node.parent)
                // The fit pass skips a chair while it slides, so apply the same fit now.
                // Otherwise the moved chair stays at scale 1 and loses the view fit.
                applyModelFit(node.parent)
            }
            if (slideFrom != null && node.parent in shown) {
                animateSlide(node.parent, slideFrom)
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

        val labelText = id + if (placement.keptTucked) "|t" else "|o"
        if (node.labelText != labelText) {
            node.label?.let { oldLabel ->
                node.parent.removeChild(oldLabel)
                oldLabel.destroy(false)
            }
            node.label = labelPlate(node.parent, id, placement.keptTucked)
            placeChairLabel(node.label, id)
            node.labelText = labelText
        }

        syncChairHitEntity(
            content = content,
            node = node,
            zone = zone,
        )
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
            old.destroy(false)
        }

        val layer = Entity()
        marks = layer

        check(parent.addChild(layer))

        scene.modelMarks(guestWidthCm).forEach {
            piece(layer, it)
        }
    }


    private fun dropLayer(layer: Entity?) {
        if (layer == null) return
        if (shown.remove(layer)) owner?.removeEntity(layer)
        tilted.remove(layer)
        layer.destroy(false)
    }

    private fun placeLayer(content: SpatialViewContent, layer: Entity) {
        tiltIntoView(layer)
        content.addEntity(layer)
        shown.add(layer)
    }

    /** Ghost seats, arrows and step numbers for the recommended tucks. */
    private fun updatePreview(
        content: SpatialViewContent,
        scene: SceneSnapshot,
        preview: Boolean,
        centres: Map<String, Pt>,
    ) {
        dropLayer(previewLayer)
        previewLayer = null
        if (!preview || centres.isEmpty()) return
        val layer = Entity()
        val ghost = solid("#697E99")
        val arrow = solid("#011F5B")
        val m = METRES_PER_CM
        // Draw the ghosts above the chair backs and the table top, so every
        // recommended position stays visible from the tabletop camera.
        val ghostUp = 96.0
        var step = 0
        for (placement in scene.chairs) {
            val id = placement.chair.id
            val target = centres[id] ?: continue
            android.util.Log.i("MakeRoomTap", "Preview " + id + " from=" + placement.centre + " to=" + target + " tucked=" + placement.keptTucked)
            if (placement.keptTucked) continue
            step += 1
            val far = target.y > room.depthCm / 2.0
            val up = ghostUp
            // Keep each ghost on its own tucked position, so the A3 and B3 ghosts do not overlap.
            val shownAt = target
            box(
                parent = layer,
                paint = ghost,
                centre = positionOf(shownAt, up),
                size = modelVector(46.0 * m, 8.0 * m, 44.0 * m),
                yaw = 0.0,
            )
            // Outline so the ghost reads as a chair position, not a floor mark.
            val edge = 3.0
            for ((ox, oz, sx, sz) in listOf(
                listOf(0.0, 22.0, 46.0, edge),
                listOf(0.0, -22.0, 46.0, edge),
                listOf(23.0, 0.0, edge, 44.0),
                listOf(-23.0, 0.0, edge, 44.0),
            )) {
                val c = positionOf(shownAt, up + 5.0)
                box(
                    parent = layer,
                    paint = arrow,
                    centre = Vector3(c.x + (ox * m).toFloat(), c.y, c.z + (oz * m).toFloat()),
                    size = modelVector(sx * m, 3.0 * m, sz * m),
                    yaw = 0.0,
                )
            }
            val from = placement.centre
            val dx = shownAt.x - from.x
            val dy = shownAt.y - from.y
            val len = kotlin.math.hypot(dx, dy)
            if (len > 1.0) {
                val mid = Pt((from.x + shownAt.x) / 2.0, (from.y + shownAt.y) / 2.0)
                val yaw = Math.toDegrees(kotlin.math.atan2(dx, -dy))
                box(
                    parent = layer,
                    paint = arrow,
                    centre = positionOf(mid, ghostUp),
                    size = modelVector(18.0 * m, 5.0 * m, len * m),
                    yaw = yaw,
                )
                // Arrow head: two short bars meeting at the ghost.
                val ux = dx / len
                val uy = dy / len
                val head = 26.0
                for (side in listOf(-1.0, 1.0)) {
                    val ang = Math.toRadians(side * 40.0)
                    val hx = -ux * kotlin.math.cos(ang) - uy * kotlin.math.sin(ang)
                    val hy = ux * kotlin.math.sin(ang) - uy * kotlin.math.cos(ang)
                    val tip = Pt(shownAt.x + hx * head / 2.0, shownAt.y + hy * head / 2.0)
                    val hyaw = Math.toDegrees(kotlin.math.atan2(hx, -hy))
                    box(
                        parent = layer,
                        paint = arrow,
                        centre = positionOf(tip, ghostUp),
                        size = modelVector(14.0 * m, 4.0 * m, head * m),
                        yaw = hyaw,
                    )
                }
            }
            val tag = labelPlate(layer, step.toString(), true)
            // Far-side chairs sit near the back wall. Pull their badge toward the door
            // so it stays inside the volume and is not hidden behind the back wall.
            // The far-side destination sits near the back wall. Keep its badge
            // just above that ghost, and shift it toward the middle of the floor
            // so the volume edge does not cut it off.
            // Sit each badge just in front of its ghost and lower, so the top of the volume does not cut it off.
            // Put the badge at the tail of its arrow, on the open floor in front of
            // the chair, below the chair label, so the number stays clear of labels and ghosts.
            val badgeAt = if (len > 1.0) {
                val ux = dx / len
                val uy = dy / len
                // A far-side chair has the back wall behind it, so its badge steps
                // sideways off the arrow instead of back toward the wall.
                // Badge 3 belongs to the far-side chair. Step it past the B3 name,
                // to the right, so the number sits outside the label.
                if (far) Pt(from.x + 120.0, from.y - 20.0) else Pt(from.x - ux * 92.0, from.y - uy * 92.0)
            } else {
                Pt(from.x, from.y - 62.0)
            }
            tag.editPose {
                position = positionOf(badgeAt, 108.0)
                scaleVector = Vector3(0.81f, 0.81f, 0.81f)
            }
            if (far) {
                // Leader from the badge back to the chair, so the number still reads as that chair's step.
                val lx = badgeAt.x - from.x
                val ly = badgeAt.y - from.y
                val llen = kotlin.math.hypot(lx, ly)
                if (llen > 8.0) {
                    val midL = Pt((badgeAt.x + from.x) / 2.0, (badgeAt.y + from.y) / 2.0)
                    val lyaw = Math.toDegrees(kotlin.math.atan2(lx, -ly))
                    box(
                        parent = layer,
                        paint = arrow,
                        centre = positionOf(midL, 102.0),
                        size = modelVector(3.0 * m, 2.0 * m, llen * m),
                        yaw = lyaw,
                    )
                }
            }
        }
        // Lift labels clear of the chair backs. Spread A2 and A3 apart so their plates do not touch,
        // including after A3 slides along the table.
        for ((id, node) in chairs) {
            placeChairLabel(node.label, id)
        }
        previewLayer = layer
        placeLayer(content, layer)
    }

    /** Ring at the door showing the turning space that is free there. */
    private fun updateTurnRing(
        content: SpatialViewContent,
        door: Pt?,
        freeCm: Double,
        needCm: Double,
        whyOpen: Boolean = false,
    ) {
        dropLayer(turnLayer)
        turnLayer = null
        if (door == null || freeCm <= 1.0) return
        val layer = Entity()
        val paint = solid(if (freeCm + 0.05 < needCm) "#990000" else "#011F5B")
        val radius = freeCm / 2.0
        val m = METRES_PER_CM
        val steps = 28
        for (i in 0 until steps) {
            val a = 2.0 * Math.PI * i / steps
            val p = Pt(door.x + radius * kotlin.math.cos(a), door.y + radius * kotlin.math.sin(a))
            box(
                parent = layer,
                paint = paint,
                centre = positionOf(p, 34.0),
                size = modelVector(9.0 * m, 3.0 * m, 9.0 * m),
                yaw = 0.0,
            )
        }
        if (needCm > freeCm + 0.05) {
            val needPaint = solid("#011F5B")
            val needR = needCm / 2.0
            for (i in 0 until steps) {
                if (i % 2 == 1) continue
                val a = 2.0 * Math.PI * i / steps
                val p = Pt(door.x + needR * kotlin.math.cos(a), door.y + needR * kotlin.math.sin(a))
                box(
                    parent = layer,
                    paint = needPaint,
                    centre = positionOf(p, 36.0),
                    size = modelVector(6.0 * m, 3.0 * m, 6.0 * m),
                    yaw = 0.0,
                )
            }
        }
        val short = needCm - freeCm
        val head = if (short > 0.05) {
            "Door turn · " + cm1(short) + " cm short"
        } else {
            "Door turn · " + cm1(-short) + " cm spare"
        }
        val text = cm1(freeCm) + " / " + cm1(needCm) + " cm"
        val tag = if (lastFloorMode) Entity().also { layer.addChild(it) } else widePlate(layer, head, "", short > 0.05)
        // Put the measurement plate in front of the circle, clear of both rings,
        // and join it to the outer ring with a thin leader line.
        val outerR = if (needCm > freeCm + 0.05) needCm / 2.0 else radius
        // Beside the circle, on the open floor to its left, so the plate stays off the rings and the panel.
        // The plate is 0.34 m wide, about 210 cm in room units, so its centre sits
        // far enough left that its right edge clears the outer ring.
        // Above the door circle, inside the model, so the left window edge cannot clip the plate.
        // Higher above the door circle, clear of the A1 and A2 labels.
        // Right side of the model, near the door, below B3 IN and clear of the chair labels.
        val plateAt = Pt(door.x + 150.0, door.y - 18.0)
        tag.editPose {
            position = positionOf(plateAt, 46.0)
            scaleVector = Vector3(0.72f, 0.72f, 0.72f)
        }
        val leadFrom = Pt(door.x + outerR, door.y)
        val leadTo = Pt(plateAt.x - 90.0, plateAt.y)
        val leadLen = kotlin.math.hypot(leadTo.x - leadFrom.x, leadTo.y - leadFrom.y)
        if (leadLen > 1.0) {
            val leadMid = Pt((leadFrom.x + leadTo.x) / 2.0, (leadFrom.y + leadTo.y) / 2.0)
            box(
                parent = layer,
                paint = solid("#011F5B"),
                centre = positionOf(leadMid, 72.0),
                size = modelVector(6.0 * m, 2.0 * m, leadLen * m),
                yaw = Math.toDegrees(kotlin.math.atan2(leadTo.x - leadFrom.x, -(leadTo.y - leadFrom.y))),
            )
        }
        turnLayer = layer
        placeLayer(content, layer)
    }


    private val baseScales = mutableMapOf<Entity, Vector3>()
    private var b3Leader: Entity? = null
    private val slidePieces = mutableListOf<Entity>()
    private val bendPieces = mutableListOf<Entity>()

    private var pinchLayer: Entity? = null

    /** Red blocked stretch and an X at the pinch, drawn above the route so they stay visible. */
    private fun updatePinchMark(content: SpatialViewContent, scene: SceneSnapshot) {
        dropLayer(pinchLayer)
        pinchLayer = null
        if (scene.check.ok) return
        val leg = scene.blockedLeg() ?: return
        val pinch = leg.pinch ?: return
        val path = leg.path
        if (path.size < 2) return
        val layer = Entity()
        val red = solid("#990000")
        val m = METRES_PER_CM
        var best = 0
        var bestD = Double.MAX_VALUE
        for (i in path.indices) {
            val d = kotlin.math.hypot(path[i].x - pinch.x, path[i].y - pinch.y)
            if (d < bestD) { bestD = d; best = i }
        }
        val lo = 0
        val hi = 0
        for (i in lo until hi) {
            val a = path[i]
            val b = path[i + 1]
            val len = kotlin.math.hypot(b.x - a.x, b.y - a.y)
            if (len < 0.5) continue
            val mid = Pt((a.x + b.x) / 2.0, (a.y + b.y) / 2.0)
            box(
                parent = layer,
                paint = red,
                centre = positionOf(mid, 8.0),
                size = modelVector(len * m, 2.2 * m, 16.0 * m),
                yaw = Math.toDegrees(kotlin.math.atan2(b.y - a.y, b.x - a.x)),
            )
        }
        // One camera-facing plate: a white disc with a red ring and X.
        // The floor ring is left out, so the two marks cannot overlap.
        val xMark = pinchPlate(layer)
        xMark.editPose {
            position = positionOf(pinch, 14.0)
            scaleVector = Vector3(0.62f, 0.62f, 0.62f)
        }
        pinchLayer = layer
        placeLayer(content, layer)
    }

    private var slideLayer: Entity? = null
    private var fadedLegs = false
    private var blockLayer: Entity? = null

    /** Before the optional slide, show where A3 would go: a copy of the A3 chair at the destination and "← 20 cm". */
    private fun updateSlideHint(content: SpatialViewContent, scene: SceneSnapshot, hint: Boolean) {
        for (piece in slidePieces) dropLayer(piece)
        slidePieces.clear()
        dropLayer(slideLayer)
        slideLayer = null
        if (fadedLegs) {
            val solidLeg = UnlitMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4.fromSRGBHex("#7D8A9A"))
            }
            for (id in listOf("A2", "A3")) {
                chairs[id]?.legs?.forEach { leg ->
                    (leg as? ModelEntity)?.components?.set(
                        com.pico.spatial.core.ecs.ModelComponent(mesh, solidLeg)
                    )
                }
            }
            fadedLegs = false
        }
        if (!hint) return
        val a3 = scene.chairs.firstOrNull { it.chair.id == "A3" } ?: return
        if (!a3.keptTucked || a3.shiftCm != 0.0) return
        val r = Math.toRadians(a3.chair.facingDeg)
        val side = Pt(kotlin.math.cos(r), kotlin.math.sin(r))
        val from = a3.centre
        val to = Pt(from.x + side.x * 20.0, from.y + side.y * 20.0)

        val layer = Entity()
        val m = METRES_PER_CM
        val navy = solid("#8FA0BC")
        // Second chair entity, same boxes as the real A3, at the post-slide spot.
        val ghost = Entity()
        ghost.setName("make-room-ghost-a3")
        val ghostPaint = solid("#E4EAF3")
        val parts = scene.boxes(room, scale = MODEL_SCALE).filter { it.id == "A3" || it.id.startsWith("A3-") }
        val seat = parts.firstOrNull { it.id == "A3" }
        android.util.Log.i("MakeRoomTap", "Ghost parts=" + parts.size + " from=" + from + " to=" + to + " seat=" + seat)
        // An empty parent added straight to the view does not draw its children
        // on this emulator. Each chair part is a top-level piece, so add the
        // copy the same way: one ModelEntity per part, placed at the landing spot.
        if (seat != null) {
            val origin = positionOf(to, 0.0)
            for (b in parts) {
                // Outline only, so the destination does not cover the real A3 plate.
                continue
                val part = ModelEntity(mesh, ghostPaint)
                part.setName("make-room-ghost-a3")
                part.editPose {
                    position = Vector3(
                        origin.x + (b.cx - seat.cx).toFloat(),
                        origin.y + b.cy.toFloat(),
                        origin.z + (b.cz - seat.cz).toFloat(),
                    )
                    scaleVector = modelVector(b.sx, b.sy, b.sz)
                    eulerAngles = EulerAngles(0f, modelAngle(b.rotationDeg), 0f)
                }
                placeLayer(content, part)
                slidePieces.add(part)
            }
            android.util.Log.i("MakeRoomTap", "Ghost parts added top-level=" + parts.size + " origin=" + origin)
            // Navy edge pieces around the seat and the backrest, so the pale copy reads as a chair.
            val edge = 1.8 * m
            fun edgeBox(cx: Double, cy: Double, cz: Double, sx: Double, sy: Double, sz: Double, yawDeg: Double) {
                val part = ModelEntity(mesh, navy)
                part.setName("make-room-ghost-a3")
                part.editPose {
                    // Nudge the outline toward the camera and up, so it stays readable if a neighbour overlaps the copy.
                    position = Vector3((origin.x + cx).toFloat(), (origin.y + cy + 1.2 * m).toFloat(), (origin.z + cz + 2.4 * m).toFloat())
                    scaleVector = modelVector(sx, sy, sz)
                    eulerAngles = EulerAngles(0f, modelAngle(yawDeg), 0f)
                }
                placeLayer(content, part)
                slidePieces.add(part)
            }
            for (b in parts) {
                if (b.id != "A3" && b.id != "A3-back") continue
                val cx = b.cx - seat.cx
                val cz = b.cz - seat.cz
                val yaw = Math.toRadians(b.rotationDeg)
                val ax = kotlin.math.cos(yaw)
                val az = -kotlin.math.sin(yaw)
                val bx = kotlin.math.sin(yaw)
                val bz = kotlin.math.cos(yaw)
                val hw = b.sx / 2.0
                val hh = b.sy / 2.0
                val hd = b.sz / 2.0
                // Top and bottom edges, along the width.
                for (v in listOf(-1.0, 1.0)) {
                    edgeBox(cx, b.cy + v * hh, cz, b.sx + edge, edge, b.sz + edge, b.rotationDeg)
                }
                // Left and right edges, along the height.
                for (u in listOf(-1.0, 1.0)) {
                    edgeBox(cx + ax * u * hw, b.cy, cz + az * u * hw, edge, b.sy + edge, b.sz + edge, b.rotationDeg)
                }
            }
        }
        // Floor line never rendered. One plate, same path as the other labels, shows the 20 cm move.
        val tagHolder = Entity()
        val tag = cmPlate(tagHolder)
        check(tagHolder.removeChild(tag))
        val mid = Pt((from.x + to.x) / 2.0, (from.y + to.y) / 2.0)
        // Above the backrest tops, over the gap between A3 and the ghost, so the plate clears the chair name plates.
        val tagAt = Pt(mid.x - 185.0, mid.y - 20.0)
        tag.editPose {
            position = positionOf(tagAt, 150.0)
            scaleVector = Vector3(0.56f, 1f, 1f)
            eulerAngles = EulerAngles(0f, 0f, 0f)
        }
        placeLayer(content, tag)
        slidePieces.add(tag)
        android.util.Log.i("MakeRoomTap", "Slide arrow floor from=" + from + " to=" + to)
        slideLayer = layer
        placeLayer(content, layer)
    }

    /** When the route fails at a turn, ring that bend in red and name it, apart from the door-turn circle. */
    private fun updateBlockedBend(content: SpatialViewContent, scene: SceneSnapshot, guestWidthCm: Double, turnNeedCm: Double) {
        dropLayer(blockLayer)
        blockLayer = null
        for (piece in bendPieces) dropLayer(piece)
        bendPieces.clear()
        val leg = listOf(scene.check.toSeat, scene.check.backToDoor).firstOrNull { !it.found && it.blockedByTurn && it.pinch != null } ?: return
        val p = leg.pinch ?: return
        val layer = Entity()
        val paint = solid("#990000")
        val m = METRES_PER_CM
        val radius = 28.0
        for (ring in listOf(radius, radius - 6.0)) {
            for (i in 0 until 28) {
                val a = 2.0 * Math.PI * i / 28
                val q = Pt(p.x + ring * kotlin.math.cos(a), p.y + ring * kotlin.math.sin(a))
                box(parent = layer, paint = paint, centre = positionOf(q, 78.0), size = modelVector(9.0 * m, 5.0 * m, 9.0 * m), yaw = 0.0)
            }
        }
        val have = if (leg.blockedByTurn) (leg.tightestTurnCm ?: leg.gapCm) else leg.gapCm
        val need = if (leg.blockedByTurn) turnNeedCm else guestWidthCm
        // The red X is drawn into the label texture, at its left end. A separate disc did not show.
        val tag = widePlate(layer, "B3 bend blocked", "", true, markX = true)
        // y grows away from the entrance, toward the back of the view. Put the label in front of the bend.
        val at = Pt(p.x + 150.0, p.y - 155.0)
        tag.editPose {
            position = positionOf(at, 80.0)
            scaleVector = Vector3(0.72f, 0.72f, 0.72f)
        }
        val leadFrom = Pt(p.x + radius, p.y)
        val leadTo = Pt(at.x - 0.09 / METRES_PER_CM, at.y)
        val ll = kotlin.math.hypot(leadTo.x - leadFrom.x, leadTo.y - leadFrom.y)
        if (ll > 1.0) {
            box(
                parent = layer,
                paint = paint,
                centre = positionOf(Pt((leadFrom.x + leadTo.x) / 2.0, (leadFrom.y + leadTo.y) / 2.0), 60.0),
                size = modelVector(4.0 * m, 2.0 * m, ll * m),
                yaw = Math.toDegrees(kotlin.math.atan2(leadTo.x - leadFrom.x, -(leadTo.y - leadFrom.y))),
            )
        }
        blockLayer = layer
        placeLayer(content, layer)
    }

    private var previewLayer: Entity? = null
    private var lastPreview = false
    private var lastWhy = false
    private var turnLayer: Entity? = null

private fun updateGrabRing(content: SpatialViewContent, scene: SceneSnapshot, grabbedChairId: String?) {
    grabLayer?.let { g ->
        runCatching { content.removeEntity(g); g.destroy(false) }
        shown.remove(g); tilted.remove(g); baseScales.remove(g)
    }
    grabLayer = null
    val id = grabbedChairId ?: return
    val placement = scene.chairs.firstOrNull { it.chair.id == id } ?: return
    val layer = Entity()
    layer.setName("make-room-grab-ring")
    val r = 34.0
    val segs = 20
    val step = 2.0 * Math.PI / segs
    val segLen = 2.0 * r * Math.sin(step / 2.0) * 0.72
    val m = METRES_PER_CM
    val ringPaint = UnlitMaterial.create(BlendingMode.OPAQUE).apply {
        setBaseColor(Color4.fromSRGBHex("#990000"))
    }
    for (i in 0 until segs) {
        val ang = i * step
        val px = placement.centre.x + r * Math.cos(ang)
        val py = placement.centre.y + r * Math.sin(ang)
        box(
            parent = layer,
            paint = ringPaint,
            centre = positionOf(Pt(px, py), 3.5),
            size = modelVector(segLen * m, 3.0 * m, 5.0 * m),
            yaw = Math.toDegrees(ang) + 90.0,
        )
    }
    // Floating grab badge positioned cleanly to the left of the grabbed chair
    val badge = widePlate(layer, "Grabbed " + id + " · live route", "", short = false)
    badge.editPose {
        position = positionOf(Pt(placement.centre.x - 225.0, placement.centre.y - 30.0), H.BACK_TOP_CM + 82.0)
    }
    tiltIntoView(layer)
    content.addEntity(layer)
    shown.add(layer)
    grabLayer = layer
}

fun show(
    content: SpatialViewContent,
    scene: SceneSnapshot,
    guestWidthCm: Double,
    preview: Boolean = false,
    previewCentres: Map<String, Pt> = emptyMap(),
    doorTurnCm: Double = 0.0,
    turnNeedCm: Double = 0.0,
    door: Pt? = null,
    slideHint: Boolean = false,
    whyOpen: Boolean = false,
    floorMode: Boolean = false,
    grabbedChairId: String? = null,
) {
    if (owner !== content) {
        clear()
    }

    if (
        root != null &&
        lastScene == scene &&
        lastWidth == guestWidthCm &&
        lastPreview == preview &&
        lastWhy == whyOpen &&
        lastFloorMode == floorMode &&
        lastGrabbedId == grabbedChairId
    ) {
        return
    }
    lastWhy = whyOpen
    lastFloorMode = floorMode
    lastGrabbedId = grabbedChairId

    val parent = root ?: Entity().also { staging ->
        owner = content
        root = staging

        staging.editPose {
            position = Vector3(
                0f,
                0f,
                0f,
            )

            eulerAngles = EulerAngles(
                0f,
                0f,
                0f,
            )

            scaleVector = Vector3(
                1f,
                1f,
                1f,
            )
        }

        build(
            parent = staging,
            scene = scene,
        )
    }

    updateChairs(scene)

    updateMarks(
        parent = parent,
        scene = scene,
        guestWidthCm = guestWidthCm,
    )

        for ((id, node) in chairs) {
            placeChairLabel(node.label, id)
        }
    updatePreview(content, scene, preview, previewCentres)
    run {
        val slid = scene.chairs.firstOrNull { it.chair.id == "A3" }?.shiftCm ?: 0.0
        for ((id, node) in chairs) {
            val a3Tucked = scene.chairs.firstOrNull { it.chair.id == "A3" }?.keptTucked == true
            val b3Tucked = scene.chairs.firstOrNull { it.chair.id == "B3" }?.keptTucked == true
            val a2Tucked = scene.chairs.firstOrNull { it.chair.id == "A2" }?.keptTucked == true
            val dx = when (id) {
                // Keep A3 IN over its own backrest, shifted left so B3 IN cannot cover it.
                "A3" -> if (slid != 0.0) -6.0 else if (a3Tucked && b3Tucked) 18.0 else if (a3Tucked) 8.0 else 0.0
                // B3 IN sits to the right of B3, clear of A3 IN.
                "B3" -> if (b3Tucked) 48.0 else 0.0
                "A2" -> if (slid != 0.0) -42.0 else if (a2Tucked) -36.0 else 0.0
                "B1" -> -28.0
                "B2" -> 22.0
                else -> 0.0
            }
            val lift = when {
                id == "A2" && slid != 0.0 -> 250.0
                id == "A2" && a2Tucked -> 250.0
                id == "A2" -> 150.0
                id == "A3" && slid != 0.0 -> 146.0
                // Tucked A3: above its own backrest, and high enough that the chair does not hide it.
                id == "A3" && a3Tucked -> 184.0
                // Tucked B3: above its own backrest, higher than A3 IN so the plates do not meet.
                id == "B3" && b3Tucked -> 210.0
                id.startsWith("B") -> 70.0
                else -> 108.0
            }
            placeChairLabel(node.label, id)
            if (id == "B3") {
                b3Leader?.let { leader -> runCatching { node.parent.removeChild(leader); leader.destroy(false) } }
                b3Leader = null
                val tuckedB3 = scene.chairs.firstOrNull { it.chair.id == "B3" }?.keptTucked == true
                if (false && tuckedB3 && dx != 0.0) {
                    // Short leader from the top of B3's back to the B3 IN plate above and right of B2.
                    val m = METRES_PER_CM
                    val x0 = 0.0
                    val y0 = H.BACK_TOP_CM + 4.0
                    val x1 = dx
                    val y1 = lift - 24.0
                    val ll = kotlin.math.hypot(x1 - x0, y1 - y0)
                    val leader = box(
                        parent = node.parent,
                        paint = solid("#011F5B"),
                        centre = modelVector((x0 + x1) / 2.0 * m, (y0 + y1) / 2.0 * m, 0.03),
                        size = modelVector(3.0 * m, ll * m, 2.0 * m),
                        yaw = 0.0,
                    )
                    leader.editPose {
                        eulerAngles = EulerAngles(0f, 0f, modelAngle(-Math.toDegrees(kotlin.math.atan2(x1 - x0, y1 - y0))))
                    }
                    leader.setName("make-room-b3-leader")
                    b3Leader = leader
                }
            }
        }
    }
    updateTurnRing(content, door, doorTurnCm, turnNeedCm, whyOpen)
    updatePinchMark(content, scene)
    updateSlideHint(content, scene, slideHint)
    updateBlockedBend(content, scene, guestWidthCm, turnNeedCm)
    updateGrabRing(content, scene, grabbedChairId)
    lastPreview = preview

    // Only newly constructed pieces remain under staging.
    for (piece in parent.getChildren().toList()) {
        check(parent.removeChild(piece))

        tiltIntoView(piece)

        content.addEntity(piece)
        shown.add(piece)
    }

    // Back to Room is a panel button, so the pad does not cover the panel.

    // Keep every piece at the pose for the active view: Tabletop (42 deg, miniature) or Floor 1:1 (flat, life-size).
    val activePitch = if (floorMode) FLOOR_PITCH else VIEW_PITCH
    val activeFit = if (floorMode) FLOOR_FIT else MODEL_FIT
    val a = Math.toRadians(activePitch)
    val c = Math.cos(a).toFloat()
    val sn = Math.sin(a).toFloat()
    for (piece in shown) {
        if (piece === sliding) continue
        val saved = tilted[piece] ?: continue
        val pose = piece.components.get(TransformComponent::class.java) ?: continue
        val base = saved.first
        val baseRot = saved.second
        val baseScale = baseScales.getOrPut(piece) { pose.scaleVector }
        if (floorMode && piece in roomShell) {
            // Hide the opaque tabletop floor slab in 1:1 Floor mode so the real room floor shows through.
            pose.scaleVector = Vector3(0.0001f, 0.0001f, 0.0001f)
            pose.position = Vector3(0f, -5f, 0f)
            piece.components.set(pose)
            continue
        }
        val lift = if (floorMode || piece.getName() == "make-room-close" || piece.getParent()?.getName() == "make-room-close") 0f else 0.02f
        val yOffset = if (floorMode) 0f else -0.055f
        pose.position = Vector3(base.x, base.y * c - base.z * sn + lift + yOffset, base.y * sn + base.z * c)
        pose.eulerAngles = EulerAngles(baseRot.pitch + modelAngle(activePitch), baseRot.yaw, baseRot.roll)
        if (floorMode) {
            // Shift the 1:1 room so the doorway and right-side route sit dead-centre in front of the user.
            val shiftX = -0.35f
            val shiftZ = -0.55f
            pose.position = Vector3(
                pose.position.x * activeFit + shiftX,
                pose.position.y * activeFit + FLOOR_DROP_M,
                pose.position.z * activeFit + FLOOR_FORWARD_M + shiftZ,
            )
            val isChairGroup = chairs.values.any { it.parent === piece }
            val yFit = if (isChairGroup) activeFit * 0.03f else activeFit
            pose.scaleVector = Vector3(baseScale.x * activeFit, baseScale.y * yFit, baseScale.z * activeFit)
        } else {
            pose.position = Vector3(pose.position.x * activeFit, pose.position.y * activeFit + MODEL_LIFT, pose.position.z * activeFit)
            pose.scaleVector = if (activeFit != 1f) Vector3(baseScale.x * activeFit, baseScale.y * activeFit, baseScale.z * activeFit) else baseScale
        }
        piece.components.set(pose)
    }

    for ((id, node) in chairs) {
        val hp = node.hitEntity?.components?.get(TransformComponent::class.java)?.position
        val cp = node.parent.components.get(TransformComponent::class.java)?.position
        android.util.Log.i("MakeRoomTap", "Chair " + id + " centre=" + node.centre + " chairPose=" + cp + " hitPose=" + hp + " zone=" + node.hitZone)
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
    private fun applyModelFit(piece: Entity) {
        val pose = piece.components.get(TransformComponent::class.java) ?: return
        val fit = MODEL_FIT
        pose.position = Vector3(pose.position.x * fit, pose.position.y * fit + MODEL_LIFT, pose.position.z * fit)
        val baseScale = baseScales.getOrPut(piece) { pose.scaleVector }
        pose.scaleVector = Vector3(baseScale.x * fit, baseScale.y * fit, baseScale.z * fit)
        piece.components.set(pose)
    }

    private fun tiltIntoView(piece: Entity) {
        if (piece in tilted) return
        val pose: TransformComponent = piece.components.get(TransformComponent::class.java)
            ?: TransformComponent()
        val base = pose.position
        val baseRot = pose.eulerAngles
        tilted[piece] = base to baseRot
        val a = Math.toRadians(VIEW_PITCH)
        val c = Math.cos(a).toFloat()
        val sn = Math.sin(a).toFloat()
        val lift = if (piece.getName() == "make-room-close") 0f else 0.02f
        pose.position = Vector3(
            base.x,
            base.y * c - base.z * sn + lift - 0.055f,
            base.y * sn + base.z * c,
        )
        pose.eulerAngles = EulerAngles(
            baseRot.pitch + modelAngle(VIEW_PITCH),
            baseRot.yaw,
            baseRot.roll,
        )
        piece.components.set(pose)
    }

fun clear() {
    val content = owner

    for (piece in shown) {
        runCatching {
            content?.removeEntity(piece)
        }

        runCatching {
            piece.destroy(false)
        }
    }

    shown.clear()
    tilted.clear()
    roomShell.clear()
    grabLayer = null
    lastFloorMode = false
    lastGrabbedId = null

    closePad?.let { pad ->
        runCatching {
            content?.removeEntity(pad)
        }

        runCatching {
            pad.destroy(false)
        }
    }

    closePad = null

    root?.let { staging ->
        runCatching {
            staging.destroy(false)
        }
    }

    targets.clear()
    chairs.clear()
    hitMeshes.clear()
    paints.clear()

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

/** A choice button that is filled when it is the current choice. The label stays on one line. */
@Composable
private fun ChoiceButton(label: String, selected: Boolean, compact: Boolean = false, onClick: () -> Unit) {
    val pad = PaddingValues(horizontal = if (compact) 2.dp else 10.dp, vertical = 6.dp)
    if (selected) {
        Button(
            onClick = onClick,
            colors = ButtonDefaults.buttonColors(Palette.navy, Palette.white),
            contentPadding = pad,
        ) { Text(label, maxLines = 1, softWrap = false) }
    } else {
        Button(onClick = onClick, contentPadding = pad) { Text(label, maxLines = 1, softWrap = false) }
    }
}

@Composable
private fun Body(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier = modifier, style = PicoTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal))

private val introText = listOf(
    "1 of 3. Pick the guest's seat with the seat buttons, or tap a chair in the room.",
    "2 of 3. Step through the dinner with the Timeline button.",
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
        Text(
            momentStatus(scene.check, state.showPlan && state.handTucked.isEmpty(), state.handTucked.isNotEmpty(), state.guest.turningDiameterCm),
            style = PicoTheme.typography.titleMedium,
            color = if (scene.check.ok) Palette.navy else Palette.red,
        )
        if (scene.check.ok) {
            turningWarning(scene.check, state.guest.turningDiameterCm)?.let {
                Text(it, color = Palette.red, style = PicoTheme.typography.titleMedium)
            }
        }
        if (scene.check.ok) {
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

/** Room window: the dining room stays in the centre, with the controls above it and the Timeline or Move Sheet beside it. */
@Composable
fun RoomWindow(modifier: Modifier = Modifier) {
    val state = DinnerState
    val navigator = LocalSpatialNavigator.current
    // The Timeline and the Move Sheet open as a column beside the room, so the room stays visible.
    val panel = remember { mutableStateOf(0) }
    var volumeOpen by remember { mutableStateOf(false) }
    var roomMinimized by remember { mutableStateOf(false) }
    LaunchedEffect(modelWindowMounted) {
        if (!modelWindowMounted && roomMinimized) {
            navigator.openWindowContainer("RoomWindow")
            roomMinimized = false
            volumeOpen = false
        }
    }
    val volumeFailed = remember { mutableStateOf(false) }
    val legendOpen = remember { mutableStateOf(false) }
    val viewMenu = remember { mutableStateOf(false) }
    val scene = state.scene()
    Column(modifier = modifier.fillMaxSize().background(Palette.white).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Make Room", style = PicoTheme.typography.titleLarge)
            Spacer(Modifier.width(8.dp))
            state.rooms.forEachIndexed { i, room ->
                ChoiceButton(room.name, i == state.roomIndex) { state.chooseRoom(i) }
            }
            Spacer(Modifier.width(8.dp))
            Body("Seat " + state.seatId)
            for (row in listOf("B", "A")) {
                state.room.chairs.filter { it.id.startsWith(row) }.forEach { chair ->
                    ChoiceButton(chair.id, chair.id == state.seatId) { state.chooseSeat(chair.id) }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Moment.entries.forEach { m ->
                val plan = if (state.showPlan) state.result?.best else state.result?.current
                val check = if (state.handTucked.isNotEmpty()) state.sceneFor(m).check else plan?.checks?.firstOrNull { it.moment == m }
                val word = when {
                    check == null -> ""
                    check.ok -> " open"
                    else -> " blocked"
                }
                ChoiceButton(m.label + word, m == state.moment) { state.chooseMoment(m) }
            }
            PlanButton(if (state.showPlan && state.handTucked.isEmpty()) "Showing the plan" else "Show the plan", state.showPlan && state.handTucked.isEmpty()) { state.notePlanChange(); state.setPlanShown(!state.showPlan) }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionButton(if (volumeOpen) "Close 3D model window" else "Open 3D model window") {
                volumeFailed.value = false
                try {
                    if (volumeOpen) {
                        navigator.closeWindowContainer(MODEL_WINDOW)
                        volumeOpen = false
                    } else {
                        navigator.openWindowContainer(MODEL_WINDOW)
                        volumeOpen = true
                        // Step the Room panel aside so the model is in front and receives taps.
                        navigator.closeWindowContainer("RoomWindow")
                        roomMinimized = true
                    }
                } catch (_: Exception) {
                    volumeFailed.value = true
                }
            }
            ChoiceButton("Timeline", panel.value == 1) { panel.value = if (panel.value == 1) 0 else 1 }
            ChoiceButton("Move Sheet", panel.value == 2) { panel.value = if (panel.value == 2) 0 else 2 }
            Spacer(Modifier.width(6.dp))
            ChoiceButton("View", viewMenu.value) { viewMenu.value = !viewMenu.value }
            if (state.handTucked.isNotEmpty() || state.canUndo) {
                ActionButton("Undo") { state.undoTuck() }
            }
            if (volumeFailed.value) Body("The 3D window is unavailable. The Room view is still available.")
        }
        Spacer(Modifier.height(6.dp))
        val mode = when (state.view) {
            RoomView.MODEL -> RoomViewMode.MODEL
            RoomView.FLAT -> RoomViewMode.MAP
            RoomView.LIFE_SIZE -> if (LIFE_SIZE_READY) RoomViewMode.STAND else RoomViewMode.MODEL
        }
        Row(Modifier.weight(1f).fillMaxWidth()) {
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                BoxModelView(
                    room = state.room,
                    scene = scene,
                    guestWidthCm = state.guest.widthCm,
                    mode = mode,
                    onBoxTap = { id ->
                        // On the flat map, tapping another chair tucks it in or lets it out.
                        if (state.view == RoomView.FLAT && id != state.seatId) state.toggleTucked(id) else state.chooseSeat(id)
                    },
                    modifier = Modifier.fillMaxSize(),
                    yawDeg = 35.0,
                    pitchDeg = 35.0,
                    doorWidthCm = 90.0,
                    showControls = !viewMenu.value,
                    returnToSeat = state.returnToSeat,
                )
                if (state.introStep <= 2) {
                    Box(Modifier.align(Alignment.TopStart).padding(12.dp).width(420.dp)) { Intro() }
                }
                if (viewMenu.value) {
                    Column(
                        Modifier.align(Alignment.TopEnd).padding(8.dp)
                            .background(Palette.white, RoundedCornerShape(10.dp)).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ChoiceButton("3D model", state.view == RoomView.MODEL) { state.chooseView(RoomView.MODEL); viewMenu.value = false }
                        ChoiceButton("Flat map", state.view == RoomView.FLAT) { state.chooseView(RoomView.FLAT); viewMenu.value = false }
                        ChoiceButton(if (legendOpen.value) "Hide legend" else "Legend", legendOpen.value) { legendOpen.value = !legendOpen.value; viewMenu.value = false }
                        if (LIFE_SIZE_READY) {
                            ChoiceButton("Stand in the room", state.view == RoomView.LIFE_SIZE) { state.chooseView(RoomView.LIFE_SIZE); viewMenu.value = false }
                        }
                    }
                }
                if (!legendOpen.value && state.view == RoomView.FLAT && panel.value == 0) {
                    // Use the empty side of the flat map for the legend.
                    Column(
                        Modifier.align(Alignment.CenterStart).padding(8.dp).width(250.dp)
                            .background(Palette.white, RoundedCornerShape(10.dp)).padding(10.dp),
                    ) {
                        Legend(state.view, scene, planShown = state.showPlan)
                    }
                }
                if (legendOpen.value) {
                    Column(
                        Modifier.align(Alignment.TopStart).padding(8.dp).width(330.dp)
                            .background(Palette.white, RoundedCornerShape(10.dp)).padding(10.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Legend(state.view, scene, planShown = state.showPlan)
                    }
                }
            }
            if (panel.value != 0) {
                Spacer(Modifier.width(10.dp))
                // Keep the room at 60% or more of the width beside a side panel.
                Box(Modifier.fillMaxWidth(0.36f).fillMaxHeight()) {
                    if (panel.value == 1) TimelineWindow() else MoveSheetWindow()
                }
            }
        }
        StatusStrip(scene)
    }
}

private fun momentStatus(
    check: dev.johnk.makeroom.core.MomentCheck,
    withPlan: Boolean,
    handChanged: Boolean = false,
    needCm: Double = 0.0,
): String {
    val layout = if (handChanged) "Your changes" else if (withPlan) "Recommended plan" else "As it is"
    if (!check.ok) return layout + " · Route blocked"
    return layout + " · Route open"
}

/** The turning shortfall, shown as a warning under the status line. */
private fun turningWarning(check: dev.johnk.makeroom.core.MomentCheck, needCm: Double): String? {
    val parts = mutableListOf<String>()
    val door = minOf(check.toSeat.doorTurnCm, check.backToDoor.doorTurnCm)
    val seat = minOf(check.toSeat.seatTurnCm, check.backToDoor.seatTurnCm)
    if (door < needCm - 0.05) parts.add("Door turn " + cm1(needCm - door) + " cm short")
    if (seat < needCm - 0.05) parts.add("Seat turn " + cm1(needCm - seat) + " cm short")
    return if (parts.isEmpty()) null else "Warning: " + parts.joinToString(" · ")
}

/** Turning space at the door and at the seat, with the free diameter and the diameter needed. */
fun turningLines(check: dev.johnk.makeroom.core.MomentCheck, needCm: Double): List<String> =
    dev.johnk.makeroom.core.turningLines(check, needCm)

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
private fun LegendSample(color: androidx.compose.ui.graphics.Color, dashed: Boolean) {
    Box(Modifier.width(34.dp).height(12.dp), contentAlignment = Alignment.Center) {
        if (dashed) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(3) { Box(Modifier.width(8.dp).height(4.dp).background(color)) }
            }
        } else {
            Box(Modifier.width(34.dp).height(if (color == Palette.navy || color == Palette.red) 5.dp else 12.dp).background(color, RoundedCornerShape(2.dp)))
        }
    }
}

@Composable
private fun Legend(view: RoomView, scene: dev.johnk.makeroom.core.SceneSnapshot, planShown: Boolean) {
    val blocked = !scene.check.ok
    Text("Legend", style = PicoTheme.typography.titleMedium)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { LegendSample(Palette.navy, false); Body("Navy line: route to the seat.") }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { LegendSample(androidx.compose.ui.graphics.Color(0x4D011F5B), false); Body("Light navy band: the guest's full width along the route.") }
    if (!blocked && scene.moment == dev.johnk.makeroom.core.Moment.RETURN) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { LegendSample(Palette.navy, true); Body("Dashed navy line: route back to the door.") }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { LegendSample(androidx.compose.ui.graphics.Color(0x33990000), false); Body("Pale red floor: the guest does not fit there.") }
    if (blocked) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { LegendSample(Palette.red, false); Body("Red line and red band: the way the guest would go where it does not fit.") }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { LegendSample(Palette.red, false); Body("Red dimension line: the narrowest gap, with its width.") }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { LegendSample(Palette.navy, false); Body("Dark navy chair: the guest's seat.") }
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
    Column(modifier = modifier.fillMaxSize().background(Palette.white).padding(12.dp).verticalScroll(rememberScrollState())) {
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
        // Two rows of two, so each moment name fits in the narrow side column.
        moments.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                pair.forEach { m ->
                    Box(Modifier.weight(1f)) {
                        ChoiceButton(m.label, m == state.moment) { state.chooseMoment(m) }
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionButton("Previous") { state.stepMoment(-1) }
            ActionButton("Next") { state.stepMoment(1) }
        }
        Spacer(Modifier.height(12.dp))
        Body(momentNote(state.moment, state.returnToSeat))
        if (state.moment == Moment.RETURN) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceButton("Door to seat", state.returnToSeat) { state.chooseReturnDirection(true) }
                ChoiceButton("Seat to door", !state.returnToSeat) { state.chooseReturnDirection(false) }
            }
        }
        Spacer(Modifier.height(12.dp))

        val result = state.result
        if (result == null) {
            Text("Working out the plan for seat " + state.seatId + "...", style = PicoTheme.typography.titleMedium)
        } else {
            TimelineTable(result)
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
    if (!c.ok) "blocked" else if (tightTurns(c).isEmpty()) "open" else "open, tight"

@Composable
private fun StatusChip(status: String) {
    val (bg, fg, mark) = when (status) {
        "open" -> Triple(Palette.tucked, Palette.white, "\u2713 open")
        "blocked" -> Triple(Palette.red, Palette.white, "\u2715 blocked")
        else -> Triple(Palette.floor, Palette.navy, status.replace(", ", "\n"))
    }
    Text(mark, color = fg, maxLines = 2, modifier = Modifier.background(bg, RoundedCornerShape(8.dp)).padding(horizontal = 3.dp, vertical = 2.dp), style = PicoTheme.typography.bodySmall)
}

@Composable
private fun StatusRow(a: String, b: String, c: String, current: Boolean, header: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().background(if (current) Palette.floor else Palette.white, RoundedCornerShape(8.dp)).padding(vertical = 6.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (header) {
            Text(a, Modifier.weight(1.1f), style = PicoTheme.typography.titleMedium)
            Text(b, Modifier.weight(1f), style = PicoTheme.typography.titleMedium)
            Text(c, Modifier.weight(1f), style = PicoTheme.typography.titleMedium)
        } else {
            Body((if (current) "\u25B6 " else "") + a, Modifier.width(104.dp))
            Row(Modifier.width(112.dp)) { StatusChip(b) }
            Row(Modifier.weight(1f)) { StatusChip(c) }
        }
    }
}

private fun momentNote(m: Moment, returnToSeat: Boolean = false): String =
    when (m) {
        Moment.ARRIVAL -> "Arrival: guests come in and the chairs are still tucked in."
        Moment.SEATED -> "Seated: everyone is at the table with chairs tucked in."
        Moment.MID_MEAL -> "Mid-meal: occupied chairs are pulled out from the table."
        Moment.RETURN -> if (returnToSeat) "Return, door to seat: the guest comes back to the same seat, with chairs still pulled out."
            else "Return, seat to door: the guest leaves the seat for the door, with chairs still pulled out."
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
    if (result.ranked.size <= 1 && turnsAndSeatFit(best)) return
    val open = remember { mutableStateOf(false) }
    Spacer(Modifier.height(12.dp))
    ActionButton(if (open.value) "Hide other plans" else "Compare other plans") { open.value = !open.value }
    if (!open.value) return
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text("People", Modifier.width(64.dp), style = PicoTheme.typography.titleMedium)
        Text("Changes", Modifier.weight(1f), style = PicoTheme.typography.titleMedium)
        Text("Turning", Modifier.width(76.dp), style = PicoTheme.typography.titleMedium)
    }
    result.ranked.forEach { p ->
        val ids = p.changes.joinToString(", ") { ch ->
            when (ch) {
                is dev.johnk.makeroom.core.ChairChange.KeepTucked -> ch.chairId + " in"
                is dev.johnk.makeroom.core.ChairChange.Shift -> ch.chairId + " " + cm(ch.shiftCm) + " cm"
                else -> MoveSheetText.line(ch)
            }
        }.ifEmpty { "none" }
        Row(
            Modifier.fillMaxWidth().background(if (p === best) Palette.floor else Palette.white, RoundedCornerShape(8.dp)).padding(vertical = 4.dp, horizontal = 2.dp),
        ) {
            Body(p.peopleAsked.toString(), Modifier.width(64.dp))
            Body(ids, Modifier.weight(1f))
            Body(if (turnsAndSeatFit(p)) "fits" else "tight", Modifier.width(76.dp))
        }
    }
    if (!turnsAndSeatFit(best)) {
        val more = result.ranked.firstOrNull { it.peopleAsked > best.peopleAsked && turnsAndSeatFit(it) }
        Spacer(Modifier.height(6.dp))
        Body(
            if (more != null) "Asking " + more.peopleAsked + " people instead of " + best.peopleAsked + " gives room to turn and space beside the seat."
            else "No plan within the limits gives full turning space at the door and the seat.",
        )
    }
}

@Composable
private fun PlanDetails(result: DinnerResult) {
    val state = DinnerState
    val best = result.best
    val lines = dev.johnk.makeroom.core.moveSheetSummary(result)
    Text(lines.first(), style = PicoTheme.typography.titleMedium)
    lines.drop(1).forEach { Body(it) }
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PlanButton(if (state.showPlan) "Showing the plan" else "Show the plan in the room", state.showPlan) { state.notePlanChange(); state.setPlanShown(!state.showPlan) }
    }
    RankedPlans(result)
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
    Body(label + ": " + cm1(value) + " cm")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        ActionButton("-5 cm") { onStep(-5.0) }
        ActionButton("+5 cm") { onStep(5.0) }
    }
    Body(note)
    Spacer(Modifier.height(6.dp))
}
