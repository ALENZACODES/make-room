package dev.johnk.makeroom.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CaptureFramesTest {
    @Test
    fun eachFrameUsesTheButtonActionsInOrder() {
        assertEquals(listOf("reset"), CaptureFrames.steps("01"))
        assertEquals(listOf("reset", "apply"), CaptureFrames.steps("02"))
        assertEquals(listOf("reset", "apply", "undo"), CaptureFrames.steps("03"))
        assertEquals(listOf("reset", "tuck:A3", "tuck:A2"), CaptureFrames.steps("04"))
        assertEquals(listOf("reset", "tuck:A3", "tuck:A2", "tuck:B3", "preview"), CaptureFrames.steps("05"))
        assertEquals(listOf("reset", "tuck:A3", "tuck:A2", "tuck:B3", "slide"), CaptureFrames.steps("06"))
        assertEquals(listOf("reset", "tuck:A3", "tuck:A2", "tuck:B3", "slide", "why"), CaptureFrames.steps("07"))
        assertEquals(listOf("reset", "tuck:A3", "tuck:A2", "tuck:B3", "slide", "why", "slide"), CaptureFrames.steps("08"))
        assertEquals("05", CaptureFrames.normalize("5"))
        assertNull(CaptureFrames.normalize("09"))
        assertEquals(emptyList<String>(), CaptureFrames.steps("nope"))
    }
}
