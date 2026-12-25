package dev.johnk.makeroom.core

/** Built-in dining rooms so the app works without scanning. Measurements are design values for the samples, not a real room. */
object SampleRooms {
    /**
     * Room 480 x 475 cm. Rectangular table, 160 x 90 cm, three chairs on each long side, door in the bottom wall.
     * A chairs sit on the door side and pull out toward the door wall (facing 180).
     * B chairs sit on the far side and pull out toward the far wall (facing 0).
     */
    fun sixSeatDinner(): Room {
        val xs = listOf(170.0, 240.0, 310.0)
        val chairs = mutableListOf<Chair>()
        xs.forEachIndexed { i, x ->
            chairs.add(Chair(id = "A${i + 1}", centre = Pt(x, 140.0), facingDeg = 180.0))
            chairs.add(Chair(id = "B${i + 1}", centre = Pt(x, 280.0), facingDeg = 0.0))
        }
        return Room(
            id = "six-seat",
            name = "Six-seat dinner",
            widthCm = 480.0,
            depthCm = 475.0,
            entrance = Pt(240.0, 55.0),
            table = Rect("table", Pt(240.0, 210.0), 160.0, 90.0),
            chairs = chairs,
        )
    }

    /**
     * Room 420 x 445 cm, 160 x 90 cm table with two chairs on each long side.
     * A sideboard stands against the right wall.
     */
    fun fourSeatSideboard(): Room {
        val xs = listOf(175.0, 245.0)
        val chairs = mutableListOf<Chair>()
        xs.forEachIndexed { i, x ->
            chairs.add(Chair(id = "A${i + 1}", centre = Pt(x, 135.0), facingDeg = 180.0))
            chairs.add(Chair(id = "B${i + 1}", centre = Pt(x, 265.0), facingDeg = 0.0))
        }
        return Room(
            id = "four-seat-sideboard",
            name = "Four-seat room with sideboard",
            widthCm = 420.0,
            depthCm = 445.0,
            entrance = Pt(210.0, 50.0),
            table = Rect("table", Pt(210.0, 200.0), 160.0, 90.0),
            chairs = chairs,
            obstacles = listOf(Rect("sideboard", Pt(397.0, 200.0), 45.0, 120.0)),
        )
    }

    fun all(): List<Room> = listOf(sixSeatDinner(), fourSeatSideboard())

    /**
     * Default guest space from the 2010 ADA Standards: clear width 403.5.1 (915 mm), clear floor
     * length 305.3 (1220 mm) and turning space 304.3.1 (1525 mm). All three can be edited in the app.
     */
    fun defaultGuest() = GuestProfile(
        widthCm = Ada2010.clearWidth.cm,
        lengthCm = Ada2010.clearFloorLength.cm,
        turningDiameterCm = Ada2010.turningSpace.cm,
    )
}
