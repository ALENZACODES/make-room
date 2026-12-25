package dev.johnk.makeroom.core

/**
 * Steps back through hand tucks one change at a time.
 * Each entry is the tucked set and whether the plan was shown before a change.
 */
class TuckHistory {
    private val entries = mutableListOf<Triple<Set<String>, Boolean, Double>>()

    val canUndo: Boolean get() = entries.isNotEmpty()

    val size: Int get() = entries.size

    fun remember(tucked: Set<String>, planShown: Boolean, slideCm: Double = 0.0) {
        entries.add(Triple(tucked.toSet(), planShown, slideCm))
        if (entries.size > 40) entries.removeAt(0)
    }

    fun undo(): Triple<Set<String>, Boolean, Double>? = if (entries.isEmpty()) null else entries.removeAt(entries.size - 1)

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
