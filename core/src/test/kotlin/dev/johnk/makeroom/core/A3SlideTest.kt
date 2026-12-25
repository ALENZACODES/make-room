package dev.johnk.makeroom.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class A3SlideTest {
    @Test
    fun slidingA3TwentyCmClearsTheDoorTurnAfterThreeTucks() {
        val room = SampleRooms.all().first()
        val guest = SampleRooms.defaultGuest()
        val scene = DinnerScene(room, guest)
        val tucks = listOf("A2", "A3", "B3").map { ChairChange.KeepTucked(it) }
        val before = Moment.entries.map { scene.snapshot(it, "B2", tucks, true) }
        val doorBefore = before.minOf { minOf(it.check.toSeat.doorTurnCm, it.check.backToDoor.doorTurnCm) }
        assertTrue(before.all { it.check.ok })
        assertTrue(doorBefore < guest.turningDiameterCm)

        val slid = tucks + ChairChange.Shift("A3", 20.0)
        val after = Moment.entries.map { scene.snapshot(it, "B2", slid, true) }
        val doorAfter = after.minOf { minOf(it.check.toSeat.doorTurnCm, it.check.backToDoor.doorTurnCm) }
        assertTrue(after.all { it.check.ok })
        assertEquals(4, after.count { it.check.ok })
        assertTrue("door " + doorAfter, doorAfter + 0.05 >= guest.turningDiameterCm)
        assertEquals(163.5, Math.round(doorAfter * 10) / 10.0, 0.15)

        val verdict = accessVerdict(
            routeOpenMoments = 4,
            momentCount = 4,
            currentRouteOpen = true,
            doorFreeCm = doorAfter,
            turnNeedCm = guest.turningDiameterCm,
            movesApplied = 3,
            movesTotal = 3,
        )
        assertFalse(verdict.turningShort)
        assertTrue(verdict.turning.contains("fits"))
        assertEquals("Overall · path open · door turn fits", verdict.overall)
    }
}
