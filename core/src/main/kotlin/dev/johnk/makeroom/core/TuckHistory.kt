package dev.johnk.makeroom.core

/**
 * Steps back through hand tucks and chair drags one change at a time.
 * Each entry keeps the tucked set, whether the plan was shown, the A3 slide,
 * and any per-chair sideways shifts.
 */
class TuckHistory {
    data class Entry(
        val tucked: Set<String>,
        val planShown: Boolean,
        val slideCm: Double,
        val shifts: Map<String, Double> = emptyMap(),
    )

    private val entries = mutableListOf<Entry>()

    val canUndo: Boolean get() = entries.isNotEmpty()

    val size: Int get() = entries.size

    fun remember(
        tucked: Set<String>,
        planShown: Boolean,
        slideCm: Double = 0.0,
        shifts: Map<String, Double> = emptyMap(),
    ) {
        entries.add(Entry(tucked.toSet(), planShown, slideCm, shifts.toMap()))
        if (entries.size > 40) entries.removeAt(0)
    }

    fun undo(): Triple<Set<String>, Boolean, Double>? {
        val e = undoEntry() ?: return null
        return Triple(e.tucked, e.planShown, e.slideCm)
    }

    fun undoEntry(): Entry? = if (entries.isEmpty()) null else entries.removeAt(entries.size - 1)

    /** Whether the explanation of the three-chair plan is open. Opening it does not change the undo steps. */
    var whyShown: Boolean = false
        private set

    fun setWhyShown(open: Boolean) {
        whyShown = open
    }

    fun clear() {
        entries.clear()
        whyShown = false
    }

    override fun toString(): String = entries.toString()
}
