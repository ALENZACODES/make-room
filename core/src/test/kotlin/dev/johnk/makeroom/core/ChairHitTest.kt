package dev.johnk.makeroom.core

import dev.johnk.makeroom.core.ChairChange
import dev.johnk.makeroom.core.DinnerScene
import dev.johnk.makeroom.core.Moment
import dev.johnk.makeroom.core.Pt
import dev.johnk.makeroom.core.SampleRooms
import dev.johnk.makeroom.core.SceneSnapshot
import kotlin.math.abs
import org.junit.Test

class ChairHitTest {

    private val ids = listOf(
        "A1",
        "A2",
        "A3",
        "B1",
        "B2",
        "B3",
    )

    private val room = SampleRooms.all().first { room ->
        ids.none { id ->
            room.chairs.none { it.id == id }
        }
    }

    private val dinner = DinnerScene(
        room,
        SampleRooms.defaultGuest(),
    )

    private fun verifyLayout(
        snapshot: SceneSnapshot,
        expectedId: String,
    ) {
        val zones = snapshot.chairHitZones()

        val zone = zones.first {
            it.id == expectedId
        }

        val placement = snapshot.chairs.first {
            it.chair.id == expectedId
        }

        check(zone.centre == placement.centre) {
            "$expectedId has a stale picking centre"
        }

        check(zone.radiusCm > 0.0) {
            "$expectedId has an empty picking target"
        }

        check(
            zone.radiusCm <= CHAIR_HIT_RADIUS_CM,
        ) {
            "$expectedId exceeded the maximum hit radius"
        }

        val x = zone.centre.x
        val y = zone.centre.y
        val r = zone.radiusCm

        fun expectHit(
            dx: Double,
            dy: Double,
        ) {
            val point = Pt(
                x + dx,
                y + dy,
            )

            val actual = chairHitAt(
                zones,
                point,
            )

            check(actual == expectedId) {
                "Expected $expectedId at $point, got $actual"
            }
        }

        // Direct centre hit.
        expectHit(0.0, 0.0)

        // Controller and hand aiming tolerance.
        expectHit(r * 0.95, 0.0)
        expectHit(-r * 0.95, 0.0)
        expectHit(0.0, r * 0.95)
        expectHit(0.0, -r * 0.95)

        // Corners of the physical collision box.
        expectHit(r * 0.95, r * 0.95)
        expectHit(-r * 0.95, r * 0.95)
        expectHit(r * 0.95, -r * 0.95)
        expectHit(-r * 0.95, -r * 0.95)

        // Just outside the target.
        check(
            chairHitAt(
                zones,
                Pt(x + r * 1.01, y),
            ) == null,
        ) {
            "$expectedId accepted an outside hit"
        }

        // No picking box may overlap another chair's box.
        for (other in zones) {
            if (other.id == expectedId) continue

            val dx = abs(
                zone.centre.x - other.centre.x,
            )

            val dy = abs(
                zone.centre.y - other.centre.y,
            )

            val combinedRadius =
                zone.radiusCm + other.radiusCm

            check(
                dx > combinedRadius ||
                    dy > combinedRadius,
            ) {
                "$expectedId overlaps ${other.id}"
            }

            check(
                chairHitAt(
                    zones,
                    other.centre,
                ) == other.id,
            ) {
                "$expectedId intercepted ${other.id}"
            }
        }

        // Exercise the same ancestor lookup used by
        // Tabletop.chairFor without creating SDK entities.
        val targets = mutableMapOf<String, String>()

        targets["group"] = expectedId
        targets["seat"] = expectedId
        targets["back"] = expectedId
        targets["proxy"] = expectedId

        for (i in 0 until 4) {
            targets["leg$i"] = expectedId
        }

        for (
            part in listOf(
                "group",
                "seat",
                "back",
                "leg0",
                "leg1",
                "leg2",
                "leg3",
                "proxy",
            )
        ) {
            check(
                resolveChairHit(
                    hit = part,
                    targets = targets,
                    parentOf = { null },
                ) == expectedId,
            ) {
                "$expectedId failed direct lookup for $part"
            }
        }

        check(
            resolveChairHit(
                hit = "unregistered-child",
                targets = targets,
                parentOf = {
                    if (it == "unregistered-child") {
                        "group"
                    } else {
                        null
                    }
                },
            ) == expectedId,
        ) {
            "$expectedId failed parent lookup"
        }

        check(
            resolveChairHit(
                hit = "floor",
                targets = targets,
                parentOf = { null },
            ) == null,
        ) {
            "Floor incorrectly resolved to $expectedId"
        }

        check(
            resolveChairHit(
                hit = null,
                targets = targets,
                parentOf = { null },
            ) == null,
        ) {
            "Null hit incorrectly resolved to $expectedId"
        }
    }

    private fun verifyChair(id: String) {
        val otherGuest = if (id == "B2") {
            "A1"
        } else {
            "B2"
        }

        val original = dinner.snapshot(
            Moment.MID_MEAL,
            otherGuest,
            emptyList(),
            false,
        )

        verifyLayout(
            snapshot = original,
            expectedId = id,
        )

        val tucked = dinner.snapshot(
            Moment.MID_MEAL,
            otherGuest,
            listOf(
                ChairChange.KeepTucked(id),
            ),
            true,
        )

        verifyLayout(
            snapshot = tucked,
            expectedId = id,
        )

        // A chair must remain pickable when it is
        // the selected guest seat.
        val selected = dinner.snapshot(
            Moment.MID_MEAL,
            id,
            emptyList(),
            false,
        )

        verifyLayout(
            snapshot = selected,
            expectedId = id,
        )
    }

    @Test
    fun testA1() {
        verifyChair("A1")
    }

    @Test
    fun testA2() {
        verifyChair("A2")
    }

    @Test
    fun testA3() {
        verifyChair("A3")
    }

    @Test
    fun testB1() {
        verifyChair("B1")
    }

    @Test
    fun testB2() {
        verifyChair("B2")
    }

    @Test
    fun testB3() {
        verifyChair("B3")
    }

    @Test
    fun a3AndB3NearestChairWins() {
        val snapshot = dinner.snapshot(Moment.MID_MEAL, "B2", emptyList(), false)
        val zones = snapshot.chairHitZones()
        val a3 = zones.first { it.id == "A3" }.centre
        val b3 = zones.first { it.id == "B3" }.centre
        val nearA3 = Pt(a3.x, a3.y + (b3.y - a3.y) * 0.10)
        val nearB3 = Pt(b3.x, b3.y - (b3.y - a3.y) * 0.10)
        check(chairHitAt(zones, a3) == "A3")
        check(chairHitAt(zones, b3) == "B3")
        check(chairHitAt(zones, nearA3) == "A3") { "point nearer A3 picked " + chairHitAt(zones, nearA3) }
        check(chairHitAt(zones, nearB3) == "B3") { "point nearer B3 picked " + chairHitAt(zones, nearB3) }
    }
}
