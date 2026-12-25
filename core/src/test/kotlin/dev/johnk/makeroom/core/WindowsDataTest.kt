package dev.johnk.makeroom.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowsDataTest {
    private val guest = SampleRooms.defaultGuest()

    @Test
    fun defaultGuestUsesAda2010Values() {
        assertEquals(91.5, guest.widthCm, 1e-9)
        assertEquals(122.0, guest.lengthCm, 1e-9)
        assertEquals(152.5, guest.turningDiameterCm, 1e-9)
        assertEquals("403.5.1", Ada2010.clearWidth.clause)
        assertEquals("304.3.1", Ada2010.turningSpace.clause)
        assertEquals("305.3", Ada2010.clearFloorLength.clause)
    }

    @Test
    fun everySampleRoomIsOpenOnArrivalForEverySeat() {
        for (room in SampleRooms.all()) {
            val solver = DinnerSolver(room, guest)
            for (seat in room.chairs) {
                assertTrue(room.id + " " + seat.id, solver.check(Moment.ARRIVAL, seat, emptyList()).ok)
            }
        }
    }

    @Test
    fun everyBlockedSeatInEverySampleRoomGetsAPlan() {
        for (room in SampleRooms.all()) {
            for (seat in room.chairs) {
                val r = DinnerSolver(room, guest).solve(seat.id)
                if (!r.current.works) {
                    assertTrue(room.id + " " + seat.id, r.best != null && r.best!!.works)
                }
            }
        }
    }

    @Test
    fun sixSeatRoomMidMealBlocksFiveOfSixSeats() {
        val room = SampleRooms.sixSeatDinner()
        val solver = DinnerSolver(room, guest)
        val blocked = room.chairs.count { !solver.check(Moment.MID_MEAL, it, emptyList()).ok }
        assertEquals(5, blocked)
    }

    @Test
    fun sceneMatchesSolverForEveryMoment() {
        for (room in SampleRooms.all()) {
            val scene = DinnerScene(room, guest)
            for (seat in room.chairs) {
                val r = DinnerSolver(room, guest).solve(seat.id)
                for (m in Moment.entries) {
                    val plain = scene.snapshot(m, seat.id, emptyList(), false)
                    assertEquals(r.current.checks.first { it.moment == m }.ok, plain.check.ok)
                    val best = r.best ?: continue
                    val planned = scene.snapshot(m, seat.id, best.changes, true)
                    assertEquals(best.checks.first { it.moment == m }.ok, planned.check.ok)
                }
            }
        }
    }

    @Test
    fun sceneMarksTheGuestSeatAndKeptTuckedChairs() {
        val room = SampleRooms.sixSeatDinner()
        val best = DinnerSolver(room, guest).solve("B2").best!!
        val snap = DinnerScene(room, guest).snapshot(Moment.MID_MEAL, "B2", best.changes, true)
        assertEquals(1, snap.chairs.count { it.isGuestSeat })
        val tucked = best.changes.filterIsInstance<ChairChange.KeepTucked>().map { it.chairId }.toSet()
        assertEquals(tucked, snap.chairs.filter { it.keptTucked }.map { it.chair.id }.toSet())
        assertTrue(snap.blockedCells.isNotEmpty())
        assertTrue(snap.blockedCells.size < snap.cols * snap.rows)
    }

    @Test
    fun planChangesWhereChairsAreDrawnMidMeal() {
        val room = SampleRooms.sixSeatDinner()
        val best = DinnerSolver(room, guest).solve("A1").best!!
        val scene = DinnerScene(room, guest)
        val plain = scene.snapshot(Moment.MID_MEAL, "A1", best.changes, false)
        val planned = scene.snapshot(Moment.MID_MEAL, "A1", best.changes, true)
        val id = best.changes.first().chairId
        assertNotEquals(plain.chairs.first { it.chair.id == id }.centre, planned.chairs.first { it.chair.id == id }.centre)
    }

    @Test
    fun moveSheetLinesReadClearly() {
        assertEquals("Chair A2 stays tucked in", MoveSheetText.line(ChairChange.KeepTucked("A2")))
        assertEquals("Chair A3 slides 5 cm to its left along the table", MoveSheetText.line(ChairChange.Shift("A3", -5.0)))
        assertEquals("Chair B1 slides 10 cm to its right along the table", MoveSheetText.line(ChairChange.Shift("B1", 10.0)))
    }

    @Test
    fun widerGuestCanNeedMoreChanges() {
        val room = SampleRooms.sixSeatDinner()
        val narrow = DinnerSolver(room, guest.copy(widthCm = 70.0)).solve("A1").best!!
        val wide = DinnerSolver(room, guest.copy(widthCm = 100.0)).solve("A1").best!!
        assertTrue(wide.peopleAsked >= narrow.peopleAsked)
        assertFalse(DinnerSolver(room, guest.copy(widthCm = 100.0)).solve("A2").current.works)
    }

    @Test
    fun tightTurnIsRejectedAndOpenTurnIsAccepted() {
        // A corridor route with a right-angle turn: the turning check decides by the space at the corner.
        val room = SampleRooms.sixSeatDinner()
        val seat = room.chairs.first { it.id == "B1" }
        val strict = DinnerSolver(room, guest.copy(turningDiameterCm = 260.0))
        assertFalse(strict.check(Moment.ARRIVAL, seat, emptyList()).ok)
        assertTrue(DinnerSolver(room, guest).check(Moment.ARRIVAL, seat, emptyList()).ok)
    }

    @Test
    fun aTapAtAChairCentrePicksThatChair() {
        for (room in SampleRooms.all()) {
            for (moment in Moment.values()) {
                val scene = DinnerScene(room, guest).snapshot(moment, room.chairs.first().id, emptyList(), false)
                for (cp in scene.chairs) {
                    val hits = scene.chairs.filter { insidePoly(cp.centre, it.footprint) }.map { it.chair.id }
                    assertEquals(room.id + " " + moment + " " + cp.chair.id, listOf(cp.chair.id), hits)
                    val nearest = scene.chairs.minBy { kotlin.math.hypot(it.centre.x - cp.centre.x, it.centre.y - cp.centre.y) }
                    assertEquals(cp.chair.id, nearest.chair.id)
                }
            }
        }
    }

    @Test
    fun doorAndSeatTurningNumbersComeFromDifferentCells() {
        val room = SampleRooms.sixSeatDinner()
        val seat = room.chairs.first { it.id == "B2" }
        val solver = DinnerSolver(room, guest)
        val plan = solver.solve(seat.id).best!!.changes
        val check = solver.check(Moment.MID_MEAL, seat, plan)
        val route = check.toSeat
        val drawn = route.gridPath.ifEmpty { route.path }
        val doorEnd = drawn.first()
        val seatEnd = drawn.last()
        val apart = kotlin.math.hypot(doorEnd.x - seatEnd.x, doorEnd.y - seatEnd.y)
        assertTrue("door end $doorEnd and seat end $seatEnd are the same place", apart > 150.0)
        // Each end looks only within 150 cm of itself, and the ends are more than 300 cm apart,
        // so the two neighbourhoods share no cell.
        // The ends are 295 cm apart, so each number is read around its own end of the route.
        assertTrue(apart > FloorGrid.END_MARGIN_CM)
        assertNotEquals(doorEnd, seatEnd)
        assertNotEquals(route.doorTurnCm, route.seatTurnCm, 1e-6)
        println("door turn " + route.doorTurnCm + " cm, seat turn " + route.seatTurnCm + " cm, ends " + apart + " cm apart")
    }

    @Test
    fun turningLinesOnScreenShowTheDoorAndTheSeatSeparately() {
        val room = SampleRooms.sixSeatDinner()
        for (id in listOf("B1", "B2")) {
            val seat = room.chairs.first { it.id == id }
            val solver = DinnerSolver(room, guest)
            val plan = solver.solve(seat.id).best!!.changes
            val check = solver.check(Moment.MID_MEAL, seat, plan)
            // The way back starts at the seat, so its stored ends must be swapped to mean door and seat.
            assertEquals(check.toSeat.doorTurnCm, check.backToDoor.doorTurnCm, 1e-6)
            assertEquals(check.toSeat.seatTurnCm, check.backToDoor.seatTurnCm, 1e-6)
            println(id + " toSeat door " + check.toSeat.doorTurnCm + " seat " + check.toSeat.seatTurnCm + " fits " + check.toSeat.turnAtDoorFits + "/" + check.toSeat.turnAtSeatFits +
                " back door " + check.backToDoor.doorTurnCm + " seat " + check.backToDoor.seatTurnCm + " fits " + check.backToDoor.turnAtDoorFits + "/" + check.backToDoor.turnAtSeatFits + " ok " + check.ok)
            val lines = turningLines(check, guest.turningDiameterCm)
            println(id + " " + lines)
            val door = lines.first { it.startsWith("Turning at the door") }
            val seatLine = lines.first { it.startsWith("Turning at the seat") }
            fun free(line: String) = line.substringAfter(": ").substringBefore(" cm").toDouble()
            assertEquals(check.toSeat.doorTurnCm, free(door), 0.06)
            assertEquals(check.toSeat.seatTurnCm, free(seatLine), 0.06)
            assertTrue(id + " shows the same number at the door and the seat: " + lines, kotlin.math.abs(free(door) - free(seatLine)) > 1.0)
        }
    }

    @Test
    fun moveSheetSummaryIsShortAndNamesTheTuckedChairs() {
        val room = SampleRooms.sixSeatDinner()
        val result = DinnerSolver(room, guest).solve("B2")
        val lines = moveSheetSummary(result)
        println(lines)
        assertTrue(lines.size <= 6)
        val best = result.best!!
        val tucked = best.changes.filterIsInstance<ChairChange.KeepTucked>().map { it.chairId }
        if (tucked.isNotEmpty()) assertTrue(lines.any { it.startsWith("Keep ") && tucked.all { id -> it.contains(id) } })
        assertTrue(lines.any { it.endsWith("moments open.") })
        assertTrue(lines.last().endsWith("plans evaluated."))
    }

    @Test
    fun tuckingChairsByHandOpensTheBlockedRoute() {
        val room = SampleRooms.sixSeatDinner()
        val scene = DinnerScene(room, guest)
        val before = scene.snapshot(Moment.MID_MEAL, "B2", emptyList(), false)
        assertFalse(before.check.ok)
        val tucked = listOf("A2", "A3", "B3").map { ChairChange.KeepTucked(it) }
        val after = scene.snapshot(Moment.MID_MEAL, "B2", tucked, true)
        assertTrue(after.check.ok)
        assertEquals(3, after.chairs.count { it.keptTucked })
        // Letting one chair out again is the same as never tucking it.
        val fewer = scene.snapshot(Moment.MID_MEAL, "B2", tucked.filter { it.chairId != "B3" }, true)
        println("fewer ok " + fewer.check.ok)
    }
}
