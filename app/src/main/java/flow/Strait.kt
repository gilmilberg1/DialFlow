package flow

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlin.math.*
import kotlinx.coroutines.launch

/**
 * The two ends of the drop inside the strait, from 0 to 1, at the way [at] between both sides. The end in front leaves
 * first and the other one follows, so the drop stretches on its way and is itself again on arrival.
 */
fun drop(at: Float): Pair<Float, Float> {
    val t = at.coerceIn(0f, 1f)
    fun ease(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    // Beyond both ends, for a finger that pulls on and a spring that settles.
    val over = at - t
    return ease((t - .28f) / .72f) + over to ease(t / .72f) + over
}

/** Two heights as one soft line: where both are nearly equal the outline runs through a neck of [soft]. */
fun melt(a: Float, b: Float, soft: Float): Float {
    if (soft <= 0f) return max(a, b)
    val near = (soft - abs(a - b)).coerceAtLeast(0f) / soft
    return max(a, b) + near * near * soft / 4
}

/** Half the height at [x] of a capsule between [from] and [to]. Outside of it the distance, below zero. */
private fun cap(x: Float, from: Float, to: Float, r: Float): Float {
    if (x < from) return x - from
    if (x > to) return to - x
    val d = when { x < from + r -> from + r - x; x > to - r -> x - to + r; else -> 0f }
    return sqrt((r * r - d * d).coerceAtLeast(0f))
}

/**
 * All calls or only the missed ones. A slim strait of glass, and in it one raised drop that belongs to the chosen side. It
 * flows across like the dip of the bottom bar: it stretches, narrows in the middle, takes the red of the missed side on
 * its way and settles. [at] runs from 0, everything, to 1, missed. A finger may carry the drop, a tap sends it.
 */
@Composable
fun Strait(at: Animatable<Float, AnimationVector1D>, only: Boolean, missed: Int, modifier: Modifier = Modifier, choose: (Boolean) -> Unit) {
    val look = LocalLook.current
    val haptic = LocalHapticFeedback.current
    val vibrate by rememberUpdatedState(LocalVibrate.current)
    val scope = rememberCoroutineScope()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val now by rememberUpdatedState(only)
    val pick by rememberUpdatedState(choose)
    val rose = lerp(if (look.dark) look.card else Color.White, look.missed, if (look.dark) .30f else .16f)
    val leaf = if (look.dark) look.chosen else lerp(look.chosen, Color.White, .35f)
    val pearl = if (look.dark) lerp(look.card, Color.White, .12f) else Color(0xfffdfcf8)
    val width = 244.dp
    BoxWithConstraints(modifier.semantics { isTraversalGroup = true }) {
        val wide = minOf(width * LocalDensity.current.fontScale.coerceIn(1f, 1.35f), maxWidth)
        val travel = with(LocalDensity.current) { (wide / 2).toPx() }
        fun settle(missed: Boolean, speed: Float = 0f) {
            if (missed != now) { pick(missed); if (vibrate) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
            scope.launch { at.animateTo(if (missed) 1f else 0f, spring(.78f, 170f), speed) }
        }
        // Where the finger has the drop. Several movements may arrive before the next picture.
        val hand = remember { floatArrayOf(0f) }
        val hold = rememberDraggableState { delta ->
            hand[0] = (hand[0] + (if (rtl) -delta else delta) / travel).coerceIn(-.4f, 1.4f)
            val next = when { hand[0] < 0f -> hand[0] * .3f; hand[0] > 1f -> 1f + (hand[0] - 1f) * .3f; else -> hand[0] }
            scope.launch { at.snapTo(next) }
            // The list follows the drop as soon as it has crossed the middle.
            val side = if (now) next > .42f else next > .58f
            if (side != now) { pick(side); if (vibrate) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
        }
        val glass = remember(look, rtl) {
            Modifier.drawWithCache {
                val mid = size.height / 2
                val q = 17.dp.toPx()
                val r = 21.dp.toPx()
                val half = size.width / 2
                val pane = Brush.verticalGradient(if (look.dark) listOf(lerp(look.field, Color.White, .05f), look.field) else listOf(Color(0xffefeee9), Color(0xfff7f6f3)))
                val raised = Brush.verticalGradient(if (look.dark) listOf(lerp(look.card, Color.White, .10f), look.card) else listOf(Color.White, Color(0xfffaf9f6)), mid - r, mid + r)
                val light = Brush.verticalGradient(listOf(Color.White.copy(alpha = if (look.dark) .10f else .75f), Color.Transparent), mid - r, mid)
                val soft = Paint().asFrameworkPaint().apply {
                    isAntiAlias = true
                    color = (if (look.dark) look.card else Color.White).toArgb()
                    setShadowLayer(7.dp.toPx(), 0f, 2.4.dp.toPx(), look.shadow.copy(alpha = if (look.dark) .5f else .15f).toArgb())
                }
                val hair = Stroke(1.dp.toPx())
                val body = Path()
                val bead = Path()
                val steps = 96
                val top = FloatArray(steps + 1)
                val place = FloatArray(steps + 1)
                fun outline(path: Path, from: Float, to: Float, height: (Float) -> Float) {
                    path.rewind()
                    // Close together at both ends, where the outline is round.
                    for (i in 0..steps) {
                        val x = from + (to - from) * (1 - cos(PI.toFloat() * i / steps)) / 2
                        place[i] = x; top[i] = height(x).coerceAtLeast(0f)
                        if (i == 0) path.moveTo(x, mid - top[i]) else path.lineTo(x, mid - top[i])
                    }
                    for (i in steps downTo 0) path.lineTo(place[i], mid + top[i])
                    path.close()
                }
                onDrawBehind {
                    val value = at.value
                    val (tail, head) = drop(value)
                    var a = half * tail
                    var b = half * head + half
                    if (rtl) { val c = size.width - b; b = size.width - a; a = c }
                    a = a.coerceIn(0f, size.width - 2 * r); b = b.coerceIn(2 * r, size.width)
                    // Stretched, the drop has less to give and narrows in the middle.
                    val stretch = ((b - a) / half - 1f).coerceIn(0f, 1f)
                    val waist = 9.dp.toPx() * stretch
                    fun rise(x: Float, inset: Float): Float {
                        val d = cap(x, a + inset, b - inset, r - inset)
                        if (d <= 0f) return d
                        val u = ((x - a) / (b - a) * 2 - 1).coerceIn(-1f, 1f)
                        return d - waist * (1 - u * u) * (1 - u * u)
                    }
                    outline(body, 0f, size.width) { x ->
                        val edge = (min(x, size.width - x) / q).coerceIn(0f, 1f)
                        melt(cap(x, 0f, size.width, q), rise(x, 0f), 14.dp.toPx() * edge)
                    }
                    drawIntoCanvas { it.nativeCanvas.drawPath(body.asAndroidPath(), soft) }
                    drawPath(body, pane)
                    drawPath(body, look.edge, style = hair)
                    outline(bead, a, b) { rise(it, 0f) }
                    drawPath(bead, raised)
                    val inset = 2.5.dp.toPx()
                    outline(bead, a + inset, b - inset) { rise(it, inset) }
                    // Green and red would meet in a muddy grey, so the way between them leads through pearl.
                    val t = value.coerceIn(0f, 1f) * 2
                    val color = if (t < 1f) lerp(leaf, pearl, t) else lerp(pearl, rose, t - 1f)
                    drawPath(bead, color, alpha = .92f)
                    drawPath(bead, light)
                    drawPath(bead, look.edge, style = hair)
                }
            }
        }
        Row(Modifier.width(wide).height(48.dp).then(glass).keeps().selectableGroup()
            .draggable(hold, Orientation.Horizontal, onDragStarted = { hand[0] = at.value }, onDragStopped = { v ->
                val speed = (if (rtl) -v else v) / travel
                settle(if (abs(speed) > 1.2f) speed > 0 else hand[0] > .5f, speed)
            })) {
            val every = stringResource(R.string.all)
            val lost = stringResource(R.string.missed_many)
            for (side in listOf(false, true)) {
                val source = remember { MutableInteractionSource() }
                val count = if (side && missed > 0) pluralStringResource(R.plurals.missed_calls, missed, missed) else null
                fun near() = at.value.coerceIn(0f, 1f).let { if (side) it else 1 - it }
                Row(Modifier.weight(1f).fillMaxHeight().gives(source, .96f).selectable(only == side, source, null, role = Role.Tab) { settle(side) }
                    .semantics { count?.let { stateDescription = it } },
                    Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                    BasicText(if (side) lost else every, style = LocalTextStyle.current.merge(TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Normal)), maxLines = 1,
                        color = { lerp(look.soft, if (side) look.missed else look.leafInk, near()) })
                    if (count != null) AnimatedContent(minOf(missed, 100), Modifier.clearAndSetSemantics {}, label = "missed",
                        transitionSpec = { (fadeIn(tween(180)) + slideInVertically { it / 2 }) togetherWith (fadeOut(tween(120)) + slideOutVertically { -it / 2 }) }) { many ->
                        BasicText(if (many > 99) "99+" else many.toString(), Modifier.drawBehind {
                            drawCircle(lerp(look.missed.copy(alpha = .10f), look.missed.copy(alpha = .16f), near()), size.maxDimension / 2)
                        }.defaultMinSize(20.dp).padding(horizontal = 5.dp, vertical = 1.dp).wrapContentWidth(), maxLines = 1,
                            style = LocalTextStyle.current.merge(TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium)),
                            color = { lerp(look.missed.copy(alpha = .8f), look.missed, near()) })
                    }
                }
            }
        }
    }
}

/** Nobody was missed: soft rings open around a handset, as around a person in the favorites, and stay still. */
@Composable
fun Answered(modifier: Modifier = Modifier) {
    val look = LocalLook.current
    val open = remember { Animatable(0f) }
    LaunchedEffect(Unit) { open.animateTo(1f, spring(.72f, 90f)) }
    Column(modifier, Arrangement.Center, Alignment.CenterHorizontally) {
        Box(Modifier.size(176.dp).drawWithCache {
            val rings = listOf(86f, 66f, 48f).map { it.dp.toPx() }
            val glow = Brush.radialGradient(listOf(look.mint.copy(alpha = if (look.dark) .32f else .42f), look.mint.copy(alpha = 0f)), radius = rings[0])
            val disc = Brush.verticalGradient(if (look.dark) listOf(lerp(look.card, Color.White, .10f), look.card) else listOf(Color.White, Color(0xfffaf9f6)), size.height / 2 - 34.dp.toPx(), size.height / 2 + 34.dp.toPx())
            onDrawBehind {
                val t = open.value
                drawCircle(glow, rings[0] * (.6f + .4f * t), alpha = t.coerceIn(0f, 1f))
                rings.forEachIndexed { i, r -> drawCircle(look.orbit, r * (.6f + .4f * t), alpha = (t * (.35f + .2f * i)).coerceIn(0f, 1f), style = Stroke(1.2.dp.toPx())) }
                drawCircle(disc, 34.dp.toPx() * (.8f + .2f * t))
                drawCircle(look.edge, 34.dp.toPx() * (.8f + .2f * t), style = Stroke(1.dp.toPx()))
            }
        }, contentAlignment = Alignment.Center) {
            Icon(Glyphs.receiver, null, Modifier.size(28.dp).graphicsLayer { rotationZ = -24f * (1 - open.value) }, tint = look.star)
        }
        Text(stringResource(R.string.all_answered), Modifier.padding(top = 2.dp).graphicsLayer { alpha = open.value.coerceIn(0f, 1f); translationY = 10.dp.toPx() * (1 - open.value) }, fontSize = 19.sp, lineHeight = 26.sp)
        Text(stringResource(R.string.no_missed), Modifier.padding(top = 4.dp).graphicsLayer { alpha = open.value.coerceIn(0f, 1f) }, color = look.muted, fontSize = 15.sp)
    }
}
