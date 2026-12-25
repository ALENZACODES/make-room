package dev.johnk.makeroom.core

import org.junit.Assert.assertTrue
import org.junit.Test

class SmoothRouteAndEndTurnTest {
    private val guest = SampleRooms.defaultGuest()

    @Test
    fun openRoutesAreDrawnWithFewStraightStretches() {
        for (room in SampleRooms.all()) {
            for (seat in room.chairs) {
                for (m in Moment.entries) {
                    val c = DinnerSolver(room, guest).check(m, seat, emptyList(), explain = true)
                    for (r in listOf(c.toSeat, c.backToDoor)) {
                        if (r.found) assertTrue(room.id + " " + seat.id + " " + m + " points " + r.path.size, r.path.size <= 16)
                    }
                }
            }
        }
    }

    @Test
    fun arrivalStaysOpenAndEndTurnsAreReportedSeparately() {
        val room = SampleRooms.sixSeatDinner()
        val solver = DinnerSolver(room, guest)
        for (seat in room.chairs) {
            val c = solver.check(Moment.ARRIVAL, seat, emptyList())
            assertTrue(seat.id, c.ok)
        }
        // Seat A2 sits straight in from the door; within 150 cm of its stop there is no turning space.
        val a2 = solver.check(Moment.ARRIVAL, room.chairs.first { it.id == "A2" }, emptyList())
        assertTrue(!a2.toSeat.turnAtSeatFits || !a2.backToDoor.turnAtSeatFits)
    }
}
