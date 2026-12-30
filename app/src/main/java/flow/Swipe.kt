package flow

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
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

/**
 * One finger on one row, in dp. The first clear movement decides whether it belongs to the row or to the page that
 * scrolls, and that never changes later. Only the place at release counts.
 */
class RowPull(private val slop: Float) {
    var pulling = false
        private set
    /** The movement belongs to the page, or was too slanted to be meant. */
    var lost = false
        private set
    var armed: Motion? = null
        private set
    /** How far the row stands from its place. Past the armed point it follows with resistance. */
    var shift = 0f
        private set

    fun move(x: Float, y: Float) {
        if (lost) return
        if (!pulling) {
            if (max(abs(x), abs(y)) <= slop) return
            if (abs(x) < 1.5f * abs(y)) { lost = true; return }
            pulling = true
        }
        val way = if (x > 0) Motion.Right else Motion.Left
        armed = way.takeIf { abs(x) >= (if (armed == way) ROW_DISARM_DP else ROW_ARM_DP) && abs(x) >= 1.25f * abs(y) }
        val far = (abs(x) - slop).coerceAtLeast(0f)
        val firm = ROW_ARM_DP - slop
        shift = sign(x) * if (far <= firm) far else firm + (far - firm) * .3f
    }
}

/** Where a row stands now, in pixels of the glass. */
@Stable
class Slide {
    var shift by mutableFloatStateOf(0f)
    var armed by mutableStateOf<Motion?>(null)
    internal var home: Job? = null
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
        awaitEachGesture {
            // The tap of the row has already claimed the touch. It gives way as soon as the pull takes the movement.
            val down = awaitFirstDown(requireUnconsumed = false)
            val start = down.position
            // Along the edges of the glass a pull is the phone's own way back.
            val x = place[0]?.takeIf { it.isAttached }?.localToRoot(start)?.x ?: return@awaitEachGesture
            if (x < edges.getLeft(screen, direction) || x > glass - edges.getRight(screen, direction)) return@awaitEachGesture
            val pull = RowPull(viewConfiguration.touchSlop / this.density)
            var chosen: Motion? = null
            try {
                while (true) {
                    val change = awaitPointerEvent().changes.singleOrNull() ?: break
                    if (change.id != down.id || change.isConsumed || lifecycle.currentState != Lifecycle.State.RESUMED) break
                    val d = change.position - start
                    pull.move(d.x / this.density, d.y / this.density)
                    if (pull.lost) break
                    if (pull.pulling) {
                        change.consume()
                        slide.home?.cancel()
                        slide.shift = pull.shift * this.density
                        if (pull.armed != null && pull.armed != slide.armed && vibrate) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        slide.armed = pull.armed
                    }
                    if (!change.pressed) { chosen = pull.armed; break }
                }
            } finally {
                if (pull.pulling) {
                    if (chosen == null) slide.armed = null
                    slide.home = scope.launch {
                        // No overshoot: past its place the row would show the color of the other side.
                        animate(slide.shift, 0f, animationSpec = spring(1f, 420f)) { value, _ -> slide.shift = value }
                        slide.shift = 0f
                        slide.armed = null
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

/** The color, the sign and the name of the action, in the space that the row leaves free. */
@Composable
fun BoxScope.Behind(slide: Slide, swipe: Swipe) {
    val open by remember(slide) { derivedStateOf { slide.shift != 0f } }
    if (!open) return
    val look = LocalLook.current
    val right by remember(slide) { derivedStateOf { slide.shift > 0f } }
    val action = swipe.at(if (right) Motion.Right else Motion.Left)
    val tone = look.tone(action)
    val full by animateFloatAsState(if (slide.armed != null) 1f else 0f, spring(.8f, 700f), label = "armed")
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(Modifier.matchParentSize().clearAndSetSemantics {}.drawWithContent {
            val wide = (abs(slide.shift) - 6.dp.toPx()).coerceAtLeast(0f)
            val from = if (right) 0f else size.width - wide
            val inset = 4.dp.toPx()
            val high = size.height - 2 * inset
            val round = CornerRadius(minOf(18.dp.toPx(), wide / 2))
            drawRoundRect(lerp(tone.pale, tone.glow, .3f * full), Offset(from, inset), Size(wide, high), round, alpha = (wide / 28.dp.toPx()).coerceAtMost(1f))
            clipRect(from, inset, from + wide, inset + high) { this@drawWithContent.drawContent() }
        }) {
            Column(Modifier.align(if (right) Alignment.CenterStart else Alignment.CenterEnd).width(76.dp).graphicsLayer {
                val wide = abs(slide.shift) - 6.dp.toPx()
                translationX = (wide - size.width) / 2 * if (right) 1 else -1
                val near = ((wide - 20.dp.toPx()) / 46.dp.toPx()).coerceIn(0f, 1f)
                alpha = near
                scaleX = .8f + .2f * near + .05f * full
                scaleY = scaleX
            }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(32.dp).drawBehind {
                    drawCircle(look.card, alpha = .8f)
                    drawCircle(Brush.verticalGradient(listOf(tone.top, tone.low)), alpha = full.coerceIn(0f, 1f))
                }.border(1.dp, look.edge, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(action.glyph(), null, Modifier.size(17.dp), tint = lerp(tone.ink, Color.White, full.coerceIn(0f, 1f)))
                }
                Text(stringResource(action.label), Modifier.padding(top = 2.dp), color = tone.ink, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1, softWrap = false)
            }
        }
    }
}
