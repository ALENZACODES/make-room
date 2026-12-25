package dev.johnk.makeroom.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class BlockedRouteAndModelTest {
    private val guest = SampleRooms.defaultGuest()

    @Test
    fun blockedSeatMidMealGetsTheWayTheGuestWouldGoAndTheTightestPoint() {
        val room = SampleRooms.sixSeatDinner()
        val snap = DinnerScene(room, guest).snapshot(Moment.MID_MEAL, "B2", emptyList(), false)
        assertFalse(snap.check.ok)
        val to = snap.check.toSeat
        assertFalse(to.found)
        assertTrue(to.path.size > 2)
        assertNotNull(to.pinch)
        // The gap behind pulled-out chair A2 is 75 cm, against the 91.5 cm the guest needs.
        assertEquals(75.0, to.gapCm, 0.01)
        assertTrue(to.gapCm < guest.widthCm)
    }

    @Test
    fun everyBlockedSeatInEverySampleRoomHasADrawnBlockedRoute() {
        for (room in SampleRooms.all()) {
            for (seat in room.chairs) {
                for (m in Moment.entries) {
                    val snap = DinnerScene(room, guest).snapshot(m, seat.id, emptyList(), false)
                    if (!snap.check.ok) {
                        val blocked = listOf(snap.check.toSeat, snap.check.backToDoor).filter { !it.found }
                        assertTrue(room.id + " " + seat.id + " " + m, blocked.isNotEmpty())
                        for (r in blocked) {
                            assertTrue(room.id + " " + seat.id + " " + m, r.path.size >= 2)
                            assertNotNull(r.pinch)
                        }
                    }
                }
            }
        }
    }

    @Test
    fun openRouteHasNoPinch() {
        val room = SampleRooms.sixSeatDinner()
        val snap = DinnerScene(room, guest).snapshot(Moment.ARRIVAL, "B2", emptyList(), false)
        assertTrue(snap.check.ok)
        assertNull(snap.check.toSeat.pinch)
    }

    @Test
    fun planSearchResultDoesNotDependOnDrawing() {
        val room = SampleRooms.sixSeatDinner()
        val solver = DinnerSolver(room, guest)
        val seat = room.chairs.first { it.id == "B2" }
        assertEquals(solver.check(Moment.MID_MEAL, seat, emptyList()).ok, solver.check(Moment.MID_MEAL, seat, emptyList(), explain = true).ok)
        assertEquals(0, solver.check(Moment.MID_MEAL, seat, emptyList()).toSeat.path.size)
    }

    @Test
    fun arrivalAndSeatedAgreeAndMidMealAndReturnAgree() {
        for (room in SampleRooms.all()) {
            val solver = DinnerSolver(room, guest)
            for (seat in room.chairs) {
                assertEquals(solver.check(Moment.ARRIVAL, seat, emptyList()).ok, solver.check(Moment.SEATED, seat, emptyList()).ok)
                assertEquals(solver.check(Moment.MID_MEAL, seat, emptyList()).ok, solver.check(Moment.RETURN, seat, emptyList()).ok)
                assertEquals(Moment.SEATED, solver.check(Moment.SEATED, seat, emptyList()).moment)
                assertEquals(Moment.RETURN, solver.check(Moment.RETURN, seat, emptyList()).moment)
            }
        }
    }

    @Test
    fun tabletopModelIsOneTenthAndCentred() {
        val room = SampleRooms.sixSeatDinner()
        val boxes = DinnerScene(room, guest).snapshot(Moment.SEATED, "B2", emptyList(), false).boxes(room)
        val floor = boxes.first { it.id == "floor" }
        assertEquals(0.48, floor.sx, 1e-9)
        assertEquals(0.475, floor.sz, 1e-9)
        assertEquals(0.0, floor.cx, 1e-9)
        assertEquals(0.0, floor.cz, 1e-9)
        // The floor top is at y = 0.
        assertEquals(0.0, floor.cy + floor.sy / 2, 1e-9)
        val table = boxes.first { it.id == "table" }
        assertEquals(0.075, table.cy + table.sy / 2, 1e-9)
        for (id in listOf("A1", "A2", "A3", "B1", "B2", "B3")) {
            assertTrue(id, boxes.any { it.id == id })
            assertTrue(id, boxes.any { it.id == id + "-back" })
        }
        assertEquals(BoxKind.GUEST_SEAT, boxes.first { it.id == "B2" }.kind)
    }

    @Test
    fun chairsSlideOutBetweenSeatedAndMidMeal() {
        val room = SampleRooms.sixSeatDinner()
        val scene = DinnerScene(room, guest)
        val seated = scene.snapshot(Moment.SEATED, "B2", emptyList(), false).boxes(room).first { it.id == "A2" }
        val mid = scene.snapshot(Moment.MID_MEAL, "B2", emptyList(), false).boxes(room).first { it.id == "A2" }
        // A chairs face the door wall, so pulling out moves them toward the door, which is +z in the model.
        assertEquals(0.04, mid.cz - seated.cz, 1e-9)
    }

    @Test
    fun planKeepsChairsTuckedInTheModel() {
        val room = SampleRooms.sixSeatDinner()
        val best = DinnerSolver(room, guest).solve("B2").best!!
        val boxes = DinnerScene(room, guest).snapshot(Moment.MID_MEAL, "B2", best.changes, true).boxes(room)
        val tucked = best.changes.filterIsInstance<ChairChange.KeepTucked>().map { it.chairId }.toSet()
        assertEquals(tucked, boxes.filter { it.kind == BoxKind.KEPT_TUCKED && !it.id.contains("-") }.map { it.id }.toSet())
        assertTrue(boxes.any { it.kind == BoxKind.ROUTE })
        assertFalse(boxes.any { it.kind == BoxKind.BLOCKED_ROUTE })
    }

    @Test
    fun blockedModelDrawsTheRouteRedAndMarksThePinch() {
        val room = SampleRooms.sixSeatDinner()
        val boxes = DinnerScene(room, guest).snapshot(Moment.MID_MEAL, "B2", emptyList(), false).boxes(room)
        assertTrue(boxes.any { it.kind == BoxKind.BLOCKED_ROUTE })
        assertTrue(boxes.any { it.id == "pinch" })
    }

    @Test
    fun lifeSizeModelPutsTheDoorwayAtTheOrigin() {
        val room = SampleRooms.sixSeatDinner()
        val boxes = DinnerScene(room, guest).snapshot(Moment.MID_MEAL, "B2", emptyList(), false)
            .boxes(room, scale = 1.0, origin = room.entrance, routeWidthCm = guest.widthCm)
        val floor = boxes.first { it.id == "floor" }
        assertEquals(4.8, floor.sx, 1e-9)
        assertEquals(4.75, floor.sz, 1e-9)
        // Room centre is 182.5 cm behind the doorway (depth 475 cm, doorway at y 55 cm).
        assertEquals(0.0, floor.cx, 1e-9)
        assertEquals(-1.825, floor.cz, 1e-9)
        val tile = boxes.first { it.kind == BoxKind.BLOCKED_ROUTE }
        assertEquals(0.915, tile.sx, 1e-9)
        assertTrue(abs(floor.sy - 0.02) < 1e-9)
    }
}
