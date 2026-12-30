package flow

import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*
import kotlin.math.*

/** Pull of the finger that arms a row, and the shorter one below which it lets go again, in dp. */
const val ROW_ARM_DP = 84f
const val ROW_DISARM_DP = 70f

/** Whether the owner wants vibration. Rows live far from the options. */
val LocalVibrate = staticCompositionLocalOf { true }

/**
 * What pulling a row does. Right calls, left does [left]. The sides are those of the glass, in every language.
 * The left side differs from the favorites ring on purpose: the owner asked for WhatsApp there.
 */
class Swipe(val left: Action, val act: (Action) -> Unit) {
    fun at(way: Motion) = if (way == Motion.Right) Action.Call else left
}

/** WhatsApp for whoever has it. A message for everyone else, and for a number nobody can know it of. */
fun swipe(chats: Boolean, act: (Action) -> Unit) = Swipe(if (chats) Action.Chat else Action.Sms, act)

/** Finger speed that counts as a flick, in dp per second, and the way it must have gone at least, in dp. */
const val FLICK = 1000f
const val FLICK_WAY = 32f

/**
 * One finger on one row, in dp. The first clear movement decides whether it belongs to the row or to the page that
 * scrolls, and that never changes later. From then on the row is stuck to the finger, one to one in both directions.
 * [from] is where the row stood when it was caught, for a row that was still on its way home.
 */
class RowPull(private val slop: Float, private val from: Float = 0f) {
    var pulling = false
        private set
    /** The movement belongs to the page, or was too slanted to be meant. */
    var lost = false
        private set
    var armed: Motion? = null
        private set
    /** How far the row stands from its place. */
    var shift = from
        private set
    private var start = 0f
    private var level = false

    fun move(x: Float, y: Float) {
        if (lost) return
        if (!pulling) {
            if (max(abs(x), abs(y)) <= slop) return
            if (abs(x) < 1.5f * abs(y)) { lost = true; return }
            pulling = true
            start = sign(x) * slop
        }
        shift = from + x - start
        val way = if (shift > 0) Motion.Right else Motion.Left
        level = abs(x) >= 2f * abs(y)
        armed = way.takeIf { abs(shift) + slop >= (if (armed == way) ROW_DISARM_DP else ROW_ARM_DP) && abs(shift) >= 1.25f * abs(y) }
    }

    /** What letting go at [speed] dp per second means. A quick flick arms by itself, a quick one backwards takes it all back. */
    fun release(speed: Float): Motion? {
        if (!pulling) return null
        val way = if (shift > 0) Motion.Right else Motion.Left
        val along = speed * sign(shift)
        return when {
            along < -FLICK * .6f -> null
            armed != null -> armed
            along >= FLICK && abs(shift) + slop >= FLICK_WAY && level -> way
            else -> null
        }
    }
}

/** How strongly the whole row is colored, from the first movement to the armed point. No step anywhere on the way. */
fun tint(progress: Float): Float = progress.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

/** Where a row stands now, in pixels of the glass. Read only while drawing, so a pull never composes anything. */
@Stable
class Slide {
    var shift by mutableFloatStateOf(0f)
    var armed: Motion? = null
    /** The small jump of the sign when the pull arms. */
    val pop = Animatable(0f)
    internal var home: Job? = null
}

/** Signs and names of the actions, ready to draw. One set serves every row, so that nothing is prepared when a pull begins. */
class Signs(val icons: Map<Action, Painter>, val names: Map<Action, TextLayoutResult>)
val LocalSigns = staticCompositionLocalOf<Signs?> { null }

@Composable
fun rememberSigns(): Signs {
    val actions = listOf(Action.Call, Action.Chat, Action.Sms)
    val icons = actions.associateWith { rememberVectorPainter(it.glyph()) }
    val names = actions.associateWith { stringResource(it.label) }
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 16.sp)
    return remember(names, measurer, style, LocalDensity.current) { Signs(icons, names.mapValues { measurer.measure(it.value, style, maxLines = 1, softWrap = false) }) }
}

/** Reads the finger. It sits on the place of the row and not on the row itself, which moves. */
@Composable
fun Modifier.pulls(slide: Slide, swipe: Swipe?): Modifier {
    val now by rememberUpdatedState(swipe)
    val vibrate by rememberUpdatedState(LocalVibrate.current)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val haptic = LocalHapticFeedback.current
    val screen = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val edges = WindowInsets.systemGestures
    val glass = LocalWindowInfo.current.containerSize.width
    val scope = rememberCoroutineScope()
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    if (swipe == null) return this
    return onPlaced { place[0] = it }.pointerInput(glass, direction) {
        val speed = VelocityTracker()
        awaitEachGesture {
            // The tap of the row has already claimed the touch. It gives way as soon as the pull takes the movement.
            val down = awaitFirstDown(requireUnconsumed = false)
            val start = down.position
            // Along the edges of the glass a pull is the phone's own way back.
            val x = place[0]?.takeIf { it.isAttached }?.localToRoot(start)?.x ?: return@awaitEachGesture
            if (x < edges.getLeft(screen, direction) || x > glass - edges.getRight(screen, direction)) return@awaitEachGesture
            var pull = RowPull(viewConfiguration.touchSlop / this.density)
            var chosen: Motion? = null
            speed.resetTracking()
            speed.addPointerInputChange(down)
            fun pulse() { if (vibrate) haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
            try {
                while (true) {
                    val change = awaitPointerEvent().changes.singleOrNull() ?: break
                    if (change.id != down.id || change.isConsumed || lifecycle.currentState != Lifecycle.State.RESUMED) break
                    speed.addPointerInputChange(change)
                    val d = change.position - start
                    if (!pull.pulling && slide.shift != 0f) {
                        // Caught on its way home: it goes on from where it stands.
                        pull = RowPull(viewConfiguration.touchSlop / this.density, slide.shift / this.density)
                    }
                    pull.move(d.x / this.density, d.y / this.density)
                    if (pull.lost) break
                    if (pull.pulling) {
                        change.consume()
                        slide.home?.cancel()
                        slide.shift = pull.shift * this.density
                        if (pull.armed != null && pull.armed != slide.armed) {
                            pulse()
                            scope.launch { slide.pop.snapTo(1f); slide.pop.animateTo(0f, spring(.55f, 420f)) }
                        }
                        slide.armed = pull.armed
                    }
                    if (!change.pressed) {
                        chosen = pull.release(speed.calculateVelocity().x / this.density)
                        if (chosen != null && pull.armed == null) pulse()
                        break
                    }
                }
            } finally {
                if (pull.pulling) {
                    slide.armed = null
                    val v = speed.calculateVelocity().x.let { if (it.isNaN()) 0f else it }
                    val wide = size.width.toFloat()
                    val way = chosen
                    slide.home = scope.launch {
                        // What was chosen leaves in its own direction, at least as fast as the finger. Then the row comes back calmly.
                        if (way != null) {
                            val out = if (way == Motion.Right) wide else -wide
                            animate(slide.shift, out, if (v * out > 0) v else 0f, spring(1f, 520f, 2f)) { value, _ -> slide.shift = value.coerceIn(-wide, wide) }
                            slide.shift = out
                            animate(out, 0f, 0f, spring(1f, 190f, 1f)) { value, _ -> slide.shift = value }
                        } else {
                            // On at the finger's speed, and never past its place, where the color of the other side would show.
                            val from = slide.shift
                            animate(from, 0f, v, spring(1f, 420f, 1f)) { value, _ -> slide.shift = if (value * from > 0) value else 0f }
                        }
                        slide.shift = 0f
                    }
                }
            }
            chosen?.let { way -> now?.run { act(at(way)) } }
        }
    }
}

/** The same two actions for screen readers. */
@Composable
fun Modifier.offers(swipe: Swipe?): Modifier {
    if (swipe == null) return this
    val call = stringResource(Action.Call.label)
    val left = stringResource(swipe.left.label)
    return semantics {
        customActions = listOf(CustomAccessibilityAction(call) { swipe.act(Action.Call); true }, CustomAccessibilityAction(left) { swipe.act(swipe.left); true })
    }
}

/**
 * A row stuck to the finger. The space it leaves shows the action's color with its sign and name, and the whole length of
 * the row takes the same color little by little, until at the armed point both are one. Everything happens while drawing:
 * a pull composes nothing and measures nothing. [row] gets what moves it.
 */
@Composable
fun Pulled(swipe: Swipe?, modifier: Modifier = Modifier, row: @Composable (Modifier) -> Unit) {
    val slide = remember { Slide() }
    val signs = LocalSigns.current ?: rememberSigns()
    val look = LocalLook.current
    val left = swipe?.left
    val moves = remember(slide) { Modifier.graphicsLayer { translationX = slide.shift } }
    Box(modifier.fillMaxWidth().pulls(slide, swipe).graphicsLayer { clip = slide.shift != 0f; shape = rowShape }.drawWithCache {
        class Side(val action: Action, val right: Boolean) {
            val tone = look.tone(action)
            // Rich where the sign stands, lighter under the name.
            val near = if (look.dark) tone.low else lerp(tone.top, tone.low, .55f)
            val far = if (look.dark) lerp(tone.low, look.canvas, .35f) else lerp(tone.top, tone.glow, .5f)
            val brush = (if (right) 0f else size.width).let { Brush.horizontalGradient(0f to near, .85f to far, startX = it, endX = size.width - it) }
            val ink = lerp(tone.low, Color.Black, .22f).let(ColorFilter::tint)
        }
        val sides = if (left == null) null else Side(Action.Call, true) to Side(left, false)
        val light = Brush.verticalGradient(listOf(Color.White.copy(alpha = if (look.dark) .10f else .26f), Color.Transparent), 0f, size.height * .6f)
        val round = CornerRadius(18.dp.toPx())
        val firm = (ROW_ARM_DP - 8f).dp.toPx()
        val spot = 44.dp.toPx()
        onDrawBehind {
            val shift = slide.shift
            if (shift == 0f || sides == null) return@onDrawBehind
            val side = if (shift > 0) sides.first else sides.second
            val wide = abs(shift).coerceAtMost(size.width)
            val from = if (side.right) 0f else size.width - wide
            val p = wide / firm
            drawRoundRect(side.brush, cornerRadius = round, alpha = tint(p))
            drawRoundRect(side.brush, Offset(from, 0f), Size(wide, size.height), round, alpha = (p * 4).coerceAtMost(1f))
            drawRoundRect(light, cornerRadius = round, alpha = tint(p))
            // The sign stands in the middle of the space that is free, up to its place.
            val grown = ((wide - 18.dp.toPx()) / 38.dp.toPx()).coerceIn(0f, 1f)
            if (grown == 0f) return@onDrawBehind
            val name = signs.names.getValue(side.action)
            val x = minOf(spot, wide / 2).let { if (side.right) it else size.width - it }
            val disc = 16.5.dp.toPx()
            val high = 2 * disc + 2.dp.toPx() + name.size.height
            val top = (size.height - high) / 2
            scale(.6f + .4f * grown + .14f * slide.pop.value, Offset(x, size.height / 2)) {
                drawCircle(Color.White, disc, Offset(x, top + disc), .94f * grown)
                val icon = 19.dp.toPx()
                translate(x - icon / 2, top + disc - icon / 2) { with(signs.icons.getValue(side.action)) { draw(Size(icon, icon), grown, side.ink) } }
                drawText(name, side.tone.tipInk, Offset(x - name.size.width / 2f, top + 2 * disc + 2.dp.toPx()), grown)
            }
        }
    }) { row(moves) }
}

private val rowShape = RoundedCornerShape(18.dp)
