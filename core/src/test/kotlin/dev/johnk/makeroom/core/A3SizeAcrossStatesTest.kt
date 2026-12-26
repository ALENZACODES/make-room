package dev.johnk.makeroom.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A3 keeps the same size in every state: as it is, with the plan (tucked), after undo,
 * in the slide preview and after the slide. The name plate is a child of the chair,
 * so a chair that keeps its size also keeps its plate scale.
 */
class A3SizeAcrossStatesTest {
    private data class State(val name: String, val changes: List<ChairChange>, val withPlan: Boolean)

    private fun a3Parts(scene: DinnerScene, room: Room, s: State): Map<String, List<Double>> {
        val snap = scene.snapshot(Moment.MID_MEAL, "B2", s.changes, s.withPlan)
        val parts = snap.boxes(room, scale = 0.128).filter { it.id == "A3" || it.id.startsWith("A3-") }
        assertTrue(s.name + " draws A3", parts.any { it.id == "A3" })
        assertTrue(s.name + " draws the A3 backrest", parts.any { it.id == "A3-back" })
        return parts.associate { it.id to listOf(it.sx, it.sy, it.sz) }
    }

    @Test
    fun a3KeepsItsSizeThroughTuckUndoPreviewAndSlide() {
        val room = SampleRooms.all().first()
        val scene = DinnerScene(room, SampleRooms.defaultGuest())
        val tucks = listOf("A2", "A3", "B3").map { ChairChange.KeepTucked(it) }
        val states = listOf(
            State("as it is", emptyList(), false),
            State("tucked", tucks, true),
            State("undo", tucks, false),
            State("preview", tucks, true),
            State("slide", tucks + ChairChange.Shift("A3", 20.0), true),
        )
        val base = a3Parts(scene, room, states.first())
        for (s in states.drop(1)) {
            val parts = a3Parts(scene, room, s)
            assertEquals(s.name + " has the same A3 parts", base.keys, parts.keys)
            for ((id, size) in base) {
                val other = parts.getValue(id)
                for (i in 0..2) {
                    assertEquals(s.name + " " + id + " axis " + i, size[i], other[i], 1e-9)
                }
            }
        }
    }

    @Test
    fun a3MovesSidewaysWhenItSlidesButKeepsItsSize() {
        val room = SampleRooms.all().first()
        val scene = DinnerScene(room, SampleRooms.defaultGuest())
        val tucks = listOf("A2", "A3", "B3").map { ChairChange.KeepTucked(it) }
        fun seat(changes: List<ChairChange>) =
            scene.snapshot(Moment.MID_MEAL, "B2", changes, true).boxes(room, scale = 0.128).first { it.id == "A3" }
        val tucked = seat(tucks)
        val slid = seat(tucks + ChairChange.Shift("A3", 20.0))
        val movedCm = Math.hypot(slid.cx - tucked.cx, slid.cz - tucked.cz) / 0.128 * 100.0
        assertEquals(20.0, movedCm, 0.01)
        assertEquals(tucked.sx, slid.sx, 1e-9)
        assertEquals(tucked.sy, slid.sy, 1e-9)
        assertEquals(tucked.sz, slid.sz, 1e-9)
    }
}
