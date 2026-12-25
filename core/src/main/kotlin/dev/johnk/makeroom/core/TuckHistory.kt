package dev.johnk.makeroom.core

/**
 * Steps back through hand tucks one change at a time.
 * Each entry is the tucked set and whether the plan was shown before a change.
 */
class TuckHistory {
    private val entries = mutableListOf<Pair<Set<String>, Boolean>>()

    val canUndo: Boolean get() = entries.isNotEmpty()

    val size: Int get() = entries.size

    fun remember(tucked: Set<String>, planShown: Boolean) {
        entries.add(tucked.toSet() to planShown)
        if (entries.size > 40) entries.removeAt(0)
    }

    fun undo(): Pair<Set<String>, Boolean>? = if (entries.isEmpty()) null else entries.removeAt(entries.size - 1)

    fun clear() = entries.clear()

    override fun toString(): String = entries.toString()
}
