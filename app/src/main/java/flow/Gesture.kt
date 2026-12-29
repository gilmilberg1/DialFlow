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

const val LOCK_DP = 24f
const val ARM_DP = 56f
/** Armed targets stay armed until the finger retreats this far, so a trembling finger cannot flicker. */
const val DISARM_DP = 50f
const val HOLD_MS = 500L
private const val DOMINANCE = 1.25f

/** What the overlay draws for the current finger position. Drawing it never dispatches anything. */
data class Reveal(val direction: Motion, val progress: Float, val armed: Boolean)

/**
 * One pointer sequence. Feedback follows displacement in both directions: the finger may retreat, return or
 * change direction, and only the state at release decides. Ambiguous diagonals are never armed.
 */
class GestureReducer(private val slop: Float, private val vertical: Boolean = true) {
    var phase = Phase.Idle
        private set
    var motion: Motion? = null
        private set
    var reveal: Reveal? = null
        private set
    private var moved = false
    fun start(edit: Boolean = false) {
        if (phase == Phase.Idle) phase = if (edit) Phase.Cancelled else Phase.Tracking
    }
    fun cancel() {
        reveal = null
        if (phase != Phase.Executed) phase = Phase.Cancelled
    }
    fun move(x: Float, y: Float, ms: Long, pointers: Int = 1) {
        if (phase in listOf(Phase.Idle, Phase.Executed, Phase.Cancelled)) return
        if (pointers != 1) return cancel()
        val ax = abs(x)
        val ay = abs(y)
        if (hypot(x, y) > slop) moved = true
        if (motion == Motion.Hold && moved) return cancel()
        if (!moved && ms >= HOLD_MS) {
            motion = Motion.Hold
            reveal = Reveal(Motion.Hold, 1f, true)
            phase = Phase.Armed
            return
        }
        val dominant = when {
            ax >= DOMINANCE * ay -> if (x > 0) Motion.Right else Motion.Left
            vertical && ay >= DOMINANCE * ax -> if (y > 0) Motion.Down else Motion.Up
            else -> null
        }
        // A locked direction keeps its preview across the ambiguous wedge and yields only to a clearly dominant one.
        val shown = dominant ?: motion?.takeIf { along(it, x, y) > 0f }
        val distance = shown?.let { along(it, x, y) } ?: 0f
        val progress = ((distance - slop) / (ARM_DP - slop)).coerceIn(0f, 1f)
        if (shown == null || progress == 0f || distance < LOCK_DP) {
            // Back near the origin. The preview is tentative again and a release here cancels.
            motion = null
            phase = Phase.Tracking
            reveal = shown?.takeIf { progress > 0f }?.let { Reveal(it, progress, false) }
            return
        }
        val threshold = if (phase == Phase.Armed && motion == shown) DISARM_DP else ARM_DP
        phase = if (dominant != null && distance >= threshold) Phase.Armed else Phase.DirectionLocked
        motion = shown
        reveal = Reveal(shown, progress, phase == Phase.Armed)
    }
    private fun along(direction: Motion, x: Float, y: Float) = when (direction) {
        Motion.Right -> x
        Motion.Left -> -x
        Motion.Down -> y
        Motion.Up -> -y
        else -> 0f
    }
    fun release(ms: Long): Motion? {
        if (phase == Phase.Tracking && !moved) motion = if (ms >= HOLD_MS) Motion.Hold else Motion.Tap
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
