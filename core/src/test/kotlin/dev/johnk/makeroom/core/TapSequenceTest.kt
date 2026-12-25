package dev.johnk.makeroom.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TapSequenceTest {
    @Test
    fun sequenceA2ThenA3ThenB3TucksAllThree() {
        val taps = TapSequence()
        var tucked = emptySet<String>()
        for ((stamp, id) in listOf("1" to "A2", "2" to "A3", "3" to "B3")) {
            assertTrue(taps.accept(stamp))
            tucked = taps.toggle(tucked, id, "B2")
        }
        assertEquals(setOf("A2", "A3", "B3"), tucked)
    }

    @Test
    fun repeatedGestureIsRejected() {
        val taps = TapSequence()
        assertTrue(taps.accept("same"))
        assertFalse(taps.accept("same"))
        assertTrue(taps.accept("next"))
    }

    @Test
    fun guestSeatStaysPut() {
        val taps = TapSequence()
        assertEquals(emptySet<String>(), taps.toggle(emptySet(), "B2", "B2"))
    }
}
