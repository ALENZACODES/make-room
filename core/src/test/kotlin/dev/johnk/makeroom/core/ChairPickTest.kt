package dev.johnk.makeroom.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Test

class ChairPickTest {
    // Chair centres logged on the emulator flat map, six-seat dinner, seat B2.
    private val centres = mapOf(
        "A1" to (604.07 to 1015.70),
        "B1" to (604.07 to 269.96),
        "A2" to (848.0 to 1015.70),
        "B2" to (848.0 to 269.96),
        "A3" to (1091.93 to 1015.70),
        "B3" to (1091.93 to 269.96),
    )

    @Test
    fun tappingTheCentreOfEachChairPicksThatChair() {
        for ((id, c) in centres) {
            assertEquals(id, chairNearCentre(c.first, c.second, centres))
        }
    }

    @Test
    fun tappingTheMiddleOfTheTablePicksNoChair() {
        assertNull(chairNearCentre(848.0, 640.0, centres))
    }

    @Test
    fun doorLabelStaysClearOfTheCalloutAfterUndo() {
        // Frame r9-07: the callout sits over the doorway and covers "Door".
        val door = LabelBox(560.0, 900.0, 630.0, 940.0)
        val callout = LabelBox(400.0, 890.0, 790.0, 950.0)
        val placed = placeDoorLabel(door, callout, emptyList(), 1160.0, 1000.0)
        assertFalse(placed.overlaps(callout))
    }

    @Test
    fun doorLabelMovesBelowWhenNeitherSideFits() {
        val door = LabelBox(300.0, 500.0, 370.0, 540.0)
        val callout = LabelBox(10.0, 490.0, 660.0, 550.0)
        val placed = placeDoorLabel(door, callout, emptyList(), 680.0, 700.0)
        assertFalse(placed.overlaps(callout))
    }
}
