package dev.johnk.makeroom.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.os.Handler
import android.os.Looper
import dev.johnk.makeroom.core.ChairChange
import dev.johnk.makeroom.core.DinnerResult
import dev.johnk.makeroom.core.DinnerScene
import dev.johnk.makeroom.core.DinnerSolver
import dev.johnk.makeroom.core.GuestProfile
import dev.johnk.makeroom.core.Moment
import dev.johnk.makeroom.core.Room
import dev.johnk.makeroom.core.SampleRooms
import dev.johnk.makeroom.core.SceneSnapshot
import java.util.concurrent.Executors

/**
 * Shared state for the Room, Timeline and Move Sheet windows. Each window runs in the same app
 * process, so they all read and change this one object and stay in step.
 */
/** The three views of the Room window. */
enum class RoomView { MODEL, FLAT, LIFE_SIZE }

object DinnerState {
    val rooms: List<Room> = SampleRooms.all()

    var roomIndex by mutableStateOf(0)
        private set
    var guest by mutableStateOf(SampleRooms.defaultGuest())
        private set
    var seatId by mutableStateOf("B2")
        private set
    var moment by mutableStateOf(Moment.MID_MEAL)

    /** On Return: false shows the way from the seat to the door, true the way from the door to the seat. */
    var returnToSeat by mutableStateOf(false)
        private set

    fun chooseReturnDirection(toSeat: Boolean) {
        returnToSeat = toSeat
    }
    /** False shows the dinner as it is; true shows it with the chosen plan applied. */
    var showPlan by mutableStateOf(false)
        private set

    val room: Room get() = rooms[roomIndex]

    private data class Key(val roomId: String, val guest: GuestProfile, val seatId: String)

    private val cache = java.util.concurrent.ConcurrentHashMap<Key, DinnerResult>()
    private val warmer = Executors.newSingleThreadExecutor { r -> Thread(r, "make-room-warm").apply { priority = Thread.MIN_PRIORITY } }

    /** The plan for the current seat, or null while it is being worked out. Never an older seat's plan. */
    var result: DinnerResult? by mutableStateOf(null)
        private set

    /** True while a new plan is being worked out after a change. */
    var solving by mutableStateOf(true)
        private set

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "make-room-solver") }
    private val mainHandler = Handler(Looper.getMainLooper())
    private var solveCount = 0

    init {
        warmUp()
        recompute()
    }

    /** Works out every seat of every room for the current guest space ahead of time, one solver per room. */
    private fun warmUp() {
        val g = guest
        for (r in rooms) warmer.execute {
            val solver = DinnerSolver(r, g)
            for (c in r.chairs) {
                val k = Key(r.id, g, c.id)
                if (!cache.containsKey(k)) cache[k] = solver.solve(c.id)
            }
        }
    }

    /**
     * Works the plan out again off the main thread, or takes it from the cache at once. The old
     * result is cleared first, so no window shows the previous seat's plan while the new one is
     * worked out. Only the newest request updates the windows.
     */
    private fun recompute() {
        if (room.chairs.none { it.id == seatId }) seatId = room.chairs.first().id
        val ticket = ++solveCount
        val key = Key(room.id, guest, seatId)
        val roomNow = room
        val hit = cache[key]
        if (hit != null) {
            result = hit
            if (hit.best == null) showPlan = false
            solving = false
            return
        }
        result = null
        solving = true
        worker.execute {
            val solved = cache[key] ?: DinnerSolver(roomNow, key.guest).solve(key.seatId).also { cache[key] = it }
            mainHandler.post {
                if (ticket == solveCount) {
                    result = solved
                    if (solved.best == null) showPlan = false
                    solving = false
                }
            }
        }
    }

    /** 0, 1, 2 = introduction step; 3 = done. */
    var introStep by mutableStateOf(0)
        private set

    fun advanceIntro(from: Int) {
        if (introStep == from) introStep = from + 1
    }

    fun skipIntro() {
        introStep = 3
    }

    /** Which view the Room window shows: the 3D model, the flat map, or the life-size view. */
    var view by mutableStateOf(RoomView.MODEL)
        private set

    val show3d: Boolean get() = view == RoomView.MODEL

    fun chooseView(v: RoomView) {
        view = v
    }

    fun set3dShown(shown: Boolean) {
        view = if (shown) RoomView.MODEL else RoomView.FLAT
    }

    fun chooseRoom(index: Int) {
        if (index == roomIndex || index !in rooms.indices) return
        roomIndex = index
        handTucked = emptySet()
        clearTuckHistory()
        seatId = room.chairs.firstOrNull { it.id == "B2" }?.id ?: room.chairs.first().id
        showPlan = false
        recompute()
    }

    fun chooseSeat(id: String) {
        if (room.chairs.none { it.id == id }) return
        advanceIntro(0)
        seatId = id
        showPlan = false
        handTucked = emptySet()
        clearTuckHistory()
        recompute()
    }

    fun chooseMoment(m: Moment) {
        advanceIntro(1)
        moment = m
    }

    fun stepMoment(delta: Int) {
        val all = Moment.entries
        advanceIntro(1)
        moment = all[(moment.ordinal + delta).coerceIn(0, all.size - 1)]
    }

    fun setPlanShown(shown: Boolean) {
        if (shown) advanceIntro(2)
        showPlan = shown && result?.best != null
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

    /** Chairs the user tucked in by tapping them on the flat map. */
    var handTucked by mutableStateOf<Set<String>>(emptySet())
        private set

    /** Sideways slide of A3, in centimetres. 20 cm clears the door turn after the three tucks. */
    var a3SlideCm by mutableStateOf(0.0)
        private set

    /** Per-chair sideways shifts applied by grabbing and dragging chairs in 3D, in centimetres. */
    var handShifts by mutableStateOf<Map<String, Double>>(emptyMap())
        private set

    /** Chair currently being grabbed in the 3D SpatialView, or null when idle. */
    var grabbedChairId by mutableStateOf<String?>(null)
        private set

    /** True when the volumetric 3D window displays the room life-size (1:1) on the floor. */
    var floorMode by mutableStateOf(false)
        private set

    fun chooseFloorMode(enabled: Boolean) {
        floorMode = enabled
    }

    private val tuckHistory = dev.johnk.makeroom.core.TuckHistory()

    /** True when a tuck, a restore or showing the plan can be undone. */
    var canUndo by mutableStateOf(false)
        private set

    /** True while the explanation of the three-chair plan is open. */
    var whyOpen by mutableStateOf(false)
        private set

    fun showWhy(open: Boolean) {
        tuckHistory.setWhyShown(open)
        whyOpen = tuckHistory.whyShown
    }

    private fun rememberTuckState() {
        tuckHistory.remember(handTucked, showPlan, a3SlideCm, handShifts)
        canUndo = true
    }

/** Toggle a manual tuck for any chair in the current room. */
fun toggleTucked(id: String) {
    if (room.chairs.none { it.id == id }) return
    // The guest seat stays where it is, so tapping it changes nothing.
    if (id == seatId) return

    rememberTuckState()

    handTucked = if (id in handTucked) {
        handTucked - id
    } else {
        handTucked + id
    }
}


    /** True while the recommended moves are previewed as ghosts in the 3D model. */
    var previewPlan by mutableStateOf(false)
        private set

    fun setPreview(shown: Boolean) {
        previewPlan = shown && result?.best != null
    }

    /** Slides A3 20 cm along the table, or puts it back. Undo returns to the state before the slide. */
    fun toggleA3Slide() {
        rememberTuckState()
        val next = if (a3SlideCm == 0.0) 20.0 else 0.0
        a3SlideCm = next
        handShifts = if (next == 0.0) handShifts - "A3" else handShifts + ("A3" to next)
    }

    /** Begins a live 3D chair grab, recording one undo point for the whole drag gesture. */
    fun startChairGrab(id: String): Boolean {
        if (id == seatId || room.chairs.none { it.id == id }) return false
        rememberTuckState()
        // Materialize any plan tucks into handTucked so dragging one chair preserves the rest.
        if (showPlan && handTucked.isEmpty()) {
            handTucked = recommendedTucks().toSet()
            showPlan = false
        }
        grabbedChairId = id
        return true
    }

    /** Updates a chair's tuck state and sideways shift live during a 3D spatial drag. */
    fun applyChairDrag(id: String, tucked: Boolean, shiftCm: Double) {
        if (id == seatId || room.chairs.none { it.id == id }) return
        handTucked = if (tucked) handTucked + id else handTucked - id
        handShifts = if (kotlin.math.abs(shiftCm) < 0.05) handShifts - id else handShifts + (id to shiftCm)
        if (id == "A3") {
            a3SlideCm = if (kotlin.math.abs(shiftCm) < 0.05) 0.0 else shiftCm
        }
    }

    /** Ends the active 3D chair grab. */
    fun endChairGrab() {
        grabbedChairId = null
    }

    /** Chair ids the recommended plan asks to keep tucked in. */
    fun recommendedTucks(): List<String> =
        result?.best?.changes?.filterIsInstance<ChairChange.KeepTucked>()?.map { it.chairId } ?: emptyList()

    /** Applies the recommended plan and keeps it undoable. */
    fun applyRecommended() {
        if (result?.best == null) return
        rememberTuckState()
        handTucked = emptySet()
        showPlan = true
        previewPlan = false
    }

    /** Records the state before the plan is shown or hidden, so Undo can return to it. */
    fun notePlanChange() {
        rememberTuckState()
    }

    /** Puts the chairs and the plan back as they were before the last tuck, restore or plan change. */
    fun undoTuck() {
        val last = tuckHistory.undoEntry() ?: return
        handTucked = last.tucked
        showPlan = last.planShown && result?.best != null
        a3SlideCm = last.slideCm
        handShifts = last.shifts
        grabbedChairId = null
        canUndo = tuckHistory.canUndo
    }

    private fun clearTuckHistory() {
        tuckHistory.clear()
        canUndo = false
        whyOpen = false
        a3SlideCm = 0.0
        handShifts = emptyMap()
        grabbedChairId = null
    }


    /**
     * For each number of tucked chairs below the recommended count, how many
     * of those combinations open every moment in both directions, and how many were checked.
     */
    fun smallerCombinations(): List<String> {
        val best = result?.best ?: return emptyList()
        val need = best.peopleAsked
        val seat = room.chairs.first { it.id == seatId }
        val others = room.chairs.filter { it.id != seatId && it.occupied }
        val solver = DinnerSolver(room, guest)
        val lines = mutableListOf<String>()
        for (k in 0 until need) {
            var checked = 0
            var opened = 0
            val n = others.size
            for (mask in 0 until (1 shl n)) {
                val ids = others.filterIndexed { i, _ -> (mask shr i) and 1 == 1 }
                if (ids.size != k) continue
                checked += 1
                val changes = ids.map { ChairChange.KeepTucked(it.id) }
                val ok = Moment.entries.all { solver.check(it, seat, changes).ok }
                if (ok) opened += 1
            }
            val word = if (k == 1) "chair" else "chairs"
            lines.add(k.toString() + " " + word + ": " + opened + " of " + checked + " combinations open all four moments")
        }
        val names = best.changes.filterIsInstance<ChairChange.KeepTucked>().joinToString(", ") { it.chairId }
        lines.add(need.toString() + " chairs: " + names + " opens all four moments, both directions")
        return lines
    }

    private var sceneCache: Pair<String, SceneSnapshot>? = null
    private val scenes = HashMap<String, DinnerScene>()

    /** The drawn scene for the current state. Kept until the state changes, so windows share one build. */
    @Synchronized
    /** The drawn scene for [m], with the same plan or hand-tucked chairs as the current moment. */
    private fun activeChanges(): List<ChairChange> {
        val base = if (showPlan) result?.best?.changes ?: emptyList() else emptyList()
        val shiftMap = handShifts.toMutableMap()
        if (a3SlideCm != 0.0) shiftMap["A3"] = a3SlideCm
        val shiftChanges = shiftMap.entries.sortedBy { it.key }.map { ChairChange.Shift(it.key, it.value) }
        return base.filterNot { it.chairId in handTucked || it.chairId in shiftMap } +
            handTucked.sorted().map { ChairChange.KeepTucked(it) } +
            shiftChanges
    }

    fun sceneFor(m: Moment): SceneSnapshot {
        val changes = activeChanges()
        val scene = scenes.getOrPut(room.id + guest) { DinnerScene(room, guest) }
        return scene.snapshot(m, seatId, changes, (showPlan && result?.best != null) || handTucked.isNotEmpty() || handShifts.isNotEmpty() || a3SlideCm != 0.0)
    }

    fun scene(): SceneSnapshot {
        val changes = activeChanges()
        val key = listOf(room.id, guest, seatId, moment, showPlan, changes).toString()
        sceneCache?.let { if (it.first == key) return it.second }
        val scene = scenes.getOrPut(room.id + guest) { DinnerScene(room, guest) }
        val snap = scene.snapshot(moment, seatId, changes, (showPlan && result?.best != null) || handTucked.isNotEmpty() || handShifts.isNotEmpty() || a3SlideCm != 0.0)
        sceneCache = key to snap
        return snap
    }

    /** Debug capture only. Runs the same button actions that reach the named frame. */
    fun applyCaptureFrame(frame: String): Boolean {
        val steps = dev.johnk.makeroom.core.CaptureFrames.steps(frame)
        if (steps.isEmpty()) return false
        for (step in steps) {
            when {
                step == "reset" -> {
                    handTucked = emptySet()
                    showPlan = false
                    previewPlan = false
                    floorMode = false
                    clearTuckHistory()
                }
                step == "apply" -> applyRecommended()
                step == "undo" -> undoTuck()
                step.startsWith("tuck:") -> {
                    val id = step.removePrefix("tuck:")
                    if (id !in handTucked) toggleTucked(id)
                }
                step == "preview" -> setPreview(true)
                step == "slide" -> toggleA3Slide()
                step == "why" -> showWhy(true)
                step == "floor" -> chooseFloorMode(true)
                step.startsWith("grab:") -> startChairGrab(step.removePrefix("grab:"))
                step.startsWith("drag:") -> {
                    val parts = step.removePrefix("drag:").split(":")
                    if (parts.size == 3) {
                        val id = parts[0]
                        val tucked = parts[1] == "tuck"
                        val shift = parts[2].toDoubleOrNull() ?: 0.0
                        applyChairDrag(id, tucked, shift)
                    }
                }
            }
        }
        return true
    }
}
