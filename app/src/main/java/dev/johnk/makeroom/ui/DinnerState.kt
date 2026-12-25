package dev.johnk.makeroom.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.johnk.makeroom.core.DinnerResult
import dev.johnk.makeroom.core.DinnerScene
import dev.johnk.makeroom.core.DinnerSolver
import dev.johnk.makeroom.core.GuestProfile
import dev.johnk.makeroom.core.Moment
import dev.johnk.makeroom.core.Room
import dev.johnk.makeroom.core.SampleRooms
import dev.johnk.makeroom.core.SceneSnapshot

/**
 * Shared state for the Room, Timeline and Move Sheet windows. Each window runs in the same app
 * process, so they all read and change this one object and stay in step.
 */
object DinnerState {
    val rooms: List<Room> = SampleRooms.all()

    var roomIndex by mutableStateOf(0)
        private set
    var guest by mutableStateOf(SampleRooms.defaultGuest())
        private set
    var seatId by mutableStateOf("B2")
        private set
    var moment by mutableStateOf(Moment.MID_MEAL)
        private set
    /** False shows the dinner as it is; true shows it with the chosen plan applied. */
    var showPlan by mutableStateOf(false)
        private set

    val room: Room get() = rooms[roomIndex]

    var result: DinnerResult by mutableStateOf(solve())
        private set

    private fun solve(): DinnerResult = DinnerSolver(room, guest).solve(seatId)

    private fun recompute() {
        if (room.chairs.none { it.id == seatId }) seatId = room.chairs.first().id
        result = solve()
    }

    fun chooseRoom(index: Int) {
        if (index == roomIndex || index !in rooms.indices) return
        roomIndex = index
        seatId = room.chairs.firstOrNull { it.id == "B2" }?.id ?: room.chairs.first().id
        showPlan = false
        recompute()
    }

    fun chooseSeat(id: String) {
        if (room.chairs.none { it.id == id }) return
        seatId = id
        showPlan = false
        recompute()
    }

    fun chooseMoment(m: Moment) {
        moment = m
    }

    fun stepMoment(delta: Int) {
        val all = Moment.entries
        moment = all[(moment.ordinal + delta).coerceIn(0, all.size - 1)]
    }

    fun setPlanShown(shown: Boolean) {
        showPlan = shown && result.best != null
    }

    /** Changes one guest measurement, kept within sensible bounds, and solves again. */
    fun setGuest(widthCm: Double = guest.widthCm, lengthCm: Double = guest.lengthCm, turningCm: Double = guest.turningDiameterCm) {
        guest = GuestProfile(
            widthCm = widthCm.coerceIn(50.0, 120.0),
            lengthCm = lengthCm.coerceIn(60.0, 180.0),
            turningDiameterCm = turningCm.coerceIn(60.0, 220.0),
        )
        recompute()
    }

    fun resetGuest() {
        guest = SampleRooms.defaultGuest()
        recompute()
    }

    fun scene(): SceneSnapshot {
        val changes = if (showPlan) result.best?.changes ?: emptyList() else emptyList()
        return DinnerScene(room, guest).snapshot(moment, seatId, changes, showPlan)
    }
}
