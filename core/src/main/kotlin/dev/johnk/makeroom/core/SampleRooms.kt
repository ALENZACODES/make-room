package dev.johnk.makeroom.core

/** Built-in dining rooms so the app works without scanning. Measurements are design values for the sample, not a real room. */
object SampleRooms {
    /**
     * Rectangular table, 160 x 90 cm, three chairs on each long side, door in the bottom wall.
     * A chairs sit on the door side and pull out toward the door wall (facing 180).
     * B chairs sit on the far side and pull out toward the far wall (facing 0).
     */
    fun sixSeatDinner(): Room {
        val xs = listOf(140.0, 210.0, 280.0)
        val chairs = mutableListOf<Chair>()
        xs.forEachIndexed { i, x ->
            chairs.add(Chair(id = "A${i + 1}", centre = Pt(x, 140.0), facingDeg = 180.0))
            chairs.add(Chair(id = "B${i + 1}", centre = Pt(x, 280.0), facingDeg = 0.0))
        }
        return Room(
            id = "six-seat",
            widthCm = 420.0,
            depthCm = 460.0,
            entrance = Pt(210.0, 55.0),
            table = Rect("table", Pt(210.0, 210.0), 160.0, 90.0),
            chairs = chairs,
        )
    }

    /** Default guest space. Placeholder values until a published standard is cited in the app. */
    fun defaultGuest() = GuestProfile(widthCm = 80.0, lengthCm = 120.0, turningDiameterCm = 80.0)
}
