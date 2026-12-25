package dev.johnk.makeroom.core

/**
 * Picks the chair whose centre is nearest to a tap on the flat map, if the tap is within
 * [reach] of the gap between neighbouring chair centres. Used when the chair itself is
 * covered by the blocked area or the measurement callout.
 */
fun chairNearCentre(
    tapX: Double,
    tapY: Double,
    centres: Map<String, Pair<Double, Double>>,
    reach: Double = 0.42,
): String? {
    if (centres.size < 2) return null
    val ids = centres.keys.toList()
    var gap = Double.MAX_VALUE
    for (i in ids.indices) for (j in i + 1 until ids.size) {
        val a = centres.getValue(ids[i])
        val b = centres.getValue(ids[j])
        gap = minOf(gap, Math.hypot(a.first - b.first, a.second - b.second))
    }
    var best: String? = null
    var bestD = Double.MAX_VALUE
    for ((id, c) in centres) {
        val d = Math.hypot(c.first - tapX, c.second - tapY)
        if (d < bestD) {
            bestD = d
            best = id
        }
    }
    return if (bestD <= gap * reach) best else null
}

/** A rectangle in screen pixels. */
data class LabelBox(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    fun overlaps(o: LabelBox): Boolean = left < o.right && o.left < right && top < o.bottom && o.top < bottom
}

/**
 * Places the Door label so it does not sit under the measurement callout or a chair label.
 * It moves to the right of the callout, then the left, then below, and steps down past chair labels.
 */
fun placeDoorLabel(door: LabelBox, callout: LabelBox?, others: List<LabelBox>, width: Double, height: Double, gap: Double = 8.0): LabelBox {
    val w = door.right - door.left
    val h = door.bottom - door.top
    fun at(cx: Double, cy: Double) = LabelBox(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
    var cx = (door.left + door.right) / 2
    var cy = (door.top + door.bottom) / 2
    var b = door
    if (callout != null && b.overlaps(callout)) {
        val rightX = callout.right + gap + w / 2
        val leftX = callout.left - gap - w / 2
        when {
            rightX + w / 2 <= width - 2 -> cx = rightX
            leftX - w / 2 >= 2 -> cx = leftX
        }
        b = at(cx, cy)
        if (b.overlaps(callout)) {
            val ny = callout.bottom + 4 + h / 2
            if (ny + h / 2 <= height - 2) {
                cy = ny
                b = at(cx, cy)
            }
        }
    }
    var tries = 0
    while (others.any { b.overlaps(it) } && tries < 3 && b.bottom + h + 4 <= height - 2) {
        cy += h + 4
        b = at(cx, cy)
        tries++
    }
    return b
}
