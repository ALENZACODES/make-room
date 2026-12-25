package dev.johnk.makeroom.core

/** One clearance value taken from a published standard. */
data class StandardValue(
    val clause: String,
    val title: String,
    val inches: Double,
    val mm: Int,
) {
    val cm: Double get() = mm / 10.0
}

/**
 * Clearance values from the 2010 ADA Standards for Accessible Design, read from the official text at
 * https://www.ada.gov/law-and-regs/design-standards/2010-stds/ on Dec 24, 2026.
 * These describe the clear space a route or a turn needs. They are not measurements of any person.
 */
object Ada2010 {
    const val NAME = "2010 ADA Standards for Accessible Design"
    const val URL = "https://www.ada.gov/law-and-regs/design-standards/2010-stds/"

    /** 403.5.1 Clear Width: walking surfaces 36 inches (915 mm) minimum. */
    val clearWidth = StandardValue("403.5.1", "Clear Width", 36.0, 915)

    /** 304.3.1 Circular Space: turning space 60 inches (1525 mm) diameter minimum. */
    val turningSpace = StandardValue("304.3.1", "Circular Space", 60.0, 1525)

    /** 305.3 Size: clear floor or ground space 30 inches (760 mm) by 48 inches (1220 mm) minimum. */
    val clearFloorWidth = StandardValue("305.3", "Size", 30.0, 760)
    val clearFloorLength = StandardValue("305.3", "Size", 48.0, 1220)
}
