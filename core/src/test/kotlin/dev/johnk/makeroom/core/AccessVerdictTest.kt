package dev.johnk.makeroom.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessVerdictTest {
    @Test
    fun threeTucksOpenThePathAndTheDoorTurnStaysShort() {
        val room = SampleRooms.all().first()
        val guest = SampleRooms.defaultGuest()
        val scene = DinnerScene(room, guest)
        val changes = listOf("A2", "A3", "B3").map { ChairChange.KeepTucked(it) }
        val open = Moment.entries.count { scene.snapshot(it, "B2", changes, true).check.ok }
        val mid = scene.snapshot(Moment.MID_MEAL, "B2", changes, true)
        val doorFree = minOf(mid.check.toSeat.doorTurnCm, mid.check.backToDoor.doorTurnCm)
        val verdict = accessVerdict(
            routeOpenMoments = open,
            momentCount = Moment.entries.size,
            currentRouteOpen = mid.check.ok,
            doorFreeCm = doorFree,
            turnNeedCm = guest.turningDiameterCm,
            movesApplied = 3,
            movesTotal = 3,
        )
        assertEquals(4, open)
        assertEquals("Route · open · 4/4 moments", verdict.route)
        assertTrue(verdict.turning, verdict.turning.startsWith("Turning clearance · advisory"))
        assertTrue(verdict.turning, verdict.turning.contains("13.5 cm short"))
        assertTrue(verdict.turningShort)
        assertEquals("Overall · path open · door turn still 13.5 cm short", verdict.overall)
        assertEquals("3 of 3 moves applied", verdict.moves)
        assertFalse(verdict.overall.contains("Route open"))
        assertFalse(verdict.overall.contains("clear"))
        assertFalse(verdict.turning.contains("fits"))
    }

    @Test
    fun aShortDoorTurnIsNeverCalledClear() {
        val verdict = accessVerdict(
            routeOpenMoments = 4,
            momentCount = 4,
            currentRouteOpen = true,
            doorFreeCm = 139.0,
            turnNeedCm = 152.5,
            movesApplied = 3,
            movesTotal = 3,
        )
        assertTrue(verdict.turningShort)
        assertFalse(verdict.overall.endsWith("fits"))
        assertTrue(verdict.overall.contains("still"))
        assertTrue(verdict.turning.contains("short"))
    }

    @Test
    fun aBlockedRouteStaysBlocked() {
        val verdict = accessVerdict(
            routeOpenMoments = 2,
            momentCount = 4,
            currentRouteOpen = false,
            doorFreeCm = 120.0,
            turnNeedCm = 152.5,
            movesApplied = 0,
            movesTotal = 3,
            routeShortCm = 16.5,
        )
        assertEquals("Route · blocked · 16.5 cm short", verdict.route)
        assertEquals("Overall · route blocked", verdict.overall)
        assertEquals(null, verdict.moves)
    }
}
