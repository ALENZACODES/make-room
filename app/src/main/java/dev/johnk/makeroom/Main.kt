package dev.johnk.makeroom

import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultWindowContainer
import com.pico.spatial.ui.foundation.dsl.Form
import com.pico.spatial.ui.foundation.dsl.Placement
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.WindowContainer
import dev.johnk.makeroom.ui.LIFE_SIZE_WINDOW
import dev.johnk.makeroom.ui.LifeSizeWindow
import dev.johnk.makeroom.ui.MOVE_SHEET_WINDOW
import dev.johnk.makeroom.ui.MoveSheetWindow
import dev.johnk.makeroom.ui.RoomWindow
import dev.johnk.makeroom.ui.TIMELINE_WINDOW
import dev.johnk.makeroom.ui.TimelineWindow

/**
 * Three windows: the Room in the middle, the Timeline to its left and the Move Sheet to its right.
 * The Timeline and Move Sheet open beside the Room, and a life-size view opens above it.
 */
fun mainApp(scope: SpatialAppScope) =
    with(scope) {
        DefaultWindowContainer {
            PicoTheme {
                RoomWindow(Modifier.windowConstraints(minWidth = 1280.dp, minHeight = 800.dp))
            }
        }
        WindowContainer(
            id = TIMELINE_WINDOW,
            form = Form.Planar,
            properties = {
                placement = { context: com.pico.spatial.ui.foundation.dsl.PlacementContext ->
                    val room = context.containers.firstOrNull()
                    if (room != null) Placement.left(room) else Placement.none()
                }
            },
        ) {
            PicoTheme {
                TimelineWindow(Modifier.windowConstraints(minWidth = 600.dp, minHeight = 560.dp))
            }
        }
        WindowContainer(
            id = MOVE_SHEET_WINDOW,
            form = Form.Planar,
            properties = {
                placement = { context: com.pico.spatial.ui.foundation.dsl.PlacementContext ->
                    val room = context.containers.firstOrNull()
                    if (room != null) Placement.right(room) else Placement.none()
                }
            },
        ) {
            PicoTheme {
                MoveSheetWindow(Modifier.windowConstraints(minWidth = 600.dp, minHeight = 800.dp))
            }
        }
        WindowContainer(
        id = LIFE_SIZE_WINDOW,
        form = Form.Planar,
        properties = {
            placement = { context: com.pico.spatial.ui.foundation.dsl.PlacementContext ->
                val room = context.containers.firstOrNull()
                if (room != null) Placement.top(room) else Placement.none()
            }
        },
    ) {
        PicoTheme {
            LifeSizeWindow(Modifier.windowConstraints(minWidth = 1280.dp, minHeight = 800.dp))
        }
    }
}
