package flow

import androidx.compose.ui.graphics.ImageBitmap

/**
 * The rules of the call screens, without Android's call objects, so that every state can be tested.
 * CallService translates what Telecom says into these, the screens only draw them.
 */
enum class LegState {
    /** Android waits for a SIM to be chosen. */
    Choosing, Dialing, Ringing, Active, Held, Ending, Ended;
    val live get() = this != Ended
}

/** What the network says about a caller who shows no number. */
enum class Shown { Number, Hidden, Unknown, Payphone, Voicemail }
enum class Can { Hold, Mute, Message, Merge, Drop }
enum class Finish { Normal, Busy, Failed, Missed, Declined }

/** What the contacts know about a caller. Any part may be missing, and all of it may come late or never. */
data class Who(val name: String, val label: String? = null, val face: ImageBitmap? = null, val person: Person? = null) {
    val chats get() = person?.chats == true
}

/** One call. [since] is the wall clock at the moment it was answered, 0 before that. */
data class Leg(
    val id: String, val state: LegState, val number: String = "", val shown: Shown = Shown.Number, val who: Who? = null,
    val incoming: Boolean = false, val since: Long = 0, val until: Long = 0, val sim: String? = null, val can: Set<Can> = emptySet(),
    val finish: Finish = Finish.Normal, val note: String? = null,
    /** Names of the people in a joined call. Empty for an ordinary one. */
    val members: List<String> = emptyList(),
    /** Digits that wait for a yes before they are sent, as in 03-1234567;12. */
    val digits: String? = null
) {
    val seconds get() = if (since <= 0 || until < since) 0 else (until - since) / 1000
}

enum class WayKind { Ear, Speaker, Bluetooth, Wired, Other }
data class Way(val id: String, val kind: WayKind, val name: String = "")
data class Sound(val ways: List<Way> = emptyList(), val now: String? = null, val muted: Boolean = false) {
    val current get() = ways.find { it.id == now }
    fun of(kind: WayKind) = ways.filter { it.kind == kind }
    /** The way back from the speaker or from Bluetooth: a plugged headset if there is one, else the ear. */
    val quiet get() = of(WayKind.Wired).firstOrNull() ?: of(WayKind.Ear).firstOrNull()
}

enum class Scene { Empty, Choosing, Incoming, Dialing, Talking, Holding, Ended }

data class Board(val legs: List<Leg> = emptyList(), val sound: Sound = Sound()) {
    private fun first(vararg states: LegState) = states.firstNotNullOfOrNull { s -> legs.find { it.state == s } }

    /** The call the screen is about. Whoever rings comes first, because a missed call is the worst that can happen here. */
    val front get() = first(LegState.Ringing, LegState.Choosing, LegState.Dialing, LegState.Active, LegState.Held, LegState.Ending, LegState.Ended)
    /** The other call, shown as the small card at the top. */
    val other: Leg? get() {
        val top = front ?: return null
        return listOf(LegState.Active, LegState.Held, LegState.Dialing, LegState.Ringing).firstNotNullOfOrNull { s -> legs.find { it.state == s && it.id != top.id } }
    }
    val scene get() = when (front?.state) {
        null -> Scene.Empty
        LegState.Choosing -> Scene.Choosing
        LegState.Ringing -> Scene.Incoming
        LegState.Dialing -> Scene.Dialing
        LegState.Active -> Scene.Talking
        LegState.Held -> Scene.Holding
        // Hanging up shows as the end at once. Waiting for the network would feel as if the button had not worked.
        LegState.Ending, LegState.Ended -> Scene.Ended
    }
    val live get() = legs.any { it.state.live }
    val rings get() = legs.any { it.state == LegState.Ringing }
    /** Someone is really on the line, or is being called. */
    val busy get() = legs.any { it.state in listOf(LegState.Dialing, LegState.Active, LegState.Held) }
    fun find(id: String) = legs.find { it.id == id }

    /** Adds a call or replaces what is known about it. A call that has ended never comes back to life. */
    fun put(leg: Leg): Board {
        val old = find(leg.id) ?: return copy(legs = legs.filter { it.state.live } + leg)
        if (!old.state.live) return this
        // The end keeps what was known, and who called is never forgotten once it was found.
        val next = leg.copy(who = leg.who ?: old.who, since = if (leg.since > 0) leg.since else old.since)
        return copy(legs = legs.map { if (it.id == leg.id) next else it })
    }
    fun known(id: String, who: Who) = copy(legs = legs.map { if (it.id == id) it.copy(who = who) else it })

    /**
     * The call is gone. It stays as "ended" only when there was something to end and nothing else needs the screen:
     * a missed or declined caller leaves at once.
     */
    fun drop(id: String, now: Long): Board {
        val leg = find(id) ?: return this
        if (!leg.state.live) return this
        val rest = legs.filter { it.id != id }
        val spoke = leg.since > 0 || !leg.incoming
        if (!spoke || leg.state == LegState.Choosing || rest.any { it.state.live }) return copy(legs = rest.filter { it.state.live })
        return copy(legs = listOf(leg.copy(state = LegState.Ended, until = if (leg.since > 0) maxOf(now, leg.since) else 0)))
    }
    fun clear() = copy(legs = legs.filter { it.state.live })

    /** Whether nobody else is on the line any more, so that a waiting caller can be answered after "end and answer". */
    fun freeFor(id: String) = legs.none { it.id != id && it.state in listOf(LegState.Dialing, LegState.Active, LegState.Ending) }
    /** What the big red button ends. Never the call that rings, that one is declined. */
    val ends get() = first(LegState.Active, LegState.Dialing, LegState.Choosing, LegState.Held)
    /** Only while a call is held against the ear does the phone go dark near the face. While someone rings it has to stay lit. */
    val dark get() = busy && !rings && (sound.current?.kind ?: WayKind.Ear) == WayKind.Ear
    /** Two calls that the network can join. */
    val joins get() = legs.filter { it.state == LegState.Active || it.state == LegState.Held }.let { two ->
        two.size == 2 && two.any { Can.Merge in it.can }
    }
    val swaps get() = legs.any { it.state == LegState.Active } && legs.any { it.state == LegState.Held }
}

/** What the screens and the notification can ask of a call. */
interface Hand {
    fun answer(id: String)
    /** Hangs up on everyone else first and answers when the line is free. */
    fun endAndAnswer(id: String)
    fun decline(id: String, text: String? = null)
    fun hangUp(id: String)
    fun hold(id: String, on: Boolean)
    fun swap()
    fun merge()
    fun mute(on: Boolean)
    fun route(way: Way)
    fun tone(key: Char)
    fun toneOff()
    /** Sends the digits that were waiting, or drops them. */
    fun digits(id: String, send: Boolean)
    fun choose(id: String, sim: String?)
    /** The SIMs an outgoing call can use while it is [LegState.Choosing]. */
    fun sims(id: String): List<Sim> = emptyList()
}

fun clock(seconds: Long) = if (seconds >= 3600) "%d:%02d:%02d".format(java.util.Locale.ROOT, seconds / 3600, seconds / 60 % 60, seconds % 60)
    else "%02d:%02d".format(java.util.Locale.ROOT, seconds / 60, seconds % 60)

/**
 * Four ways out of the picture of someone who calls. They follow the favorites ring: up WhatsApp, left message, right
 * answers, down declines.
 */
enum class Pull(val motion: Motion) { Answer(Motion.Right), Reply(Motion.Left), Chat(Motion.Up), Decline(Motion.Down) }

/** The way that arms, in dp. Declining takes longer than anything else, because it cannot be taken back. */
fun pullWay(motion: Motion) = if (motion == Motion.Down) 104f else 84f

/** The finger that pulls the picture of a caller. A tap, a rest or a slanted move never does anything. */
class CallPull(slop: Float, private val chats: Boolean, private val texts: Boolean, private val covered: Boolean = false) {
    private val finger = GestureReducer(slop, lifts = false) { pullWay(it) * if (covered) 1.25f else 1f }
    private fun allowed(motion: Motion?) = Pull.entries.find { it.motion == motion }?.takeIf {
        when (it) { Pull.Chat -> chats; Pull.Reply -> texts; else -> true }
    }
    fun start() = finger.start()
    fun cancel() = finger.cancel()
    fun move(x: Float, y: Float, ms: Long, pointers: Int = 1): Reveal? {
        // Declining needs a clearly vertical pull. A thumb on its way to the right often sags, and then it heads nowhere.
        val side = kotlin.math.abs(x)
        finger.move(x, if (y > 0 && side > y * .6f && side < y) side else y, ms, pointers)
        return finger.reveal?.takeIf { allowed(it.direction) != null }
    }
    fun release(ms: Long): Pull? {
        val motion = finger.release(ms) ?: return null
        return if (motion == Motion.Tap) null else allowed(motion)
    }
}

/**
 * Keeps a pocket from answering or declining. Covered means that the sensor beside the earpiece sees something close.
 * Then a touch on the two buttons does nothing and the screen says to pull the picture instead. That way always stays
 * open, because a phone whose sensor is stuck must still be able to answer.
 */
class PocketGuard(var shown: Long, private val fresh: Long = FRESH_MS) {
    var covered = false
    /** A screen that has just jumped in front of a typing finger does not take that finger's touch as an answer. */
    fun takes(downAt: Long) = !covered && downAt - shown >= fresh
    companion object {
        const val FRESH_MS = 900L
        /** For a button that has just got another meaning under the finger. */
        const val TURN_MS = 900L
    }
}

/**
 * Whether a ringing call stands at the top of the screen as a bubble. The owner wants the call screen itself, in every app
 * and on every call, so the bubble is only for a caller who would otherwise not be seen: the screen did not come up, or
 * somebody has left it. Over the call screen it never stands.
 */
class Bubble {
    var up = false
        private set
    /** The screen has been there for this caller. Who left it did so on purpose, and it does not come back by itself. */
    private var seen = false
    val requestWindow get() = up && !seen
    /** Somebody calls. On a sleeping or locked phone Android turns the bubble into the screen, a second way to get there. */
    fun rang(open: Boolean, asleep: Boolean) { seen = open; up = !open && asleep }
    /** The screen has had its time ([WAIT_MS]). True if it never came. */
    fun late(): Boolean { if (!seen) up = true; return !seen }
    fun opened() { seen = true; up = false }
    /** Left for another app. The power button only silences: nothing may light the phone up again after it. */
    fun left(awake: Boolean) { seen = true; up = awake }
    companion object { const val WAIT_MS = 1500L }
}

/** Physical directions stay fixed in RTL. The center hang-up button only moves up. */
internal enum class CallHandle(val outward: Int) {
    Answer(1), Decline(-1), HangUp(0), Redial(0);

    fun progress(x: Float, y: Float): Float {
        if (this == Redial) return 0f
        val horizontal = x * outward
        val up = -y
        val valid = if (outward == 0) up > kotlin.math.abs(x) else
            horizontal >= -up * .35f && up >= -horizontal * .35f
        // The outer edge is closer than the space above the handle.
        val reach = if (outward == 0) ARM_DP else 56f
        return if (valid) kotlin.math.hypot(x / reach, y / ARM_DP).coerceIn(0f, 1f) else 0f
    }
}
