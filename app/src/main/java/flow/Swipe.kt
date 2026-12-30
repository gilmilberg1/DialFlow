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

/** Where a row stands now, in pixels of the glass. Read only while drawing, so a pull never composes anything. */
@Stable
class Slide {
    var shift by mutableFloatStateOf(0f)
    var armed: Motion? = null
    /** The small jump of the sign when the pull arms. */
    val pop = Animatable(0f)
    internal var home: Job? = null
}

/** From the capsule at rest, 0, to the bubble with its bridge, 1, after [way] dp. It follows the finger and has no step. */
fun swell(way: Float) = (abs(way) / 44f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

/** How much of its color the travelling row has taken after [way] dp. 1 is what the drawing shows, the armed point lies a little beyond. */
fun tint(way: Float) = (abs(way) / 59f).coerceIn(0f, 1.35f)

/**
 * A strip with a round end, joined by a soft neck. The strip is 2 [q] high and ends at [tail], the round end has the radius
 * [r] around [x]. Where both are equally high this is a plain capsule, so the shape grows out of it without a jump.
 */
fun Path.bridge(tail: Float, x: Float, y: Float, q: Float, r: Float, f: Float) {
    val side = if (x > tail) 1f else -1f
    val d = sqrt(((r + f) * (r + f) - (q + f) * (q + f)).coerceAtLeast(0f))
    val angle = Math.toDegrees(atan2(q + f, d).toDouble()).toFloat()
    // Written for a round end on the right, and mirrored for the other side.
    fun arc(at: Float, high: Float, radius: Float, start: Float, sweep: Float) =
        arcTo(Rect(Offset(x + side * at, high), radius), if (side > 0) start else 180f - start, side * sweep, false)
    val end = side * (tail - x) + q
    rewind()
    moveTo(x + side * end, y - q)
    lineTo(x - side * d, y - q)
    arc(-d, y - q - f, f, 90f, angle - 90f)
    arc(0f, y, r, 180f + angle, 360f - 2 * angle)
    arc(-d, y + q + f, f, -angle, angle - 90f)
    lineTo(x + side * end, y + q)
    arc(end, y, q, 90f, 180f)
    close()
}

/** The signs of the actions, ready to draw. One set serves every row, so that nothing is prepared when a pull begins. */
class Signs(val icons: Map<Action, Painter>)
val LocalSigns = staticCompositionLocalOf<Signs?> { null }

@Composable
fun rememberSigns(): Signs {
    val icons = listOf(Action.Call, Action.Chat, Action.Sms).associateWith { rememberVectorPainter(it.glyph()) }
    return remember(icons) { Signs(icons) }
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
    return keeps().onPlaced { place[0] = it }.pointerInput(glass, direction) {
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
                    val wide = size.width + 40 * this@awaitEachGesture.density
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

/** What lies beside a row. It decides where a pulled row goes: over the edge of the glass, or away inside its own space. */
enum class Beside { Glass, Letters, Card }

/** What the parts of a row do while it travels. All of it happens while drawing. */
class Travel(val moves: Modifier, val body: Modifier, val text: Modifier, val call: Modifier, val disc: () -> Float)

private const val THIN = 6.4f

/**
 * A row stuck to the finger. At rest it is a capsule. As the pull begins its strip gets thinner and the end with the picture
 * stays behind as a bubble on a bridge, a second bubble with the sign of the action opens where the row was, and the color
 * runs along the whole length. Letting go turns it back into the capsule. A pull composes nothing and measures nothing.
 * [face] says whether the row begins with a picture, [press] is the color of a touch.
 */
@Composable
fun Pulled(swipe: Swipe?, modifier: Modifier = Modifier, beside: Beside = Beside.Glass, face: Boolean = true, press: () -> Color = { Color.Transparent }, row: @Composable (Travel) -> Unit) {
    val slide = remember { Slide() }
    val signs = LocalSigns.current ?: rememberSigns()
    val look = LocalLook.current
    val left = swipe?.left
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val touch by rememberUpdatedState(press)
    val screen = LocalDensity.current.density
    val travel = remember(slide, look, left, rtl, face, screen) {
        val paint = Paint()
        Travel(
            moves = Modifier.graphicsLayer { translationX = slide.shift },
            body = Modifier.drawWithCache {
                val r = size.height / 2
                val fill = if (look.dark) listOf(lerp(look.card, Color.White, .055f), look.card) else listOf(Color.White, Color(0xfffaf9f6))
                val white = Brush.verticalGradient(fill)
                val rim = Stroke(1.dp.toPx())
                val edge = if (look.dark) look.edge.copy(alpha = .7f) else look.edge
                val soft = Paint().asFrameworkPaint().apply {
                    isAntiAlias = true
                    color = fill[1].toArgb()
                    setShadowLayer(7.dp.toPx(), 0f, 2.4.dp.toPx(), look.shadow.copy(alpha = if (look.dark) .45f else .13f).toArgb())
                }
                // Rich beside the sign, softer at the other end. Laid over the white, so one brush serves every strength.
                fun color(action: Action, right: Boolean) = look.tone(action).let { (if (right) 0f else size.width).let { x ->
                    Brush.horizontalGradient(listOf(it.top.copy(alpha = .46f), it.glow.copy(alpha = .30f)), startX = x, endX = size.width - x) } }
                val tints = left?.let { color(Action.Call, true) to color(it, false) }
                val path = Path()
                val head = if (rtl) size.width - r else r
                val tail = if (rtl) 0f else size.width
                onDrawBehind {
                    val shift = slide.shift
                    if (shift == 0f) {
                        // The blurred shadow of a round rectangle is one the graphics chip keeps ready, so many rows cost little.
                        drawIntoCanvas { it.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, soft) }
                        drawRoundRect(white, cornerRadius = CornerRadius(r))
                        drawRoundRect(edge, cornerRadius = CornerRadius(r), style = rim)
                        val c = touch()
                        if (c.alpha > 0f) drawRoundRect(c, cornerRadius = CornerRadius(r))
                    } else {
                        val way = shift / density
                        val q = r - THIN.dp.toPx() * swell(way)
                        path.bridge(tail, if (face) head else if (rtl) size.width - q else q, r, q, if (face) r else q, 27.dp.toPx())
                        drawIntoCanvas {
                            it.nativeCanvas.drawRoundRect(0f, r - q, size.width, r + q, q, q, soft)
                            if (face) it.nativeCanvas.drawCircle(head, r, r, soft)
                        }
                        drawPath(path, white)
                        if (tints != null) drawPath(path, if (shift > 0) tints.first else tints.second, alpha = tint(way).coerceAtMost(1f))
                        if (tints != null && tint(way) > 1f) drawPath(path, if (shift > 0) tints.first else tints.second, alpha = tint(way) - 1f)
                        drawPath(path, edge, style = rim)
                    }
                }
            },
            // Grey and red turn to ink on the color.
            text = Modifier.drawWithContent {
                val t = tint(slide.shift / density).coerceAtMost(1f)
                if (t == 0f) return@drawWithContent drawContent()
                val ink = look.ink
                paint.colorFilter = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(1 - t, 0f, 0f, 0f, ink.red * 255 * t, 0f, 1 - t, 0f, 0f, ink.green * 255 * t,
                    0f, 0f, 1 - t, 0f, ink.blue * 255 * t, 0f, 0f, 0f, 1f, 0f)))
                drawIntoCanvas { it.saveLayer(Rect(Offset.Zero, size), paint); drawContent(); it.restore() }
            },
            // Pulled towards the call, the button of the row gives way to the sign that opens beside it.
            call = Modifier.graphicsLayer { alpha = if ((slide.shift > 0) == rtl && slide.shift != 0f) (1f - abs(slide.shift) / density / 22f).coerceAtLeast(0f) else 1f },
            disc = { 1f - swell(slide.shift / screen) }
        )
    }
    Box(modifier.fillMaxWidth().pulls(slide, swipe).drawWithCache {
        val r = size.height / 2
        class Lane(action: Action, val right: Boolean) {
            val tone = look.tone(action)
            val near = lerp(tone.top, tone.low, if (look.dark) .6f else .38f)
            val far = if (look.dark) lerp(tone.low, look.canvas, .2f) else lerp(tone.top, tone.glow, .6f)
            val brush = (if (right) 0f else size.width).let { Brush.horizontalGradient(0f to near, .9f to far, startX = it, endX = size.width - it) }
            val icon = signs.icons.getValue(action)
            val side = (if (action == Action.Chat) 29 else 27).dp.toPx()
        }
        val lanes = left?.let { Lane(Action.Call, true) to Lane(it, false) }
        val light = Brush.verticalGradient(listOf(Color.White.copy(alpha = if (look.dark) .12f else .34f), Color.Transparent), 0f, size.height * .62f)
        val white = ColorFilter.tint(Color.White)
        val path = Path()
        // The space a row may use when something stands beside it: its own round end there, and no end towards the glass.
        val space = if (beside == Beside.Glass) null else Path().apply {
            val far = if (beside == Beside.Letters) 60.dp.toPx() else 0f
            addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r)))
            if (far > 0f) addRect(if (rtl) Rect(r, -far, size.width + far, size.height + far) else Rect(-far, -far, size.width - r, size.height + far))
        }
        onDrawWithContent {
            val shift = slide.shift
            if (shift == 0f || lanes == null) return@onDrawWithContent drawContent()
            fun paint() {
                val lane = if (shift > 0) lanes.first else lanes.second
                val way = shift / density
                val m = swell(way)
                val q = r - THIN.dp.toPx() * m
                val round = r - 2.dp.toPx() * m
                if (lane.right) path.bridge(size.width, round, r, q, round, 27.dp.toPx()) else path.bridge(0f, size.width - r, r, q, r, 27.dp.toPx())
                drawPath(path, lane.brush, alpha = (abs(way) / 6f).coerceAtMost(1f))
                drawPath(path, light)
                // The sign stands in the middle of the space that is free, up to the middle of its bubble, and is never larger than it.
                val free = abs(shift)
                val grown = ((free - 14.dp.toPx()) / 36.dp.toPx()).coerceIn(0f, 1f)
                if (grown > 0f) {
                    val x = minOf(round, free / 2).let { if (lane.right) it else size.width - it }
                    val side = lane.side * (.45f + .55f * grown + .16f * slide.pop.value)
                    translate(x - side / 2, r - side / 2) { with(lane.icon) { draw(Size(side, side), grown, white) } }
                }
                drawContent()
            }
            if (space == null) paint() else clipPath(space) { paint() }
        }
    }) { row(travel) }
}
