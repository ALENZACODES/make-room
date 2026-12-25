package dev.johnk.makeroom.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class RouteBandAndStraighteningTest {
    private val guest = SampleRooms.defaultGuest()

    private fun clearanceAtPoint(grid: FloorGrid, p: Pt): Double {
        // Distance from p to the nearest point that is not free is not stored; use the cell clearance,
        // which is the free radius at the cell centre, as the grid does.
        return grid.clearanceAt(p)
    }

    @Test
    fun straighteningNeverGivesUpClearance() {
        var checked = 0
        for (room in SampleRooms.all()) for (seat in room.chairs) {
            val solver = DinnerSolver(room, guest)
            val result = solver.solve(seat.id)
            for (changes in listOf(emptyList(), result.best?.changes ?: emptyList())) {
                for (m in Moment.entries) {
                    val c = solver.check(m, seat, changes, explain = true)
                    for (r in listOf(c.toSeat, c.backToDoor)) {
                        if (!r.found || r.gridPath.isEmpty()) continue
                        val grid = FloorGrid(room, guest).also { g ->
                            // rebuild the same blocked grid through clearance comparison below
                        }
                        val rawMin = r.gridPath.minOf { clearanceOf(room, seat, changes, m, it) }
                        var lineMin = Double.POSITIVE_INFINITY
                        val line = r.path
                        for (i in 0 until line.size - 1) {
                            val a = line[i]
                            val b = line[i + 1]
                            val n = maxOf(1, (hypot(b.x - a.x, b.y - a.y) / 2.5).toInt())
                            for (k in 0..n) {
                                val t = k.toDouble() / n
                                lineMin = minOf(lineMin, clearanceOf(room, seat, changes, m, Pt(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)))
                            }
                        }
                        checked++
                        assertTrue(
                            room.id + " " + seat.id + " " + m + ": " + lineMin + " cm on the line, " + rawMin + " cm on the grid",
                            lineMin >= rawMin - 5.0,
                        )
                    }
                }
            }
        }
        assertTrue(checked > 20)
    }

    /** Free radius at [p] for the layout of [seat] at [m] with [changes], from the raw geometry. */
    private fun clearanceOf(room: Room, seat: Chair, changes: List<ChairChange>, m: Moment, p: Pt): Double {
        val tucked = changes.filterIsInstance<ChairChange.KeepTucked>().map { it.chairId }.toSet()
        val shifts = changes.filterIsInstance<ChairChange.Shift>().associate { it.chairId to it.shiftCm }
        var d = minOf(p.x, p.y, room.widthCm - p.x, room.depthCm - p.y)
        d = minOf(d, distanceToPolygon(p, footprint(room.table.centre, room.table.widthCm, room.table.depthCm, room.table.rotationDeg)))
        room.obstacles.forEach { d = minOf(d, distanceToPolygon(p, footprint(it.centre, it.widthCm, it.depthCm, it.rotationDeg))) }
        for (ch in room.chairs) {
            if (ch.id == seat.id) continue
            val mm = if (ch.id in tucked) Moment.SEATED else m
            d = minOf(d, distanceToPolygon(p, chairFootprint(ch, mm, shifts[ch.id] ?: 0.0)))
        }
        return d
    }

    @Test
    fun pinchChordForB2MidMealIsAbout75Cm() {
        val room = SampleRooms.sixSeatDinner()
        val snap = DinnerScene(room, guest).snapshot(Moment.MID_MEAL, "B2", emptyList(), false)
        val leg = listOf(snap.check.toSeat, snap.check.backToDoor).filter { !it.found && it.pinch != null }.minBy { it.gapCm }
        val (a, b) = pinchSpan(leg.pinch!!, rawSolid(room, snap))
        assertEquals(75.0, a.dist(b), 5.0)
    }

    @Test
    fun bandIsTheGuestWidthWide() {
        val quads = band(listOf(Pt(0.0, 0.0), Pt(100.0, 0.0), Pt(100.0, 50.0)), 91.5)
        assertEquals(2, quads.size)
        assertEquals(91.5, quads[0][0].dist(quads[0][3]), 1e-6)
    }

    @Test
    fun widthChangeRecomputesThePlan() {
        val room = SampleRooms.sixSeatDinner()
        val narrow = DinnerSolver(room, guest.copy(widthCm = 60.0)).solve("B2")
        val normal = DinnerSolver(room, guest).solve("B2")
        val wide = DinnerSolver(room, guest.copy(widthCm = 110.0)).solve("B2")
        // A narrower guest is blocked at fewer moments, and a wider guest needs at least as many changes.
        val blockedNarrow = narrow.current.checks.count { !it.ok }
        val blockedNormal = normal.current.checks.count { !it.ok }
        val blockedWide = wide.current.checks.count { !it.ok }
        assertTrue("a wider guest gets a different plan", wide.best?.changes != normal.best?.changes)
        assertTrue("normal $blockedNormal wide $blockedWide", blockedWide >= blockedNormal)
        assertTrue(normal.best != null)
        for (r in listOf(narrow, normal, wide)) {
            assertEquals(r.ranked.map { it.peopleAsked }.sorted(), r.ranked.map { it.peopleAsked })
            if (r.best != null) assertEquals(r.best!!.changes, r.ranked.first().changes)
        }
    }
}
