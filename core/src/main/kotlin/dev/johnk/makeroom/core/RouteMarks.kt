package dev.johnk.makeroom.core

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

operator fun Pt.plus(o: Pt) = Pt(x + o.x, y + o.y)
operator fun Pt.minus(o: Pt) = Pt(x - o.x, y - o.y)
operator fun Pt.times(k: Double) = Pt(x * k, y * k)
fun Pt.dist(o: Pt) = hypot(x - o.x, y - o.y)

/** The guest's width as floor quads along the route. Discs at the vertices join the quads at corners. */
fun band(route: List<Pt>, widthCm: Double): List<List<Pt>> =
    route.zipWithNext { a, b ->
        if (a.dist(b) < 1e-9) return@zipWithNext emptyList()
        val n = Pt(a.y - b.y, b.x - a.x) * (widthCm / 2 / a.dist(b))
        listOf(a + n, b + n, b - n, a - n)
    }.filter { it.isNotEmpty() }

/**
 * The two surfaces that make the pinch: the shortest free chord through [p]. [solid] is true inside
 * the raw furniture and walls, and outside the room.
 */
fun pinchSpan(p: Pt, solid: (Pt) -> Boolean, stepCm: Double = 1.0): Pair<Pt, Pt> =
    (0 until 180 step 5).map { deg ->
        val r = Math.toRadians(deg.toDouble())
        val d = Pt(cos(r), sin(r)) * stepCm
        fun reach(dir: Pt): Pt {
            var q = p
            var n = 0
            while (!solid(q + dir) && n < 2000) { q += dir; n++ }
            return q + dir
        }
        reach(d) to reach(d * -1.0)
    }.minBy { (a, b) -> a.dist(b) }

/** True inside the raw table, furniture and chairs of [scene], or outside the room. Walls are the room edge. */
fun rawSolid(room: Room, scene: SceneSnapshot): (Pt) -> Boolean {
    val polys = mutableListOf<List<Pt>>()
    polys.add(footprint(room.table.centre, room.table.widthCm, room.table.depthCm, room.table.rotationDeg))
    room.obstacles.forEach { polys.add(footprint(it.centre, it.widthCm, it.depthCm, it.rotationDeg)) }
    scene.chairs.filter { !it.isGuestSeat }.forEach { polys.add(it.footprint) }
    return { p ->
        p.x < 0 || p.y < 0 || p.x > room.widthCm || p.y > room.depthCm || polys.any { insidePoly(p, it) }
    }
}

internal fun insidePoly(p: Pt, poly: List<Pt>): Boolean {
    var inside = false
    var j = poly.size - 1
    for (i in poly.indices) {
        val a = poly[i]
        val b = poly[j]
        if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) inside = !inside
        j = i
    }
    return inside
}

/** Distance from [p] to the raw furniture, chairs and walls. */
fun rawClearance(room: Room, scene: SceneSnapshot, p: Pt): Double {
    if (p.x < 0 || p.y < 0 || p.x > room.widthCm || p.y > room.depthCm) return 0.0
    var d = minOf(p.x, p.y, room.widthCm - p.x, room.depthCm - p.y)
    val polys = mutableListOf<List<Pt>>()
    polys.add(footprint(room.table.centre, room.table.widthCm, room.table.depthCm, room.table.rotationDeg))
    room.obstacles.forEach { polys.add(footprint(it.centre, it.widthCm, it.depthCm, it.rotationDeg)) }
    scene.chairs.filter { !it.isGuestSeat }.forEach { polys.add(it.footprint) }
    for (poly in polys) d = minOf(d, distanceToPolygon(p, poly))
    return d
}
