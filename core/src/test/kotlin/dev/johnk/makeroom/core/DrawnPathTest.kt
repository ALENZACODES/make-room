package dev.johnk.makeroom.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ceil
import kotlin.math.floor

class DrawnPathTest {
    private fun crossesBlocked(path: List<Pt>, blocked: Set<Pair<Int, Int>>, cell: Double): Boolean {
        for (i in 0 until path.size - 1) {
            val a = path[i]
            val b = path[i + 1]
            val steps = maxOf(1, ceil(a.dist(b) / (cell / 4)).toInt())
            for (s in 0..steps) {
                val t = s.toDouble() / steps
                val x = a.x + (b.x - a.x) * t
                val y = a.y + (b.y - a.y) * t
                if ((floor(x / cell).toInt() to floor(y / cell).toInt()) in blocked) return true
            }
        }
        return false
    }

    @Test
    fun drawnPolylineNeverCrossesBlockedCellsOnAnOpenRoute() {
        val guest = SampleRooms.defaultGuest()
        var openRoutes = 0
        for (room in listOf(SampleRooms.sixSeatDinner(), SampleRooms.fourSeatSideboard())) {
            val scene = DinnerScene(room, guest)
            for (chair in room.chairs) for (m in Moment.values()) for (plan in listOf(false, true)) {
                val changes = if (plan) DinnerSolver(room, guest).solve(chair.id).best?.changes ?: emptyList() else emptyList()
                val s = scene.snapshot(m, chair.id, changes, plan)
                if (!s.check.ok) continue
                val blocked = s.blockedCells.toSet()
                for (leg in listOf(s.check.toSeat, s.check.backToDoor)) {
                    if (!leg.found) continue
                    openRoutes++
                    assertFalse(chair.id + " " + m, crossesBlocked(drawnPath(leg, blocked, s.cellCm), blocked, s.cellCm))
                }
            }
        }
        assertTrue(openRoutes > 10)
    }

    @Test
    fun blockedCornerBesideB3FollowsTheGridPath() {
        val room = SampleRooms.sixSeatDinner()
        val s = DinnerScene(room, SampleRooms.defaultGuest()).snapshot(Moment.MID_MEAL, "B2", emptyList(), false)
        assertFalse(s.check.ok)
        val blocked = s.blockedCells.toSet()
        val leg = s.check.toSeat
        assertTrue(crossesBlocked(leg.path, blocked, s.cellCm))
        val drawn = drawnPath(leg, blocked, s.cellCm)
        // The corner beside B3 no longer cuts across the blocked floor.
        val corner = drawn.filter { it.x > 340 && it.y > 350 }
        assertTrue(corner.size > 2)
        assertFalse(crossesBlocked(corner, blocked, s.cellCm))
        assertEquals(leg.path.first(), drawn.first())
        assertEquals(leg.path.last(), drawn.last())
    }
}
