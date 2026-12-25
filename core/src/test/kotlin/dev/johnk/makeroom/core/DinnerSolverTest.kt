package dev.johnk.makeroom.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DinnerSolverTest {
    private val room = SampleRooms.sixSeatDinner()
    private val guest = SampleRooms.defaultGuest()

    @Test
    fun arrivalRouteIsOpenBeforeChairsArePulledOut() {
        val solver = DinnerSolver(room, guest)
        val seat = room.chairs.first { it.id == "A2" }
        assertTrue(solver.check(Moment.ARRIVAL, seat, emptyList()).ok)
    }

    @Test
    fun pulledOutChairsBlockAnEndSeatMidMeal() {
        val solver = DinnerSolver(room, guest)
        val seat = room.chairs.first { it.id == "A1" }
        assertTrue(solver.check(Moment.ARRIVAL, seat, emptyList()).ok)
        assertFalse(solver.check(Moment.MID_MEAL, seat, emptyList()).ok)
    }

    @Test
    fun solverFindsAPlanForTheFarMiddleSeat() {
        val result = DinnerSolver(room, guest).solve("B2")
        assertFalse(result.current.works)
        assertNotNull(result.best)
        assertTrue(result.best!!.works)
    }

    @Test
    fun arrivalIsOpenForEverySeat() {
        val solver = DinnerSolver(room, guest)
        for (seat in room.chairs) assertTrue(seat.id, solver.check(Moment.ARRIVAL, seat, emptyList()).ok)
    }

    @Test
    fun planNeverAsksTheGuestToMove() {
        for (seat in room.chairs) {
            val best = DinnerSolver(room, guest).solve(seat.id).best ?: continue
            assertFalse(best.changes.any { it.chairId == seat.id })
        }
    }

    @Test
    fun sameInputGivesSamePlan() {
        val a = DinnerSolver(room, guest).solve("B2").best
        val b = DinnerSolver(room, guest).solve("B2").best
        assertEquals(a?.changes, b?.changes)
    }

    @Test
    fun printSampleResults() {
        for (seat in room.chairs) {
            val r = DinnerSolver(room, guest).solve(seat.id)
            val blocked = r.current.checks.filter { !it.ok }.map { it.moment.label }
            println("seat ${seat.id}: current works=${r.current.works} blocked=$blocked best=${r.best?.changes} peopleAsked=${r.best?.peopleAsked} tried=${r.plansTried}")
        }
    }
}
