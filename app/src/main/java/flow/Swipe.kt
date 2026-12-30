package flow

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipPath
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

/** How much of the row the color covers, from none to edge to edge. It runs ahead of the finger and closes the last bit when the pull arms. */
fun spread(progress: Float, full: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    return (.84f * p.pow(1.2f)).let { it + (1f - it) * full.coerceIn(0f, 1f) }
}

/** Where a row stands now, in pixels of the glass. */
@Stable
class Slide {
    var shift by mutableFloatStateOf(0f)
    var armed by mutableStateOf<Motion?>(null)
    /** The pull that arms, as the row shows it. */
    internal var firm = 1f
    internal var home: Job? = null
    val progress get() = (abs(shift) / firm).coerceAtMost(1f)

    /**
     * How far the content moves aside. Away from the face it makes room for the sign. Towards the face there is no room:
     * it only gives a little, so that picture and name stay in sight while the color passes under them.
     */
    fun content(rtl: Boolean, room: Float) = if ((shift > 0) == rtl) sign(shift) * room * (1 - exp(-abs(shift) / (3 * room))) else shift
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
                        slide.firm = ROW_ARM_DP * this.density - viewConfiguration.touchSlop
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
                        // What was chosen stays in full color for a moment. Then everything closes the way it opened.
                        if (chosen != null) delay(110)
                        slide.armed = null
                        // No overshoot: past its place the row would show the color of the other side.
                        animate(slide.shift, 0f, animationSpec = spring(1f, 320f)) { value, _ -> slide.shift = value }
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
 * A row that opens in color along its whole length. The strip starts at the side being uncovered and passes under the
 * content, with the sign and the name of the action growing inside it. [row] gets what moves the content aside, and the
 * opacity of what stands at its far end, where the sign may need the place.
 */
@Composable
fun Pulled(swipe: Swipe?, modifier: Modifier = Modifier, row: @Composable (Modifier, Modifier) -> Unit) {
    val slide = remember { Slide() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val look = LocalLook.current
    val covered by remember(slide) { derivedStateOf { slide.progress > .45f } }
    val lit by animateFloatAsState(if (covered) 1f else 0f, tween(150), label = "lit")
    Box(modifier.fillMaxWidth().pulls(slide, swipe).graphicsLayer { clip = slide.shift != 0f; shape = RoundedCornerShape(18.dp) }) {
        if (swipe != null) Behind(slide, swipe)
        // Quiet and red text would drown in the color, so it takes the ink of the page while it lies on it.
        CompositionLocalProvider(LocalLook provides if (lit == 0f) look else look.copy(muted = lerp(look.muted, look.ink, lit), missed = lerp(look.missed, look.ink, lit),
            accent = lerp(look.accent, look.ink, lit))) {
            row(Modifier.graphicsLayer { translationX = slide.content(rtl, 10.dp.toPx()) },
                Modifier.graphicsLayer { alpha = if (slide.shift != 0f && (slide.shift > 0) == rtl) (1f - 6f * slide.progress).coerceAtLeast(0f) else 1f })
        }
    }
}

@Composable
private fun BoxScope.Behind(slide: Slide, swipe: Swipe) {
    val open by remember(slide) { derivedStateOf { slide.shift != 0f } }
    if (!open) return
    val look = LocalLook.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val right by remember(slide) { derivedStateOf { slide.shift > 0f } }
    val action = swipe.at(if (right) Motion.Right else Motion.Left)
    val tone = look.tone(action)
    val full by animateFloatAsState(if (slide.armed != null) 1f else 0f, spring(.9f, 520f), label = "armed")
    // One wave of light from the sign when the pull arms.
    val bloom = remember { Animatable(1f) }
    LaunchedEffect(slide.armed) { if (slide.armed != null) { bloom.snapTo(0f); bloom.animateTo(1f, tween(460, easing = LinearOutSlowInEasing)) } }
    // Rich where the sign stands, lighter under the name.
    val near = if (look.dark) tone.low else lerp(tone.top, tone.low, .55f)
    val far = if (look.dark) lerp(tone.low, look.canvas, .35f) else lerp(tone.top, tone.glow, .5f)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(Modifier.matchParentSize().clearAndSetSemantics {}.drawWithContent {
            val p = slide.progress
            val wide = maxOf(size.width * spread(p, full), minOf(abs(slide.shift) + 6.dp.toPx(), size.width))
            val from = if (right) 0f else size.width - wide
            val side = CornerRadius(18.dp.toPx())
            // The front is round like a drop while it travels, and takes the shape of the row at its end.
            val tip = (size.height / 2).let { CornerRadius(minOf(it + (18.dp.toPx() - it) * full.coerceIn(0f, 1f), wide / 2)) }
            val shape = Path().apply {
                addRoundRect(if (right) RoundRect(from, 0f, from + wide, size.height, side, tip, tip, side) else RoundRect(from, 0f, from + wide, size.height, tip, side, side, tip))
            }
            clipPath(shape) {
                val start = if (right) 0f else size.width
                drawRect(Brush.horizontalGradient(0f to near, .85f to far, startX = start, endX = size.width - start), alpha = .72f + .28f * p)
                // A soft light along the top, as on the glass of the bridge.
                drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = if (look.dark) .10f else .26f), Color.Transparent), 0f, size.height * .6f))
                val b = bloom.value
                if (b < 1f) {
                    val at = Offset(if (right) 44.dp.toPx() else size.width - 44.dp.toPx(), size.height / 2)
                    val reach = 24.dp.toPx() + size.width * b
                    drawCircle(Brush.radialGradient(0f to Color.Transparent, .7f to Color.White.copy(alpha = .38f * (1f - b)), 1f to Color.Transparent, center = at, radius = reach), reach, at)
                }
                this@drawWithContent.drawContent()
            }
        }) {
            Column(Modifier.align(if (right) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 6.dp).width(76.dp).graphicsLayer {
                val grown = ((slide.progress - .17f) / .45f).coerceIn(0f, 1f)
                alpha = grown
                // On the face's side the sign stands in the middle of the space that is free so far, never under the picture.
                if (right != rtl) translationX = (44.dp.toPx() - ((abs(slide.shift) + 8.dp.toPx()) / 2).coerceAtMost(44.dp.toPx())) * if (right) -1 else 1
                scaleX = .6f + .4f * grown + .08f * sin(PI.toFloat() * bloom.value)
                scaleY = scaleX
            }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(33.dp).background(Color.White.copy(alpha = .94f), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(action.glyph(), null, Modifier.size(19.dp), tint = lerp(tone.low, Color.Black, .22f))
                }
                Text(stringResource(action.label), Modifier.padding(top = 2.dp), color = tone.tipInk, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 1, softWrap = false)
            }
        }
    }
}
