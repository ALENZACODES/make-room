package dev.johnk.makeroom

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.dsl.DefaultWindowContainer
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import dev.johnk.makeroom.core.DinnerSolver
import dev.johnk.makeroom.core.SampleRooms

fun mainApp(scope: SpatialAppScope) =
    with(scope) {
        DefaultWindowContainer {
            PicoTheme {
                RoomPanel(Modifier.windowConstraints(minWidth = 1280.dp, minHeight = 720.dp))
            }
        }
    }

/** First panel: runs the dinner solver on the sample room and lists what it finds for each seat. */
@Composable
fun RoomPanel(modifier: Modifier = Modifier) {
    val room = remember { SampleRooms.sixSeatDinner() }
    val guest = remember { SampleRooms.defaultGuest() }
    val results = remember { room.chairs.map { DinnerSolver(room, guest).solve(it.id) } }
    Column(modifier = modifier.padding(32.dp)) {
        Text("Make Room")
        Text("Same table. Same seat. Nobody has to get up.")
        for (r in results) {
            val blocked = r.current.checks.filter { !it.ok }.joinToString(", ") { it.moment.label }
            val best = r.best
            val plan =
                when {
                    r.current.works -> "clear at every moment"
                    best == null -> "no plan within the limits"
                    best.changes.isEmpty() -> "clear at every moment"
                    else -> best.changes.joinToString(", ") { it.toString() }
                }
            Text("Seat ${r.seatId}: " + (if (blocked.isEmpty()) "route open" else "route blocked at $blocked") + ". Plan: $plan")
        }
    }
}
