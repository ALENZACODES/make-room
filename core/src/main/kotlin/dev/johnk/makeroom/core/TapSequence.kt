package dev.johnk.makeroom.core

/**
 * Applies one chair toggle per gesture.
 * A gesture whose stamp was already handled is ignored, so a repeated
 * delivery of the same input does not toggle a second chair.
 */
class TapSequence {
    private var lastStamp: String? = null

    fun accept(stamp: String): Boolean {
        if (stamp == lastStamp) return false
        lastStamp = stamp
        return true
    }

    fun toggle(current: Set<String>, id: String, seatId: String): Set<String> {
        if (id == seatId) return current
        return if (id in current) current - id else current + id
    }
}
