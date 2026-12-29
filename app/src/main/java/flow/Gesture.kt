package flow

import kotlin.math.*

enum class Action(val label: Int) {
    Call(R.string.call), Sms(R.string.sms), Chat(R.string.chat), Menu(R.string.menu),
    Details(R.string.details), None(R.string.none)
}
enum class Motion(val label: Int, val default: Action) {
    Tap(R.string.tap, Action.Call), Right(R.string.right, Action.Call), Left(R.string.left, Action.Sms),
    Up(R.string.up, Action.Chat), Down(R.string.down, Action.Menu), Hold(R.string.hold, Action.Details)
}
enum class Phase { Idle, Tracking, DirectionLocked, Armed, Cancelled, Executed }

class GestureReducer(private val slop: Float, private val vertical: Boolean = true) {
    var phase = Phase.Idle
        private set
    var motion: Motion? = null
        private set
    private var moved = false
    fun start(edit: Boolean = false) {
        if (phase == Phase.Idle) phase = if (edit) Phase.Cancelled else Phase.Tracking
    }
    fun cancel() { if (phase != Phase.Executed) phase = Phase.Cancelled }
    fun move(x: Float, y: Float, ms: Long, pointers: Int = 1) {
        if (phase in listOf(Phase.Idle, Phase.Executed, Phase.Cancelled)) return
        if (pointers != 1) return cancel()
        val ax = abs(x)
        val ay = abs(y)
        if (hypot(x, y) > slop) moved = true
        if (motion == Motion.Hold && moved) return cancel()
        if (!moved && ms >= 500) {
            motion = Motion.Hold
            phase = Phase.Armed
            return
        }
        if (max(ax,ay) < 24 && motion == null) return
        if (max(ax,ay) < 24) return cancel()
        val direction = when {
            ax >= 1.25f * ay -> if (x > 0) Motion.Right else Motion.Left
            !vertical -> return cancel()
            ay >= 1.25f * ax -> if (y > 0) Motion.Down else Motion.Up
            else -> return cancel()
        }
        if (motion != null && motion != direction) return cancel()
        motion = direction
        phase = if (max(ax, ay) >= 56) Phase.Armed else Phase.DirectionLocked
    }
    fun release(ms: Long): Motion? {
        if (phase == Phase.Tracking && !moved) motion = if (ms >= 500) Motion.Hold else Motion.Tap
        else if (phase != Phase.Armed) { cancel(); return null }
        phase = Phase.Executed
        return motion
    }
}

data class Options(
    val mapping: Map<Motion, Action> = Motion.entries.associateWith { it.default },
    val vertical: Boolean = true, val vibrate: Boolean = true, val confirm: Boolean = false,
    val region: String = "IL", val columns: Int = 3, val size: Int = 1, val font: Int = 1, val theme: Int = 0
)

data class Request(val action: Action, val key: String?, val number: String)
fun interface Dispatcher { fun send(request: Request): Boolean }

class ActionResolver(private val dispatcher: Dispatcher) {
    private var last = -1000L
    fun dispatch(request: Request, person: Person?, now: Long): Boolean {
        if (request.key != null && (person?.key != request.key || person.preferred(request.number) == null)) return false
        if (request.action !in listOf(Action.Call, Action.Sms, Action.Chat) || now - last < 900) return false
        last = now
        return dispatcher.send(request)
    }
}

fun chatLink(raw: String, region: String) = international(raw, region)?.let { "https://wa.me/" + it.drop(1) }
