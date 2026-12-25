package dev.johnk.makeroom.core

import kotlin.math.abs

/**
 * A chair's picking footprint in full-size room centimetres.
 *
 * At MODEL_SCALE = 0.1, 38 cm becomes 38 mm
 * in the physical tabletop model.
 */
data class ChairHitZone(
    val id: String,
    val centre: Pt,
    val radiusCm: Double,
) {
    fun contains(point: Pt): Boolean {
        return abs(point.x - centre.x) <= radiusCm &&
            abs(point.y - centre.y) <= radiusCm
    }
}

const val CHAIR_HIT_RADIUS_CM = 38.0

/**
 * Calculate non-overlapping square picking footprints.
 *
 * Using the larger axis separation ensures that neighbouring
 * boxes are separated along at least one floor axis.
 */
fun SceneSnapshot.chairHitZones(): List<ChairHitZone> {
    return chairs.map { placement ->
        val centre = placement.centre
        val id = placement.chair.id

        var radius = CHAIR_HIT_RADIUS_CM

        for (other in chairs) {
            if (other.chair.id == id) continue

            val dx = abs(other.centre.x - centre.x)
            val dy = abs(other.centre.y - centre.y)

            val separation = maxOf(dx, dy)

            radius = minOf(
                radius,
                separation * 0.48,
            )
        }

        ChairHitZone(
            id = id,
            centre = centre,
            radiusCm = radius,
        )
    }
}

/**
 * Shared geometric hit test for the flat map and JVM tests.
 *
 * Native spatial picking uses collision boxes constructed
 * from these same footprints.
 */
fun chairHitAt(
    zones: List<ChairHitZone>,
    point: Pt,
): String? {
    return zones
        .filter { it.radiusCm > 0.0 && it.contains(point) }
        .minByOrNull {
            val dx = point.x - it.centre.x
            val dy = point.y - it.centre.y

            dx * dx + dy * dy
        }
        ?.id
}

/**
 * Resolve a hit on an entity or one of its descendants.
 * Generic so the lookup can also be tested without the SDK.
 */
fun <T : Any> resolveChairHit(
    hit: T?,
    targets: Map<T, String>,
    parentOf: (T) -> T?,
): String? {
    var current = hit

    while (current != null) {
        val node = current

        targets[node]?.let { return it }

        current = parentOf(node)
    }

    return null
}
