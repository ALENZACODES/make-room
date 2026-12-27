package dev.johnk.makeroom.core

/**
 * The button actions that reach each capture frame, in order.
 * Used only by the debug capture hook. Each step is the same action a button or gesture runs.
 */
object CaptureFrames {
    val frames: List<String> = listOf("01", "02", "03", "04", "05", "06", "07", "08")
    val spatialFrames: List<String> = listOf("floor-blocked", "floor-open", "grab-a3")

    fun normalize(frame: String?): String? {
        val raw = frame?.trim() ?: return null
        if (raw in spatialFrames) return raw
        val id = if (raw.length == 1) "0" + raw else raw
        return if (id in frames) id else null
    }

    fun steps(frame: String): List<String> {
        val id = normalize(frame) ?: return emptyList()
        val start = listOf("reset")
        val applied = start + "apply"
        val bend = start + listOf("tuck:A3", "tuck:A2")
        val allThree = bend + "tuck:B3"
        return when (id) {
            "01" -> start
            "02" -> applied
            "03" -> applied + "undo"
            "04" -> bend
            "05" -> allThree + "preview"
            "06" -> allThree + "slide"
            "07" -> allThree + listOf("slide", "why")
            "08" -> allThree + listOf("slide", "why", "slide")
            "floor-blocked" -> start + "floor"
            "floor-open" -> allThree + listOf("slide", "floor")
            "grab-a3" -> allThree + listOf("grab:A3", "drag:A3:tuck:20")
            else -> emptyList()
        }
    }
}
