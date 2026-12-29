package flow

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import kotlin.math.*
import kotlinx.coroutines.*

/** The avatar that was lifted out of the grid. Coordinates are root pixels and never mirrored. */
@Immutable
class Session(val person: Person, val origin: Offset, val diameter: Float, val mapping: Map<Motion, Action>)

/**
 * Owns the drag overlay. Tiles feed it raw finger displacement, it owns only appearance: opening and closing are
 * springs, everything the finger controls derives from [reveal] and [follow]. It cannot dispatch an action.
 */
@Stable
class Stage(private val scope: CoroutineScope) {
    var session by mutableStateOf<Session?>(null)
        private set
    var reveal by mutableStateOf<Reveal?>(null)
        private set
    val lift = Animatable(0f)
    val follow = Animatable(Offset.Zero, Offset.VectorConverter)
    private var opening: Job? = null
    private var following: Job? = null
    private var closing: Job? = null

    fun open(next: Session) {
        closing?.cancel()
        session = next
        reveal = null
        following?.cancel()
        opening = scope.launch {
            follow.snapTo(Offset.Zero)
            lift.animateTo(1f, spring(dampingRatio = .82f, stiffness = 420f))
        }
    }

    fun drag(displacement: Offset, frame: Reveal?, limit: Float) {
        if (session == null) return
        reveal = frame
        val length = displacement.getDistance()
        // Bounded travel: the picture follows closely at first and resists towards the limit.
        val target = if (length == 0f) Offset.Zero else displacement * (limit * (1f - exp(-length / limit)) / length)
        following?.cancel()
        following = scope.launch { follow.animateTo(target, spring(dampingRatio = .86f, stiffness = 1800f)) }
    }

    /** [done] keeps the armed target lit while the overlay leaves. Otherwise the avatar springs back to its place. */
    fun close(done: Boolean) {
        if (session == null) return
        opening?.cancel()
        following?.cancel()
        if (!done) reveal = null
        closing = scope.launch {
            launch { follow.animateTo(Offset.Zero, spring(dampingRatio = .78f, stiffness = 520f)) }
            if (done) lift.animateTo(0f, tween(190, easing = FastOutSlowInEasing))
            else lift.animateTo(0f, spring(dampingRatio = .9f, stiffness = 460f))
            reveal = null
            session = null
        }
    }
}

@Composable
fun rememberStage(): Stage {
    val scope = rememberCoroutineScope()
    return remember(scope) { Stage(scope) }
}

val LocalStage = staticCompositionLocalOf<Stage> { error("No stage") }

/** Softens everything behind the overlay. Blur needs Android 12, older versions keep the scrim alone. */
fun Modifier.recede(stage: Stage) = graphicsLayer {
    val radius = Dim.blur.toPx() * stage.lift.value.coerceIn(0f, 1f)
    renderEffect = if (radius > .5f) BlurEffect(radius, radius, TileMode.Clamp) else null
}

/** Distances in reference dp, measured from both images at 360 dp of screen width. */
private object Plan {
    const val face = 62f
    const val target = 41f
    const val side = 125f
    const val up = 136f
    const val down = 157f
    const val reach = 212f
    const val armed = 73f
    const val fanAngle = 32f
}

private val ways = listOf(Motion.Up, Motion.Right, Motion.Down, Motion.Left)
private fun Motion.axis() = when (this) {
    Motion.Right -> Offset(1f, 0f)
    Motion.Left -> Offset(-1f, 0f)
    Motion.Down -> Offset(0f, 1f)
    else -> Offset(0f, -1f)
}

/** Resolved pixel geometry of one direction. */
private class Slot(val way: Motion, val action: Action, val rest: Float, val far: Float, val armedAt: Float, val armedRadius: Float, val inner: Float)

private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
private fun ramp(from: Float, to: Float, x: Float) = ((x - from) / (to - from)).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

@Composable
fun StageLayer(stage: Stage) {
    val session = stage.session ?: return
    // Positions are physical, so the layer itself is always laid out left to right.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val direction = LocalLayoutDirection.current
            val safe = WindowInsets.safeDrawing
            val width = constraints.maxWidth.toFloat()
            val height = constraints.maxHeight.toFloat()
            val left = safe.getLeft(density, direction).toFloat()
            val right = width - safe.getRight(density, direction)
            val top = safe.getTop(density).toFloat()
            val bottom = height - safe.getBottom(density)
            val needWide = 2 * (Plan.side + Plan.target + 7)
            val needTall = 2 * Plan.reach
            val u = density.density * min(1f, min((right - left) / density.density / needWide, (bottom - top) / density.density / needTall))
            fun place(origin: Float, from: Float, to: Float, before: Float, after: Float) =
                if (to - from <= before + after) (from + to + before - after) / 2 else origin.coerceIn(from + before, to - after)
            val hub = Offset(
                place(session.origin.x, left, right, needWide / 2 * u, needWide / 2 * u),
                place(session.origin.y, top, bottom, Plan.reach * u, Plan.reach * u)
            )
            val slots = remember(session, hub, u, width, height) {
                ways.mapNotNull { way ->
                    val action = session.mapping.getValue(way).takeIf { it != Action.None } ?: return@mapNotNull null
                    val room = when (way) {
                        Motion.Right -> right - hub.x
                        Motion.Left -> hub.x - left
                        Motion.Down -> bottom - hub.y
                        else -> hub.y - top
                    } - 6 * density.density
                    val far = min(Plan.reach * u, room)
                    val inner = (if (way == Motion.Down) 88f else 54f) * u
                    val radius = min(Plan.armed * u, (far - inner) / 2)
                    val rest = when (way) { Motion.Up -> Plan.up; Motion.Down -> Plan.down; else -> Plan.side } * u
                    Slot(way, action, rest, far, far - radius, radius, inner)
                }
            }
            val reveal = stage.reveal
            val focus = ways.associateWith { way ->
                animateFloatAsState(if (reveal?.direction == way) reveal.progress else 0f,
                    spring(dampingRatio = 1f, stiffness = 2600f), label = "focus")
            }
            val armed = ways.associateWith { way ->
                animateFloatAsState(if (reveal?.direction == way && reveal.armed) 1f else 0f,
                    spring(dampingRatio = .68f, stiffness = 620f), label = "armed")
            }
            fun Slot.others() = ways.maxOf { if (it == way) 0f else focus.getValue(it).value }
            fun Slot.label(): Float {
                val fan = mix(rest, far - 52 * u, focus.getValue(way).value)
                return mix(fan, armedAt + (if (way == Motion.Up) 5 * u else 0f), armed.getValue(way).value.coerceIn(0f, 1f))
            }
            fun face() = lerp(session.origin, hub, stage.lift.value) + stage.follow.value

            Canvas(Modifier.fillMaxSize()) {
                val lift = stage.lift.value.coerceIn(0f, 1f)
                drawRect(Dim.scrim, alpha = Dim.scrimAlpha * lift)
                val at = face()
                slots.sortedBy { focus.getValue(it.way).value }.forEach { slot ->
                    target(slot, hub, at, u, lift, focus.getValue(slot.way).value, armed.getValue(slot.way).value, slot.others())
                }
                val strength = ways.maxOf { focus.getValue(it).value }
                val r = mix(session.diameter / 2, Plan.face * u, stage.lift.value)
                val halo = lerp(Color(0xffe9b765), Color(0xfffff3b8), strength)
                drawCircle(Brush.radialGradient(0f to Color.Transparent, .70f to Color.Transparent, .74f to halo.copy(alpha = mix(.42f, .80f, strength) * lift),
                    1f to Color.Transparent, center = at, radius = r * 1.34f), r * 1.34f, at)
            }

            val box = 128.dp
            val half = with(density) { box.toPx() / 2 }
            slots.forEach { slot ->
                val live = reveal?.direction == slot.way
                val text = stringResource(slot.action.label)
                val hint = stringResource(if (slot.action == Action.Call) R.string.release_call else R.string.release)
                Column(Modifier.size(box).graphicsLayer {
                    val f = focus.getValue(slot.way).value
                    val a = armed.getValue(slot.way).value
                    val spot = hub + slot.way.axis() * slot.label()
                    translationX = spot.x - half
                    translationY = spot.y - half
                    val k = u / density.density * mix(mix(.8f, 1f, stage.lift.value), mix(1.16f, 1.2f, a), f)
                    scaleX = k; scaleY = k
                    alpha = ramp(.35f, 1f, stage.lift.value) * mix(1f, .55f, slot.others())
                }.then(if (live) Modifier else Modifier.clearAndSetSemantics {}),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    val tint = if (slot.action == Action.Call) Color(0xffeaf8d8) else Color.White
                    Icon(slot.action.glyph(), null, Modifier.size(if (slot.action == Action.Chat) 33.dp else 29.dp), tint = tint)
                    Text(text, Modifier.padding(top = 3.dp), color = Color.White, fontSize = 15.sp, lineHeight = 18.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)
                    if (live && reveal.armed) Text(hint, Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                        color = Color.White.copy(alpha = .92f), fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
                }
            }

            val faceSize = with(density) { (Plan.face * 2 * u).toDp() }
            Column(Modifier.width(faceSize * 1.8f).graphicsLayer {
                val at = face()
                translationX = at.x - size.width / 2
                translationY = at.y - faceSize.toPx() / 2
            }.clearAndSetSemantics {}, horizontalAlignment = Alignment.CenterHorizontally) {
                val glow = ways.maxOf { focus.getValue(it).value }
                Portrait(session.person, Modifier.size(faceSize).graphicsLayer {
                    scaleX = mix(session.diameter / faceSize.toPx(), 1f, stage.lift.value)
                    scaleY = scaleX
                }, ring = 4.dp, live = glow)
                Text(session.person.name, Modifier.padding(top = 5.dp).graphicsLayer { alpha = ramp(.4f, 1f, stage.lift.value) },
                    color = Color.White, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Draws one direction: resting circle, growing fan, connecting arrow and armed circle, blended by the finger. */
private fun DrawScope.target(slot: Slot, center: Offset, face: Offset, u: Float, lift: Float, f: Float, a: Float, others: Float) {
    val axis = slot.way.axis()
    val hue = slot.action.hue()
    val show = ramp(.25f, 1f, lift)
    if (show == 0f) return
    val lit = a.coerceIn(0f, 1f)
    val fan = ramp(.04f, .42f, f) * (1f - lit)
    val rest = (1f - ramp(.10f, .45f, f)) * show

    if (rest > 0f) {
        val r = Plan.target * u * mix(.7f, 1f, lift)
        val at = center + axis * mix(slot.rest * .7f, slot.rest, lift)
        val grey = others * .82f
        val fade = mix(1f, .62f, others) * rest
        disc(at, r, lerp(hue.top, Dim.receded, grey), lerp(hue.low, Dim.receded, grey), lerp(hue.rim, Color(0xff8b857d), grey), hue.glow, fade, .22f * (1 - others), 1.6f * u)
        // Small gold pointer between the avatar and the target.
        val gap = if (slot.way == Motion.Down) slot.rest - (Plan.target + 9) * u else (Plan.face + (slot.rest / u - Plan.face - Plan.target) / 2) * u
        pointer(center + axis * gap, axis, (if (slot.way == Motion.Down) 4.5f else 6f) * u, Color(0xffe8bf79), fade * (1 - others))
    }
    if (fan > 0f) {
        val outer = mix(slot.rest + Plan.target * u, slot.far, f)
        val angle = mix(17f, Plan.fanAngle, f)
        val heading = Math.toDegrees(atan2(axis.y, axis.x).toDouble()).toFloat()
        val inner = 44 * u
        val path = Path().apply {
            arcTo(Rect(center, outer), heading - angle, 2 * angle, true)
            arcTo(Rect(center, inner), heading + angle, -2 * angle, false)
            close()
        }
        val soft = PathEffect.cornerPathEffect(11 * u)
        val fill = Paint().apply {
            pathEffect = soft
            shader = RadialGradientShader(center, outer, listOf(hue.top, hue.low, lerp(hue.low, hue.top, .45f), hue.rim), listOf(.18f, .52f, .80f, 1f))
            alpha = .93f * fan * show
        }
        val rim = Paint().apply {
            pathEffect = soft
            style = PaintingStyle.Stroke
            strokeWidth = 1.8f * u
            shader = RadialGradientShader(center, outer, listOf(hue.rim.copy(alpha = .25f), hue.rim, lerp(hue.glow, Color.White, .3f)), listOf(.25f, .7f, 1f))
            alpha = fan * show
        }
        drawCircle(Brush.radialGradient(listOf(hue.glow.copy(alpha = .26f * fan), Color.Transparent), center + axis * (outer * .74f), outer * .62f),
            outer * .62f, center + axis * (outer * .74f))
        drawContext.canvas.drawPath(path, fill)
        drawContext.canvas.drawPath(path, rim)
        // Arrow from the picture into the fan. Its length is the finger's progress.
        val start = (if (slot.way == Motion.Down) 94f else Plan.face + 4f) * u
        val limit = if (slot.way == Motion.Up) 34 * u else 20 * u
        val tip = start + limit * f
        val ink = lerp(Color(0xfffff6cf), Color.White, .4f)
        val shift = (face - center).let { if (axis.x == 0f) Offset(0f, it.y) else Offset(it.x, 0f) } * .4f
        val base = center + shift
        drawLine(ink, base + axis * (start - 6 * u), base + axis * tip, 3.4f * u, StrokeCap.Round, alpha = fan * show)
        chevron(base + axis * tip, axis, 9 * u * ramp(.05f, .5f, f), ink, 3.6f * u, fan * show)
        if (slot.way == Motion.Up) chevron(base + axis * (tip - 13 * u), axis, 7 * u * ramp(.35f, .8f, f), ink, 3.2f * u, fan * show * ramp(.35f, .8f, f))
    }
    if (lit > 0f) {
        val r = slot.armedRadius * mix(.82f, 1f, a)
        val at = center + axis * slot.armedAt
        disc(at, r, hue.top, hue.low, hue.glow, hue.glow, lit * show, .75f, 2.8f * u)
        // Beam that ties the picture to the armed target.
        val from = slot.inner - (if (slot.way == Motion.Down) 0f else 2 * u)
        val side = Offset(-axis.y, axis.x)
        val apex = center + axis * (from + 40 * u)
        val foot = center + axis * from
        drawPath(Path().apply {
            moveTo(apex.x, apex.y)
            (foot + side * (32 * u)).let { lineTo(it.x, it.y) }
            (foot - side * (32 * u)).let { lineTo(it.x, it.y) }
            close()
        }, Brush.linearGradient(listOf(lerp(hue.glow, Color.White, .35f).copy(alpha = .75f), hue.glow.copy(alpha = .28f)), apex, foot), alpha = lit * show)
        if (slot.way != Motion.Down) chevron(apex - axis * (3 * u), axis, 10 * u, lerp(hue.glow, Color.White, .55f), 3.4f * u, lit * show)
    }
}

private fun DrawScope.disc(at: Offset, r: Float, top: Color, low: Color, rim: Color, glow: Color, alpha: Float, shine: Float, stroke: Float) {
    if (r <= 0f || alpha <= 0f) return
    if (shine > 0f) drawCircle(Brush.radialGradient(.72f to glow.copy(alpha = shine), 1f to Color.Transparent, center = at, radius = r * 1.32f), r * 1.32f, at, alpha)
    drawCircle(Brush.verticalGradient(listOf(top, lerp(top, low, .62f), low), at.y - r, at.y + r * .8f), r, at, alpha)
    drawCircle(Brush.verticalGradient(listOf(lerp(rim, Color(0xfffff0cf), .5f), rim, rim.copy(alpha = .8f)), at.y - r, at.y + r), r - stroke / 2, at, alpha, Stroke(stroke))
}

private fun DrawScope.pointer(at: Offset, axis: Offset, s: Float, color: Color, alpha: Float) {
    val side = Offset(-axis.y, axis.x)
    drawPath(Path().apply {
        (at + axis * s).let { moveTo(it.x, it.y) }
        (at - axis * (s * .7f) + side * s).let { lineTo(it.x, it.y) }
        (at - axis * (s * .3f)).let { lineTo(it.x, it.y) }
        (at - axis * (s * .7f) - side * s).let { lineTo(it.x, it.y) }
        close()
    }, color, alpha)
}

private fun DrawScope.chevron(tip: Offset, axis: Offset, s: Float, color: Color, width: Float, alpha: Float) {
    if (s <= 0f) return
    val side = Offset(-axis.y, axis.x)
    drawPath(Path().apply {
        (tip - axis * s + side * s).let { moveTo(it.x, it.y) }
        lineTo(tip.x, tip.y)
        (tip - axis * s - side * s).let { lineTo(it.x, it.y) }
    }, color, alpha, Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
