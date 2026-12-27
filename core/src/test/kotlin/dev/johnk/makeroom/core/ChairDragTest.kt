package dev.johnk.makeroom.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChairDragTest {
    private val room = SampleRooms.sixSeatDinner()
    private val chairA3 = room.chairs.first { it.id == "A3" }
    private val chairB3 = room.chairs.first { it.id == "B3" }

    @Test
    fun draggingA3TowardTableTucksItIn() {
        // A3 faces 180 (away = (0, -1)), so +y drags it toward the table.
        val res = resolveChairDrag(
            chair = chairA3,
            currentlyTucked = false,
            currentShiftCm = 0.0,
            dragFloorDxCm = 0.0,
            dragFloorDyCm = 25.0,
        )
        assertTrue(res.tucked)
        assertEquals(0.0, res.shiftCm, 0.01)
    }

    @Test
    fun draggingA3TowardDoorPullsItOut() {
        val res = resolveChairDrag(
            chair = chairA3,
            currentlyTucked = true,
            currentShiftCm = 0.0,
            dragFloorDxCm = 0.0,
            dragFloorDyCm = -25.0,
        )
        assertFalse(res.tucked)
    }

    @Test
    fun draggingA3LeftSlidesIt20CmAndSnaps() {
        // For facingDeg=180, side=(-1, 0), so dragging left (-x) produces positive shiftCm.
        val res = resolveChairDrag(
            chair = chairA3,
            currentlyTucked = true,
            currentShiftCm = 0.0,
            dragFloorDxCm = -19.0,
            dragFloorDyCm = 0.0,
        )
        assertTrue(res.tucked)
        assertEquals(20.0, res.shiftCm, 0.01)
    }

    @Test
    fun draggingB3TowardTableTucksItIn() {
        // B3 faces 0 (away = (0, +1)), so -y drags it toward the table.
        val res = resolveChairDrag(
            chair = chairB3,
            currentlyTucked = false,
            currentShiftCm = 0.0,
            dragFloorDxCm = 0.0,
            dragFloorDyCm = -25.0,
        )
        assertTrue(res.tucked)
    }

    @Test
    fun floorScaleDragMapsDirectlyToCentimetres() {
        // In 1:1 floor mode (pitch = 0, metersPerCm = 0.01), -0.20 m in X is -20 cm on the floor.
        val floor = spatialDeltaToFloorCm(
            dxMeters = -0.20,
            dyMeters = 0.0,
            dzMeters = -0.30,
            metersPerCm = 0.01,
            pitchDeg = 0.0,
        )
        assertEquals(-20.0, floor.x, 0.01)
        assertEquals(30.0, floor.y, 0.01)
    }

    @Test
    fun tabletopPitchMapsUpwardDragIntoRoom() {
        val floor = spatialDeltaToFloorCm(
            dxMeters = 0.0,
            dyMeters = 0.10,
            dzMeters = 0.0,
            metersPerCm = 0.002368,
            pitchDeg = 42.0,
        )
        assertTrue(floor.y > 20.0)
    }
}
