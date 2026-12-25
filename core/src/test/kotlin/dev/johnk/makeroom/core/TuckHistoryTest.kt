package dev.johnk.makeroom.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TuckHistoryTest {
    @Test
    fun laterUndoStepsBackThroughEachHandChange() {
        val h = TuckHistory()
        h.remember(emptySet(), false)
        h.remember(setOf("A2"), false)
        assertEquals(Triple(setOf("A2"), false, 0.0), h.undo())
        assertEquals(Triple(emptySet<String>(), false, 0.0), h.undo())
        assertFalse(h.canUndo)
        assertNull(h.undo())
    }

    @Test
    fun undoAfterShowingThePlanReturnsToTheHandChangesBeforeIt() {
        val h = TuckHistory()
        h.remember(setOf("A2", "A3"), false)
        assertEquals(Triple(setOf("A2", "A3"), false, 0.0), h.undo())
    }

    @Test
    fun undoAfterOpeningWhyThreeChairsRestoresTheLastTuck() {
        val h = TuckHistory()
        h.remember(emptySet(), false)
        h.remember(setOf("A2"), false)
        h.remember(setOf("A2", "A3"), false)
        h.setWhyShown(true)
        assertTrue(h.whyShown)
        assertTrue(h.canUndo)
        assertEquals(Triple(setOf("A2", "A3"), false, 0.0), h.undo())
        assertEquals(Triple(setOf("A2"), false, 0.0), h.undo())
        h.setWhyShown(false)
        assertEquals(Triple(emptySet<String>(), false, 0.0), h.undo())
        assertFalse(h.canUndo)
    }

    @Test
    fun undoAfterTheA3SlideRestoresTheThreeTucks() {
        val h = TuckHistory()
        h.remember(setOf("A2", "A3", "B3"), false, 0.0)
        assertEquals(Triple(setOf("A2", "A3", "B3"), false, 0.0), h.undo())
    }

    @Test
    fun guestSeatStaysPutWhenItIsMarkedTucked() {
        val room = SampleRooms.all().first()
        val scene = DinnerScene(room, SampleRooms.defaultGuest())
        val plain = scene.snapshot(Moment.MID_MEAL, "B2", emptyList(), false)
        val tapped = scene.snapshot(Moment.MID_MEAL, "B2", listOf(ChairChange.KeepTucked("B2")), true)
        val a = plain.chairs.first { it.chair.id == "B2" }
        val b = tapped.chairs.first { it.chair.id == "B2" }
        assertEquals(a.centre, b.centre)
        assertFalse(b.keptTucked)
    }

    @Test
    fun noPlanWithFewerThanThreeTucksOpensEveryMomentForB2() {
        val room = SampleRooms.all().first()
        val result = DinnerSolver(room, SampleRooms.defaultGuest()).solve("B2")
        val best = result.best!!
        assertEquals(3, best.peopleAsked)
        assertTrue(best.works)
        assertTrue(result.ranked.none { it.peopleAsked < 3 })
        val others = room.chairs.map { it.id }.filter { it != "B2" }
        val solver = DinnerSolver(room, SampleRooms.defaultGuest())
        val seat = room.chairs.first { it.id == "B2" }
        var checked = 0
        for (mask in 0 until (1 shl others.size)) {
            val ids = others.filterIndexed { i, _ -> (mask shr i) and 1 == 1 }
            if (ids.size >= 3) continue
            val changes = ids.map { ChairChange.KeepTucked(it) }
            assertFalse(ids.toString(), Moment.entries.all { solver.check(it, seat, changes).ok })
            checked++
        }
        assertEquals(16, checked)
    }
}
