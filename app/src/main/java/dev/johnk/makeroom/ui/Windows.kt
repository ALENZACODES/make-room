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
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.SegmentSlider
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import dev.johnk.makeroom.core.Ada2010
import dev.johnk.makeroom.core.ChairChange
import dev.johnk.makeroom.core.Moment
import dev.johnk.makeroom.core.MoveSheetText
import kotlin.math.roundToInt

const val TIMELINE_WINDOW = "TimelineWindow"
const val MOVE_SHEET_WINDOW = "MoveSheetWindow"

private fun cm(v: Double): String = v.roundToInt().toString()

@Composable
private fun ActionButton(label: String, onClick: () -> Unit) {
    Button(onClick = onClick) { Text(label) }
}

/** Room window: the dining room from above, with the controls for room, seat and the other windows. */
@Composable
fun RoomWindow(modifier: Modifier = Modifier) {
    val state = DinnerState
    val navigator = LocalSpatialNavigator.current
    val scene = state.scene()
    Row(modifier = modifier.fillMaxSize().background(Palette.white).padding(24.dp)) {
        Column(modifier = Modifier.width(380.dp).fillMaxHeight().verticalScroll(rememberScrollState())) {
            Text("Make Room", style = PicoTheme.typography.titleLarge)
            Text("Same table. Same seat. Nobody has to get up.")
            Spacer(Modifier.height(16.dp))

            Text("Room", style = PicoTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.rooms.forEachIndexed { i, room ->
                    ActionButton(if (i == state.roomIndex) "[" + room.name + "]" else room.name) { state.chooseRoom(i) }
                }
            }
            Spacer(Modifier.height(12.dp))

            Text("Guest seat: " + state.seatId + ". Pinch a chair in the room or pick one here.", style = PicoTheme.typography.titleMedium)
            for (row in listOf("B", "A")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.room.chairs.filter { it.id.startsWith(row) }.forEach { chair ->
                        ActionButton(if (chair.id == state.seatId) "[" + chair.id + "]" else chair.id) { state.chooseSeat(chair.id) }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
            Spacer(Modifier.height(8.dp))

            Text("Moment: " + state.moment.label, style = PicoTheme.typography.titleMedium)
            Text(momentStatus(scene.check.ok, state.showPlan))
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton(if (state.showPlan) "Showing the plan" else "Show the plan") { state.setPlanShown(!state.showPlan) }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("Timeline") { navigator.openWindowContainer(TIMELINE_WINDOW) }
                ActionButton("Move Sheet") { navigator.openWindowContainer(MOVE_SHEET_WINDOW) }
            }
            Spacer(Modifier.height(16.dp))
            Legend()
        }
        Spacer(Modifier.width(16.dp))
        FloorPlan(
            room = state.room,
            scene = scene,
            showGhosts = state.showPlan,
            onSeatTap = { state.chooseSeat(it) },
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
    }
}

private fun momentStatus(ok: Boolean, withPlan: Boolean): String {
    val layout = if (withPlan) "With the plan" else "As it is"
    return if (ok) layout + ": the route to the seat and back is open." else layout + ": the route is blocked."
}

@Composable
private fun Legend() {
    Text("Navy line: route to the seat. Dashed line: route back to the door. Red line: route blocked.")
    Text("Red tint: floor the guest cannot reach. Dark chair: the guest's seat. Green chair: kept tucked in by the plan.")
    Text("Dashed red outline: where a chair sits without the plan.")
}

/** Timeline window: step through arrival, seated, mid-meal and return. */
@Composable
fun TimelineWindow(modifier: Modifier = Modifier) {
    val state = DinnerState
    val moments = Moment.entries
    Column(modifier = modifier.fillMaxSize().background(Palette.white).padding(24.dp).verticalScroll(rememberScrollState())) {
        Text("Timeline", style = PicoTheme.typography.titleLarge)
        Text("Seat " + state.seatId + " in the " + state.room.name.lowercase() + ".")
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionButton("Previous") { state.stepMoment(-1) }
            moments.forEach { m ->
                ActionButton(if (m == state.moment) "[" + m.label + "]" else m.label) { state.chooseMoment(m) }
            }
            ActionButton("Next") { state.stepMoment(1) }
        }
        Spacer(Modifier.height(12.dp))
        Text(momentNote(state.moment))
        Spacer(Modifier.height(12.dp))

        val current = state.result.current
        val best = state.result.best
        Text("Moment            As it is        With the plan", style = PicoTheme.typography.titleMedium)
        for (m in moments) {
            val c = current.checks.first { it.moment == m }
            val b = best?.checks?.first { it.moment == m }
            val mark = if (m == state.moment) "> " else "   "
            Text(mark + m.label.padEnd(16) + (if (c.ok) "open" else "blocked").padEnd(16) + (if (b == null) "no plan" else if (b.ok) "open" else "blocked"))
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton(if (state.showPlan) "Show the dinner as it is" else "Show the plan") { state.setPlanShown(!state.showPlan) }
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
    val result = state.result
    val best = result.best
    Column(modifier = modifier.fillMaxSize().background(Palette.white).padding(24.dp).verticalScroll(rememberScrollState())) {
        Text("Move Sheet", style = PicoTheme.typography.titleLarge)
        Text("Seat " + state.seatId + ", " + state.room.name.lowercase() + ".")
        Spacer(Modifier.height(12.dp))

        val before = MoveSheetText.blockedMoments(result.current)
        Text("Before: " + if (before.isEmpty()) "the route is open at all four moments." else "the route is blocked at " + before.joinToString(" and ") { it.label.lowercase() } + ".")
        Spacer(Modifier.height(8.dp))

        when {
            result.current.works -> {
                Text("Nothing needs to change. The guest can reach this seat, leave and come back at every moment.")
            }
            best == null -> {
                Text("No plan within the limits opens the route for this seat.")
            }
            else -> {
                Text("The plan", style = PicoTheme.typography.titleMedium)
                if (best.changes.isEmpty()) Text("No change needed.")
                best.changes.forEachIndexed { i, ch -> Text((i + 1).toString() + ". " + MoveSheetText.line(ch)) }
                Spacer(Modifier.height(8.dp))
                val asked = best.peopleAsked
                Text("People asked to keep a chair tucked in: " + asked + ". Nobody has to get up.")
                if (best.totalShiftCm > 0) Text("Total chair movement: " + cm(best.totalShiftCm) + " cm.")
                val after = MoveSheetText.blockedMoments(best)
                Text("After: " + if (after.isEmpty()) "the route is open at all four moments." else "still blocked at " + after.joinToString(" and ") { it.label.lowercase() } + ".")
                Text("Plans checked: " + result.plansTried + ".")
                if (best.changes.any { it is ChairChange.KeepTucked }) {
                    Text("Keeping a chair tucked in means that person does not pull it out during the meal.")
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (best != null && !result.current.works) {
            Text("Same table. Same seat. Nobody has to get up.", style = PicoTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton(if (state.showPlan) "Show the dinner as it is" else "Show the plan in the room") { state.setPlanShown(!state.showPlan) }
        }

        Spacer(Modifier.height(20.dp))
        GuestSizeEditor()
    }
}

@Composable
private fun GuestSizeEditor() {
    val state = DinnerState
    val g = state.guest
    Text("Guest space", style = PicoTheme.typography.titleMedium)
    Text("The guest is described only by the space they need. Change any value and the plan is worked out again.")
    Spacer(Modifier.height(6.dp))
    SizeRow("Width", g.widthCm, "cm, " + Ada2010.NAME + " " + Ada2010.clearWidth.clause) { d -> state.setGuest(widthCm = g.widthCm + d) }
    SizeRow("Length", g.lengthCm, "cm, " + Ada2010.NAME + " " + Ada2010.clearFloorLength.clause) { d -> state.setGuest(lengthCm = g.lengthCm + d) }
    SizeRow("Turning space", g.turningDiameterCm, "cm, " + Ada2010.NAME + " " + Ada2010.turningSpace.clause) { d -> state.setGuest(turningCm = g.turningDiameterCm + d) }
    Spacer(Modifier.height(6.dp))
    ActionButton("Reset to the standard values") { state.resetGuest() }
    Spacer(Modifier.height(6.dp))
    Text("Defaults: clear width 36 inches (915 mm) from 403.5.1, clear floor space 48 inches (1220 mm) long from 305.3, and turning space 60 inches (1525 mm) across from 304.3.1. Length is kept for reference and is not used in the route check yet.")
    Text("Source: " + Ada2010.URL)
}

@Composable
private fun SizeRow(label: String, value: Double, note: String, onStep: (Double) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label + ": " + (Math.round(value * 10) / 10.0) + " " + note, modifier = Modifier.width(520.dp))
        ActionButton("-5") { onStep(-5.0) }
        ActionButton("+5") { onStep(5.0) }
    }
    Spacer(Modifier.height(4.dp))
}
