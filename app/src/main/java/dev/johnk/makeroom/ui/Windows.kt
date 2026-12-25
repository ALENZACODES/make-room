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
                    row.forEach { m -> ChoiceButton(m.label, m == state.moment) { state.chooseMoment(m) } }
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
            if (LIFE_SIZE_READY) {
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceButton("Stand in the room", state.view == RoomView.LIFE_SIZE) { state.chooseView(RoomView.LIFE_SIZE) }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("Timeline") { navigator.openWindowContainer(TIMELINE_WINDOW) }
                ActionButton("Move Sheet") { navigator.openWindowContainer(MOVE_SHEET_WINDOW) }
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
        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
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
            Box(Modifier.align(Alignment.TopCenter).padding(12.dp).width(420.dp)) { Intro() }
        }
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
