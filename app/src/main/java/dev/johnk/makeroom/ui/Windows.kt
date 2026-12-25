package dev.johnk.makeroom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import dev.johnk.makeroom.core.Ada2010
import dev.johnk.makeroom.core.ChairChange
import dev.johnk.makeroom.core.DinnerResult
import dev.johnk.makeroom.core.Moment
import dev.johnk.makeroom.core.MoveSheetText
import dev.johnk.makeroom.core.boxes
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

const val TIMELINE_WINDOW = "TimelineWindow"
const val MOVE_SHEET_WINDOW = "MoveSheetWindow"
const val LIFE_SIZE_WINDOW = "LifeSizeWindow"

private fun cm(v: Double): String = v.roundToInt().toString()

private fun cm1(v: Double): String {
    val r = Math.round(v * 10) / 10.0
    return if (r == r.toLong().toDouble()) r.toLong().toString() else r.toString()
}

@Composable
private fun ActionButton(label: String, onClick: () -> Unit) {
    Button(onClick = onClick) { Text(label) }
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
        ActionButton("Skip") { state.skipIntro() }
    }
    Spacer(Modifier.height(12.dp))
}

/** Room window: the dining room as a 3D tabletop model or a flat map, with the controls. */
@Composable
fun RoomWindow(modifier: Modifier = Modifier) {
    val state = DinnerState
    val navigator = LocalSpatialNavigator.current
    LaunchedEffect(Unit) {
        navigator.openWindowContainer(TIMELINE_WINDOW)
        navigator.openWindowContainer(MOVE_SHEET_WINDOW)
    }
    val scene = state.scene()
    Row(modifier = modifier.fillMaxSize().background(Palette.white).padding(24.dp)) {
        Column(modifier = Modifier.width(400.dp).fillMaxHeight().verticalScroll(rememberScrollState())) {
            Text("Make Room", style = PicoTheme.typography.titleLarge)
            Body("Same table. Same seat. Nobody has to get up.")
            Spacer(Modifier.height(12.dp))
            Intro()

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
            Body(
                when {
                    state.solving -> "Working out the plan for seat " + state.seatId + "..."
                    else -> momentStatus(scene.check.ok, state.showPlan)
                },
            )
            if (!state.solving && !scene.check.ok) {
                scene.check.toSeat.pinch?.let {
                    Text(
                        "Tightest point: " + cm1(scene.check.toSeat.gapCm) + " cm here, " + cm1(state.guest.widthCm) + " cm needed.",
                        color = Palette.red,
                        style = PicoTheme.typography.titleMedium,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceButton(if (state.showPlan) "Showing the plan" else "Show the plan", state.showPlan) { state.setPlanShown(!state.showPlan) }
            }
            Spacer(Modifier.height(12.dp))
            Text("View", style = PicoTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceButton("3D model", state.show3d) { state.set3dShown(true) }
                ChoiceButton("Flat map", !state.show3d) { state.set3dShown(false) }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("Stand in the room") { navigator.openWindowContainer(LIFE_SIZE_WINDOW) }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("Timeline") { navigator.openWindowContainer(TIMELINE_WINDOW) }
                ActionButton("Move Sheet") { navigator.openWindowContainer(MOVE_SHEET_WINDOW) }
            }
            Spacer(Modifier.height(16.dp))
            Legend(state.show3d)
        }
        Spacer(Modifier.width(16.dp))
        if (state.show3d) {
            val boxes = scene.boxes(state.room)
            BoxModelView(
                boxes = boxes,
                labels = chairLabels(scene, boxes),
                onBoxTap = { state.chooseSeat(it) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        } else {
            FloorPlan(
                room = state.room,
                scene = scene,
                guestWidthCm = state.guest.widthCm,
                showGhosts = state.showPlan,
                onSeatTap = { state.chooseSeat(it) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}

private fun momentStatus(ok: Boolean, withPlan: Boolean): String {
    val layout = if (withPlan) "With the plan" else "As it is"
    return if (ok) layout + ": the route to the seat and back is open." else layout + ": the route is blocked."
}

@Composable
private fun Legend(is3d: Boolean) {
    if (is3d) {
        Body("3D model at 1:10. Navy tiles: the route to the seat. Red tiles: the way the guest would go where the route is blocked, with the tightest point marked.")
    } else {
        Body("Navy line: route to the seat. Dashed navy line: route back to the door. Red line: the way the guest would go where the route is blocked. Red ring: the tightest point.")
    }
    Body("Red tint: floor where the guest does not fit, the clearance needed around walls, the table and the chairs. Dark chair: the guest's seat. Green chair: kept tucked in by the plan.")
    Body("Dashed red outline: where a chair sits without the plan.")
}

/** Life-size view: the room at 1:1 with the doorway in front of the viewer. */
@Composable
fun LifeSizeWindow(modifier: Modifier = Modifier) {
    val state = DinnerState
    val scene = state.scene()
    Column(modifier = modifier.fillMaxSize().background(Palette.white).padding(16.dp)) {
        Text("Stand in the room, life size", style = PicoTheme.typography.titleLarge)
        Body(
            "Seat " + state.seatId + ", " + state.moment.label.lowercase() + (if (state.showPlan) ", with the plan." else ", as it is.") +
                " A 3D view of the room drawn to scale, with the route " + cm1(state.guest.widthCm) + " cm wide, the width the guest needs.",
        )
        val boxes = scene.boxes(state.room, scale = 1.0, origin = state.room.entrance, routeWidthCm = state.guest.widthCm)
        BoxModelView(
            boxes = boxes,
            labels = chairLabels(scene, boxes),
            onBoxTap = { state.chooseSeat(it) },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            pitchDeg = 32.0,
        )
    }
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
            ChoiceButton(if (state.showPlan) "Showing the plan" else "Show the plan", state.showPlan) { state.setPlanShown(!state.showPlan) }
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
            if (c.ok) "open" else "blocked",
            if (b == null) "no plan" else if (b.ok) "open" else "blocked",
            m == state.moment,
        )
    }
}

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
        ChoiceButton(if (state.showPlan) "Showing the plan" else "Show the plan in the room", state.showPlan) { state.setPlanShown(!state.showPlan) }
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

/** Chair ids with the seat box drawn for each, so a tap on a chair can pick that seat. */
private fun chairLabels(scene: dev.johnk.makeroom.core.SceneSnapshot, boxes: List<dev.johnk.makeroom.core.Box3>): List<Pair<String, dev.johnk.makeroom.core.Box3>> =
    scene.chairs.mapNotNull { cp -> boxes.firstOrNull { it.id == cp.chair.id }?.let { cp.chair.id to it } }
