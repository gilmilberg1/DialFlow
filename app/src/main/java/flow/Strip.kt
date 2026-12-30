package flow

import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import kotlin.math.*

/** Soft liquid: it settles once, barely, and a new choice on the way continues from where everything is. */
internal val liquid = spring<Float>(dampingRatio = .86f, stiffness = 260f, visibilityThreshold = .0006f)

/**
 * The five screens side by side on one strip, in the order of the bar. [at] is the place that stands in the middle of the
 * glass, counted from the left, and lies between two of them on the way. The screens, the dip and the icon in it all
 * derive from this one number, so none of them can run ahead of the finger or of each other.
 */
@Stable
class Strip(start: Int, private val last: Int) {
    var at by mutableFloatStateOf(start.toFloat())
        private set
    private var speed = 0f
    private var way: Job? = null
    val moving get() = way?.isActive == true

    /** Who has the first finger. Rows and faces take it as it goes down, long before anything has moved. */
    internal var taken = Taken.Nobody
    /** The finger went down on a key. Fast dialling slides a little, so it takes more than that to move the screen. */
    internal var firm = false

    fun hold() { way?.cancel(); way = null; speed = 0f }
    /** Follows the finger, and gives way only reluctantly beyond the outer screens. */
    fun pull(raw: Float) { at = when { raw < 0 -> -soft(-raw); raw > last -> last + soft(raw - last); else -> raw } }
    private fun soft(over: Float) = .16f * (1 - exp(-over * 2.2f))
    /** Goes to [target], on from where everything stands and as fast as it moves already, or as [flick] in screens a second. */
    fun glide(scope: CoroutineScope, target: Int, flick: Float? = null) {
        val from = flick ?: if (moving) speed else 0f
        way?.cancel()
        way = scope.launch { animate(at, target.toFloat(), from, liquid) { value, v -> at = value; speed = v }; speed = 0f }
    }
    /** Where a finger that lets go at [flick] screens a second leaves the strip: never more than one screen further. */
    fun aim(flick: Float) = when {
        flick > FLICK -> ceil(at).toInt()
        flick < -FLICK -> floor(at).toInt()
        else -> at.roundToInt()
    }.coerceIn(0, last)

    companion object { const val FLICK = .8f }
}

internal enum class Taken { Nobody, Row, Face }

val LocalStrip = staticCompositionLocalOf<Strip?> { null }
/** Whether this is the chosen screen. The others are kept ready beside it and must not do anything by themselves. */
val LocalHere = compositionLocalOf { true }

/** For whatever has a sideways gesture of its own. The screen stays where it is, however far the finger goes. */
@Composable
internal fun Modifier.keeps(whole: Boolean = false): Modifier {
    val strip = LocalStrip.current ?: return this
    return pointerInput(strip) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false); strip.taken = if (whole) Taken.Face else Taken.Row } }
}

/** For keys, where a slip of the finger is no wish to leave. */
@Composable
internal fun Modifier.firm(): Modifier {
    val strip = LocalStrip.current ?: return this
    return pointerInput(strip) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false); strip.firm = true } }
}

/**
 * Moves the strip with a finger that starts on nothing of its own, or with two fingers from anywhere but a face. Two
 * fingers end the pull of a row before it can choose, so a full list can be left without the risk of a call.
 */
internal suspend fun PointerInputScope.slides(strip: Strip, edges: () -> ClosedFloatingPointRange<Float>, blocked: () -> Boolean, begin: () -> Unit, drop: (Float) -> Unit) = awaitEachGesture {
    val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    strip.taken = Taken.Nobody
    strip.firm = false
    // Caught on the way. The finger holds the strip and nothing under it notices.
    val caught = strip.moving && abs(strip.at - strip.at.roundToInt()) > .015f && !blocked()
    if (caught) { first.consume(); strip.hold(); begin() }
    // The same touch again, now that the rows and faces under it have had their say.
    awaitPointerEvent(PointerEventPass.Main)
    // Along the edges of the glass a pull is the phone's own way back.
    if (blocked() || !caught && first.position.x !in edges()) return@awaitEachGesture
    var alone = strip.taken == Taken.Nobody
    var dragging = caught
    var fingers = 1
    var origin = first.position
    var x = origin.x
    var raw = strip.at
    val speed = VelocityTracker()
    var ended = false
    try {
        while (true) {
            val event = awaitPointerEvent(if (dragging) PointerEventPass.Initial else PointerEventPass.Main)
            val down = event.changes.filter { it.pressed }
            // The phone taking the gesture away arrives as fingers that went up and are used up already.
            if (down.isEmpty()) {
                ended = event.changes.none { it.isConsumed }
                // The last stretch of a quick finger may come only with its end.
                if (dragging && ended && fingers == 1) { raw -= (event.changes[0].position.x - x) / size.width; strip.pull(raw) }
                // A finger that rests before it lets go has thrown nothing. Resting sends no events, so the end tells.
                speed.addPosition(event.changes[0].uptimeMillis, Offset(raw * size.width, 0f))
                break
            }
            val middle = down.fold(Offset.Zero) { sum, it -> sum + it.position } / down.size.toFloat()
            if (down.size != fingers) {
                // Another finger moves the middle, not the screen.
                fingers = down.size
                origin = middle
                x = middle.x
                speed.resetTracking()
                if (dragging) event.changes.forEach { it.consume() }
                continue
            }
            if (!dragging) {
                if (fingers == 1 && (!alone || down[0].isConsumed)) { alone = false; continue }
                if (fingers > 2 || fingers == 2 && strip.taken == Taken.Face || blocked()) return@awaitEachGesture
                val d = middle - origin
                val slop = if (strip.firm && fingers == 1) 30.dp.toPx() else viewConfiguration.touchSlop * 1.3f
                if (abs(d.x) > slop && abs(d.x) > 1.25f * abs(d.y)) {
                    dragging = true
                    strip.hold()
                    raw = strip.at
                    // Only what it takes to tell a drag from a tap is held back. A fast finger is further than that already.
                    x = origin.x + sign(d.x) * slop
                    begin()
                } else {
                    if (fingers == 1 && abs(d.y) > viewConfiguration.touchSlop * 1.2f) alone = false
                    continue
                }
            }
            raw -= (middle.x - x) / size.width
            x = middle.x
            event.changes.forEach { it.consume() }
            strip.pull(raw)
            speed.addPosition(event.changes[0].uptimeMillis, Offset(raw * size.width, 0f))
        }
    } finally {
        // Without a throw where the gesture was taken away.
        if (dragging) drop(if (ended) (speed.calculateVelocity().x / size.width).let { if (it.isNaN()) 0f else it } else 0f)
    }
}

/** The dip can be taken along the bar as well. It comes under the finger and stays there. [spot] tells the place at a point. */
internal suspend fun PointerInputScope.leads(strip: Strip, spot: (Float) -> Float, begin: () -> Unit, drop: (Int) -> Unit) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() } ?: return@awaitEachGesture
    strip.hold()
    begin()
    val gap = strip.at - spot(start.position.x)
    var gone = 0f
    try {
        horizontalDrag(start.id) {
            gone += abs(it.positionChange().x)
            it.consume()
            strip.pull(spot(it.position.x) + gap * exp(-gone / 36.dp.toPx()))
        }
    } finally { drop(strip.aim(0f)) }
}

/**
 * One screen of the strip at [place]. Out of sight it stays composed but is neither placed nor drawn, and nobody reads it
 * out. On the way it is moved as a finished picture, without composing or measuring anything.
 */
@Composable
internal fun Screen(strip: Strip, place: Int, here: Boolean, content: @Composable () -> Unit) {
    val near by remember(strip, place) { derivedStateOf { abs(place - strip.at) < 1f } }
    val made = remember { booleanArrayOf(false) }
    Box(Modifier.fillMaxSize().then(if (here) Modifier else Modifier.clearAndSetSemantics {}).layout { inner, limits ->
        // Measured once to be ready. After that a screen out of sight costs nothing, also while the keyboard comes and goes.
        val it = if (near || !made[0]) inner.measure(limits) else null
        made[0] = true
        layout(limits.maxWidth, limits.maxHeight) {
            if (it != null) {
                val x = ((place - strip.at) * it.width).roundToInt()
                if (abs(x) < it.width) it.placeWithLayer(x, 0)
            }
        }
    }) { CompositionLocalProvider(LocalHere provides here, content) }
}
