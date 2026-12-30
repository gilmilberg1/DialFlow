package flow

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import kotlin.math.*
import kotlinx.coroutines.*

/** The four directions a picture can be dragged in. */
val ways = listOf(Motion.Up, Motion.Right, Motion.Left, Motion.Down)

private val Motion.unit get() = when (this) {
    Motion.Right -> Offset(1f, 0f)
    Motion.Left -> Offset(-1f, 0f)
    Motion.Up -> Offset(0f, -1f)
    else -> Offset(0f, 1f)
}

/**
 * Where one direction draws its things, in the same unit as its input. [pill] is the ring's button, [compact] when
 * only a small round one fits. [target] is the solid circle the picture is pulled to and [spot] where the picture rests.
 */
data class Aim(val pill: Offset, val compact: Boolean, val target: Offset, val size: Float, val spot: Offset)

/** Keeps the whole picture visible. The finger may slide a little off its middle near an edge. */
fun keepInside(center: Offset, radius: Float, area: Rect) = Offset(
    if (area.width < 2 * radius) area.center.x else center.x.coerceIn(area.left + radius, area.right - radius),
    if (area.height < 2 * radius) area.center.y else center.y.coerceIn(area.top + radius, area.bottom - radius))

/**
 * Geometry of the ring around a picture at [origin]. Everything keeps its place from the concept while it fits in [area].
 * What would leave the screen moves to the nearest free place beside the picture. The picture itself never does.
 */
fun aim(way: Motion, origin: Offset, face: Float, area: Rect): Aim {
    val u = way.unit
    val flat = u.y == 0f
    // Room beside the picture at the clamped coordinate: step aside until the circle around the picture is clear.
    fun beside(at: Offset, need: Float): Offset {
        val d = at - origin
        if (d.getDistance() >= need) return at
        return if (flat) Offset(at.x, origin.y - sqrt(max(0f, need * need - d.x * d.x)).let { if (origin.y - it < area.top + 30f) -it else it })
        else Offset(origin.x + sqrt(max(0f, need * need - d.y * d.y)) * (if (origin.x > area.center.x) -1 else 1), at.y)
    }
    val pill: Offset
    var compact = false
    if (flat) {
        val x = (origin.x + u.x * 107f).coerceIn(area.left + 42f, area.right - 42f)
        if (abs(x - origin.x) >= face + 46f) pill = Offset(x, origin.y)
        else {
            compact = true
            pill = beside(Offset((origin.x + u.x * 107f).coerceIn(area.left + 21f, area.right - 21f), origin.y), face + 25f)
        }
    } else {
        // The name of the action stands outside its pill, 22 more units.
        val y = (origin.y + if (u.y < 0) -98f else 103f).coerceIn(area.top + 42f, area.bottom - 42f)
        pill = beside(Offset(origin.x.coerceIn(area.left + 35f, area.right - 35f), y), if (abs(y - origin.y) >= face + 22f) 0f else face + 42f)
    }
    val spot = keepInside(origin + u * (if (flat) 118f else 135f), face + 5f, area)
    val clear = (spot - origin).getDistance() >= face * 1.6f
    val size = if (clear) 37f else 25f
    val target = if (clear) spot else beside(keepInside(origin + u * 106f, size + 4f, area), face + size + 10f)
    return Aim(pill, compact, target, size, spot)
}

/** The picture that was picked up. [origin] is the middle of the ring. Coordinates are root pixels and never mirrored. */
@Immutable
class Session(val person: Person, val origin: Offset, val diameter: Float, val mapping: Map<Motion, Action>, val text: Int = 15,
              /** Where the person stands in the grid. From an outer column the picture glides from here to [origin]. */
              val home: Offset = origin)

/**
 * Appearance of one touch: the ring around a held picture, the bridge to the chosen action, the snap at the moment
 * of release, and a lifted picture while people are rearranged. All of it derives from the finger's displacement.
 * It cannot dispatch an action.
 */
@Stable
class Stage(private val scope: CoroutineScope) {
    var session by mutableStateOf<Session?>(null)
        private set
    var reveal by mutableStateOf<Reveal?>(null)
        private set
    /** True while the person is carried to a new place. The ring is gone then. */
    var lifted by mutableStateOf(false)
        private set
    /** Free part of the window and its density, set by [StageLayer]. */
    var area by mutableStateOf(Rect.Zero)
    var dp by mutableFloatStateOf(1f)
    /** Geometry of the open session. Directions without an action have none. */
    var aims by mutableStateOf<Map<Motion, Aim>>(emptyMap())
        private set
    private var travel by mutableStateOf(Offset.Zero)
    // Touch slop is already behind the finger when a drag starts. This closes that gap without a jump.
    private val catchUp = Animatable(1f)
    val ring = Animatable(0f)
    val snap = Animatable(0f)
    val tip = Animatable(0f)
    val lift = Animatable(0f)
    /** Opacity of everything but the picture. */
    val presence = Animatable(1f)
    private val idle = Animatable(1f)
    /** 0 to 1: how far a resting finger is on its way to reordering. */
    val wait = Animatable(0f)
    /** Opacity of the line and the words that explain it, and of the words over a lifted picture. */
    val hint = Animatable(0f)
    private var waiting: Job? = null
    /** The words go once the person has understood: the finger moved. */
    private fun understood() {
        waiting?.cancel(); waiting = null
        if (hint.targetValue != 0f || hint.value > 0f) play { hint.animateTo(0f, tween(140)) }
    }
    private val weight = ways.associateWith { Animatable(0f) }
    private val level = ways.associateWith { mutableFloatStateOf(0f) }
    private var anchor by mutableStateOf(Offset.Zero)
    private var rest by mutableStateOf(Offset.Zero)
    private val residue = Animatable(0f)
    /** 0 at the person's own place, 1 in the middle of the page. */
    val glide = Animatable(1f)
    /** What the whole scene still has to go to the middle. */
    val shift: Offset get() = session?.let { (it.home - it.origin) * (1f - glide.value) } ?: Offset.Zero

    /** Where the ring opens for someone standing at [home]: the middle of the same row, or as near as leaves room for all four ways. */
    fun middle(home: Offset): Offset {
        val need = 172f * dp
        val low = area.left + need; val high = area.right - need
        if (area.width <= 0f || abs(home.x - area.center.x) < 12f * dp) return home
        return Offset(if (high - low < 160f * dp) area.center.x else home.x.coerceIn(low, high), home.y)
    }
    private val jobs = mutableListOf<Job>()
    private var closing: Job? = null

    private fun play(block: suspend CoroutineScope.() -> Unit) { jobs += scope.launch(block = block) }
    private fun halt() { jobs.forEach { it.cancel() }; jobs.clear(); closing?.cancel() }

    /** 0 to 1: how far the pill of [way] has become its solid target. */
    fun morph(way: Motion) = weight.getValue(way).value * ease(level.getValue(way).floatValue / .5f)
    /** What is left of the resting ring once a direction is chosen. */
    val calm get() = ring.value.coerceIn(0f, 1f) * (1f - ways.maxOf(::morph)) * presence.value * idle.value

    /** The held picture resists the finger, which is what stretches the bridge. A lifted one follows it exactly. */
    private val give get() = if (lifted) 1f else GIVE

    /** Middle of the picture in root pixels, without the [shift] of the whole scene. */
    fun face(): Offset {
        val start = session?.origin ?: return Offset.Zero
        return lerp(start + travel * (catchUp.value * give), anchor, snap.value) + rest * residue.value
    }

    /** [rests] is true when the finger has not moved, so a longer rest would lift the person. */
    fun open(next: Session, rests: Boolean = false) {
        halt()
        session = next
        reveal = null
        lifted = false
        travel = Offset.Zero
        rest = Offset.Zero
        val small = Rect(area.left / dp, area.top / dp, area.right / dp, area.bottom / dp)
        aims = ways.filter { next.mapping[it] != Action.None }.associateWith { way ->
            aim(way, next.origin / dp, next.diameter / 2 / dp, small).run { copy(pill * dp, compact, target * dp, size * dp, spot * dp) }
        }
        ways.forEach { level.getValue(it).floatValue = 0f }
        play {
            presence.snapTo(1f); idle.snapTo(1f); snap.snapTo(0f); tip.snapTo(0f); lift.snapTo(0f); residue.snapTo(0f); catchUp.snapTo(1f)
            weight.values.forEach { it.snapTo(0f) }
            glide.snapTo(0f)
            launch { glide.animateTo(1f, spring(dampingRatio = 1f, stiffness = 260f)) }
            ring.snapTo(0f)
            ring.animateTo(1f, spring(dampingRatio = .72f, stiffness = 380f))
        }
        waiting = scope.launch {
            wait.snapTo(0f); hint.snapTo(0f)
            if (!rests) return@launch
            // Not before the ring has settled, so that a quick hold never sees it.
            delay(HINT_MS - HOLD_MS)
            launch { hint.animateTo(1f, tween(240)) }
            wait.animateTo(1f, tween((LIFT_MS - HINT_MS).toInt(), easing = LinearEasing))
        }.also { jobs += it }
    }

    /** The finger left the touch slop. Closes the small gap to it. */
    fun follow() = play { catchUp.snapTo(0f); catchUp.animateTo(1f, tween(90, easing = LinearOutSlowInEasing)) }

    fun drag(displacement: Offset, frame: Reveal?) {
        if (session == null || lifted) return
        val before = reveal
        val from = face()
        if (displacement != Offset.Zero && waiting != null) understood()
        travel = displacement
        reveal = frame
        frame?.let { level.getValue(it.direction).floatValue = it.progress }
        if (frame == null) ways.forEach { level.getValue(it).floatValue = 0f }
        if (frame?.direction != before?.direction && frame != null) ways.forEach { way ->
            val goal = if (way == frame.direction) 1f else 0f
            val w = weight.getValue(way)
            if (w.targetValue != goal) play {
                // The first direction grows with the finger. Only a change between two directions needs a cross-fade.
                if (goal == 1f && ways.all { it == way || morph(it) == 0f }) w.snapTo(1f) else w.animateTo(goal, tween(130))
            }
        }
        val now = frame?.takeIf { it.armed }?.direction
        val then = before?.takeIf { it.armed }?.direction
        if (now == then) return
        if (now != null) {
            val spot = aims[now]?.spot ?: return
            if (then != null) {
                rest = from - session!!.origin - displacement * give
                play { residue.snapTo(1f); residue.animateTo(0f, spring(.8f, 500f)) }
            }
            anchor = spot
            play { if (then != null) snap.snapTo(0f); snap.animateTo(1f, spring(dampingRatio = .72f, stiffness = 420f)) }
            play { tip.animateTo(1f, tween(160, easing = FastOutSlowInEasing)) }
        } else {
            play { snap.animateTo(0f, spring(dampingRatio = .85f, stiffness = 500f)) }
            play { tip.animateTo(0f, tween(90)) }
        }
    }

    /** After three still seconds the ring closes and the picture comes off the page. */
    fun raise(next: Session, hint: Boolean = false) {
        halt()
        waiting = null
        session = next
        reveal = null
        lifted = true
        travel = Offset.Zero
        rest = Offset.Zero
        play { snap.snapTo(0f); tip.snapTo(0f); residue.snapTo(0f); catchUp.snapTo(1f); presence.snapTo(1f) }
        play { ring.animateTo(0f, tween(220)) }
        // Back under the finger, which never left the person's own place.
        play { glide.animateTo(0f, spring(dampingRatio = .9f, stiffness = 380f)) }
        play { if (hint) { this@Stage.hint.snapTo(.0f); this@Stage.hint.animateTo(1f, tween(200)) } else this@Stage.hint.snapTo(0f) }
        play { lift.animateTo(1f, spring(dampingRatio = .6f, stiffness = 420f)) }
    }

    fun carry(displacement: Offset) {
        if (!lifted) return
        if (hint.targetValue == 1f && displacement.getDistance() > 14 * dp) understood()
        travel = displacement
    }

    /** Puts a lifted picture down at [place]. */
    fun land(place: Offset) {
        val start = session?.home ?: return
        halt()
        val from = travel
        closing = scope.launch {
            launch { hint.animateTo(0f, tween(110)) }
            launch { glide.animateTo(0f, tween(120)) }
            launch { lift.animateTo(0f, spring(dampingRatio = .8f, stiffness = 300f)) }
            animate(Offset.VectorConverter, from, place - start, animationSpec = spring(dampingRatio = .8f, stiffness = 420f)) { value, _ -> travel = value }
            finish()
        }
    }

    /** The ring folds and the picture returns to its own place. After a [done] action the page clears faster. */
    fun close(done: Boolean) {
        val start = session?.origin ?: return
        val from = face()
        val chosen = ways.maxOf(::morph) > 0f
        val armed = reveal?.armed == true
        halt()
        closing = scope.launch {
            // The target must not come back while the picture travels home.
            if (chosen) idle.snapTo(0f)
            if (armed) weight.values.forEach { it.snapTo(0f) } else weight.values.forEach { launch { it.animateTo(0f, tween(130)) } }
            catchUp.snapTo(1f); snap.snapTo(0f); residue.snapTo(0f)
            travel = (from - start) / give
            launch { glide.animateTo(0f, spring(dampingRatio = .86f, stiffness = 320f)) }
            launch { presence.animateTo(0f, tween(if (done) 160 else 200, if (done) 60 else 0)) }
            launch { ring.animateTo(0f, spring(dampingRatio = .75f, stiffness = 400f)) }
            launch { tip.animateTo(0f, tween(110)) }
            launch { hint.animateTo(0f, tween(110)) }
            animate(Offset.VectorConverter, travel, Offset.Zero, animationSpec = spring(dampingRatio = .75f, stiffness = 400f)) { value, _ -> travel = value }
            finish()
        }
    }

    private fun finish() {
        session = null
        reveal = null
        lifted = false
        ways.forEach { level.getValue(it).floatValue = 0f }
        travel = Offset.Zero
    }

    /** Opacity of someone else whose picture is centered at [at]. Only people under the ring or the target step back. */
    fun others(spot: Offset, dp: Float, name: Boolean = false): Float {
        val open = session ?: return 1f
        if (lifted) return 1f
        val start = open.origin
        val at = spot - shift
        val near = 1f - ease(((at - start).getDistance() / dp - 146f) / 34f)
        // Straight below, under the label of the last button, a hint of the person stays, as in the concept.
        val under = at.y > start.y + 60 * dp && abs(at.x - start.x) < 40 * dp
        var hidden = near * calm * (if (!under) 1f else if (name) .15f else .62f)
        ways.forEach { way ->
            val m = morph(way)
            if (m > 0f) aims[way]?.let { hidden = max(hidden, m * presence.value * (1f - ease(((at - it.target).getDistance() / dp - 62f) / 40f))) }
        }
        // Away from home the picture lies on someone else, who steps back for as long as it does.
        if (open.home != open.origin) hidden = max(hidden, (glide.value * 2f).coerceIn(0f, 1f) * (1f - ease(((at - face()).getDistance() / dp - 62f) / 26f)))
        return 1f - hidden
    }
}

private const val GIVE = .1f

/** The search field and title step back while the ring or a target of the upper rows lies on them. What stands [under] the favorites does the same for the lower rows. */
@Composable
fun Modifier.clears(stage: Stage, under: Boolean = false): Modifier {
    val at = remember { arrayOfNulls<LayoutCoordinates>(1) }
    return onPlaced { at[0] = it }.graphicsLayer {
        val session = stage.session
        val low = at[0]?.takeIf { it.isAttached }?.let { it.localToRoot(Offset(0f, if (under) 0f else it.size.height.toFloat())).y }
        if (session == null || low == null || stage.lifted) return@graphicsLayer
        var covered = if (if (under) session.origin.y + 132 * density > low else session.origin.y - 132 * density < low) stage.calm else 0f
        ways.forEach { way -> stage.aims[way]?.let { if (if (under) it.target.y + 36 * density > low else it.target.y - 36 * density < low) covered = max(covered, stage.morph(way) * stage.presence.value) } }
        alpha = 1f - .82f * covered
    }
}

fun ease(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

@Composable
fun rememberStage(): Stage {
    val scope = rememberCoroutineScope()
    return remember(scope) { Stage(scope) }
}

val LocalStage = staticCompositionLocalOf<Stage> { error("No stage") }

/** Fades a tile that lies under the ring, and empties the slot of the person who is held. A name passes how far above it the middle of its picture is. */
@Composable
fun Modifier.yields(stage: Stage, key: String, rise: Dp = 0.dp): Modifier {
    val at = remember { arrayOfNulls<LayoutCoordinates>(1) }
    return onPlaced { at[0] = it }.graphicsLayer {
        val session = stage.session
        alpha = when {
            session == null -> 1f
            // The overlay draws the held person's name too, so that it stands on top of the ring.
            session.person.key == key -> 0f
            else -> at[0]?.takeIf { it.isAttached }?.let { stage.others(it.localToRoot(Offset(it.size.width / 2f, it.size.height / 2f - rise.toPx())), density, rise > 0.dp) } ?: 1f
        }
    }
}

/** Both walls of the liquid bridge, the shape between them, and where the walls touch the two circles along the axis. */
class Bridge(val walls: Path, val body: Path, val near: Float, val far: Float)

// The outline of the tube in concept image 2 is one cubic per side. These values follow it to within 1.5 image pixels.
private val hugA = Math.toRadians(67.0).toFloat()
private val hugB = Math.toRadians(62.0).toFloat()
private const val PULL = .545f

/** Half the width of the bridge at its waist, for circles [ra] and [rb] whose centers are [length] apart. */
fun neck(length: Float, ra: Float, rb: Float): Float {
    val open = (ra * sin(hugA) + rb * sin(hugB)) / 2
    val gap = (length - ra * cos(hugA) - rb * cos(hugB)).coerceAtLeast(0f)
    return max(open - 3f / 8 * (cos(hugA) + cos(hugB)) * PULL * gap, .52f * open)
}

/**
 * Liquid bridge between two circles, measured on concept image 2. Each wall leaves both circles along their own
 * tangent, close to their widest point, in one continuous curve. The waist is wide while the circles are close and
 * narrows with the distance, but never to a pipe.
 */
fun bridge(a: Offset, ra: Float, b: Offset, rb: Float): Bridge? {
    val d = b - a
    val length = d.getDistance()
    if (length < 1f || length <= abs(ra - rb) + 1f) return null
    val along = d / length
    val aside = Offset(-along.y, along.x)
    val open = (ra * sin(hugA) + rb * sin(hugB)) / 2
    val slack = (open - neck(length, ra, rb)) * 8f / 3f / (cos(hugA) + cos(hugB))
    fun edge(s: Float): List<Offset> {
        val p = a + along * (ra * cos(hugA)) + aside * (s * ra * sin(hugA))
        val q = b - along * (rb * cos(hugB)) + aside * (s * rb * sin(hugB))
        return listOf(p, p + (along * sin(hugA) - aside * (s * cos(hugA))) * slack, q + (-along * sin(hugB) - aside * (s * cos(hugB))) * slack, q)
    }
    val l = edge(1f); val r = edge(-1f)
    fun Path.wall(e: List<Offset>) { moveTo(e[0].x, e[0].y); cubicTo(e[1].x, e[1].y, e[2].x, e[2].y, e[3].x, e[3].y) }
    val body = Path().apply { wall(l); lineTo(b.x, b.y); lineTo(r[3].x, r[3].y); cubicTo(r[2].x, r[2].y, r[1].x, r[1].y, r[0].x, r[0].y); lineTo(a.x, a.y); close() }
    return Bridge(Path().apply { wall(l); wall(r) }, body, ra * cos(hugA) / length, 1f - rb * cos(hugB) / length)
}

/** How white the glass is at a distance in dp from its wall: pure light on the wall, clear in the middle. */
private val glass = listOf(0f to 1f, 1.4f to .96f, 2.6f to .78f, 4.2f to .56f, 6.4f to .39f, 9.5f to .26f, 13.5f to .13f, 18f to .03f, 20f to 0f)
fun shine(at: Float): Float {
    val i = glass.indexOfLast { it.first <= at }
    if (i == glass.lastIndex) return 0f
    return mix(glass[i].second, glass[i + 1].second, (at - glass[i].first) / (glass[i + 1].first - glass[i].first))
}

/**
 * The same light as nested strokes that are cut off at the wall, widest first: reach in dp and strength of each.
 * Works on every Android version and needs no blur pass while the finger moves.
 */
val sheen: List<Pair<Float, Float>> = run {
    val reach = listOf(20f, 17.5f, 15f, 13f, 11f, 9.3f, 7.8f, 6.4f, 5.2f, 4.2f, 3.4f, 2.7f, 2.1f, 1.6f, 1.1f, .6f)
    var clear = 1f
    reach.mapIndexed { i, d ->
        val left = 1f - shine((d + (reach.getOrNull(i + 1) ?: 0f)) / 2)
        (d to 1f - left / clear).also { clear = left }
    }
}

private val Action.tip get() = when (this) {
    Action.Chat -> R.string.tip_chat
    Action.Call -> R.string.tip_call
    Action.Sms -> R.string.tip_sms
    Action.Details -> R.string.tip_details
    else -> R.string.tip_menu
}

@Composable
fun StageLayer(stage: Stage) {
    val density = LocalDensity.current
    val dp = density.density
    val look = LocalLook.current
    val safe = WindowInsets.safeDrawing
    val measurer = rememberTextMeasurer(16)
    // Positions are physical, so the layer itself is always laid out left to right.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        var window by remember { mutableStateOf(IntSize.Zero) }
        Box(Modifier.fillMaxSize().onSizeChanged { window = it }) {
            val margin = 6f * dp
            val area = Rect(safe.getLeft(density, LayoutDirection.Ltr) + margin, safe.getTop(density) + margin,
                window.width - safe.getRight(density, LayoutDirection.Ltr) - margin, window.height - safe.getBottom(density) - margin)
            SideEffect { stage.area = area; stage.dp = dp }
            val session = stage.session ?: return@Box
            val aims = stage.aims
            val radius = session.diameter / 2
            // The ring and everything around it is laid out around the middle of the page and shifted while it glides there.
            fun still() = if (stage.lifted) stage.face() else keepInside(stage.face(), radius, area)
            fun face() = still() + stage.shift

            // Labels are measured once per session and only drawn while the finger moves.
            val small = minOf(density.fontScale, 1.2f)
            val actions = aims.keys.associateWith { session.mapping.getValue(it) }
            val base = MaterialTheme.typography.bodyMedium
            val names = actions.mapValues { (way, action) -> measurer.measure(stringResource(action.label), base.copy(fontSize = 13.sp / density.fontScale * small,
                lineHeight = 18.sp / density.fontScale * small, fontWeight = FontWeight.Normal), maxLines = 1, softWrap = false) }
            val tips = actions.mapValues { (_, action) -> measurer.measure(stringResource(action.tip), base.copy(fontSize = 15.sp / density.fontScale * small,
                lineHeight = 20.sp / density.fontScale * small, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)) }
            val name = measurer.measure(session.person.name, MaterialTheme.typography.bodyLarge.copy(fontSize = session.text.sp, lineHeight = (session.text + 5).sp),
                maxLines = 1, overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = (session.diameter * 1.55f).toInt()))
            val quiet = base.copy(fontSize = 12.sp / density.fontScale * small, lineHeight = 15.sp / density.fontScale * small)
            val holdOn = measurer.measure(stringResource(R.string.hold_on), quiet, maxLines = 1, softWrap = false)
            val carryOn = measurer.measure(stringResource(R.string.carry_on), quiet, maxLines = 1, softWrap = false)
            val icons = actions.mapValues { (_, action) -> rememberVectorPainter(action.glyph()) }

            Spacer(Modifier.fillMaxSize().drawBehind { val moved = stage.shift; translate(moved.x, moved.y) {
                val open = stage.ring.value
                val calm = stage.calm
                val at = still()
                // The person's own place in an outer column stays marked, because the picture comes back to it.
                if (session.home != session.origin && !stage.lifted) drawCircle(look.dash, radius, session.home - moved,
                    .9f * stage.presence.value * stage.glide.value.coerceIn(0f, 1f), Stroke(.85f * dp, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.4f * dp, 3f * dp))))
                if (calm > .005f) orbit(look, session.origin, .6f + .4f * open, calm, aims.keys, dp)
                val chosen = aims.keys.maxOfOrNull { stage.morph(it) } ?: 0f
                val snap = stage.snap.value
                val rim = radius * grown(stage) + 3.5f * dp
                val rimLight = (1f - snap).coerceIn(0f, 1f) * open.coerceIn(0f, 1f) * stage.presence.value
                drawCircle(Brush.radialGradient(0f to Color.Transparent, .70f to look.disc.copy(alpha = 0f), .72f to look.disc.copy(alpha = .95f * rimLight), .85f to look.disc.copy(alpha = .38f * rimLight),
                    1f to look.disc.copy(alpha = 0f), center = at, radius = rim * 1.36f), rim * 1.36f, at)
                // The bridge lies on top of the dashed circle and of the halo, so both stop at its edges.
                val shown = aims.mapNotNull { (way, aim) ->
                    val m = stage.morph(way)
                    if (m < .01f) null else Triple(way, aim, bridge(at, rim - dp, aim.target, mix(aim.size * .55f, aim.size + 4.5f * dp, m)))
                }
                fun outside(draw: DrawScope.() -> Unit) = shown.mapNotNull { it.third?.body }.fold(draw) { inner, body ->
                    { clipPath(body, ClipOp.Difference) { inner() } } }.invoke(this)
                if (chosen > .01f) outside { drawCircle(look.dash, mix(75f * dp, radius, snap.coerceIn(0f, 1f)), session.origin,
                    .9f * chosen * stage.presence.value, Stroke(.85f * dp, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.4f * dp, 3f * dp)))) }
                shown.forEach { (way, aim, link) ->
                    val m = stage.morph(way)
                    val fade = m * stage.presence.value * (1f - snap).coerceIn(0f, 1f)
                    target(look.tone(actions.getValue(way)), look, aim, at, rim, link, fade, dp) }
                // Rim and warm light of the held picture. At the snap the rim takes the action's color.
                drawCircle(if (look.dark) look.node else Color(0xfffcf4ea), rim, at, open.coerceIn(0f, 1f) * stage.presence.value)
                // A thin line fills around the picture while the finger rests, until the person can be moved.
                val told = stage.hint.value * stage.presence.value * open.coerceIn(0f, 1f)
                if (told > .01f && !stage.lifted) {
                    val r = rim + 2.6f * dp
                    drawCircle(look.star, r, at, .16f * told, Stroke(1.6f * dp))
                    drawArc(look.star, -90f, 360f * stage.wait.value, false, Offset(at.x - r, at.y - r), Size(2 * r, 2 * r), .95f * told, Stroke(2f * dp, cap = StrokeCap.Round))
                }
                aims.forEach { (way, aim) ->
                    button(way, look.tone(actions.getValue(way)), look, aim, icons.getValue(way), actions[way] == Action.Chat, names.getValue(way), stage, open, dp)
                }
                val named = if (stage.lifted) 0f else 1f - stage.snap.value.coerceIn(0f, 1f)
                if (named > .01f) drawText(name, look.ink, at + Offset(-name.size.width / 2f, radius + 7f * dp), named)
                val tip = stage.tip.value
                if (tip > .01f) stage.reveal?.takeIf { it.armed }?.let { waves(look.tone(actions[it.direction] ?: return@let), look, at, rim, tip * stage.presence.value, dp) }
            } })

            Avatar(session.person, Modifier.size(with(density) { session.diameter.toDp() }).graphicsLayer {
                val at = face()
                translationX = at.x - radius
                translationY = at.y - radius
                scaleX = if (stage.lifted) 1f + .13f * stage.lift.value else grown(stage)
                scaleY = scaleX
                shape = androidx.compose.foundation.shape.CircleShape
                shadowElevation = 14f * dp * stage.lift.value
                ambientShadowColor = look.shadow
                spotShadowColor = look.shadow
            }.clearAndSetSemantics {})

            Spacer(Modifier.fillMaxSize().drawBehind {
                val shown = stage.tip.value
                val way = stage.reveal?.takeIf { it.armed }?.direction ?: return@drawBehind
                if (shown > .01f && !stage.lifted) tooltip(look.tone(actions[way] ?: return@drawBehind), look, tips[way] ?: return@drawBehind, face(), radius, shown * stage.presence.value, area, dp)
            })

            Spacer(Modifier.fillMaxSize().drawBehind {
                val shown = stage.hint.value * stage.presence.value
                if (shown < .01f) return@drawBehind
                val text = if (stage.lifted) carryOn else holdOn
                val at = face()
                val size = Size(text.size.width + 20f * dp, text.size.height + 7f * dp)
                // Between the picture and the button above it, where the finger does not cover it. Over a lifted picture it
                // stays close enough to fit under the page title.
                val low = at.y - (if (stage.lifted) radius * 1.13f + 3f * dp else radius * grown(stage) + 9.5f * dp)
                // In an outer column the small button of that side stands beside it.
                val right = if (aims.any { (way, aim) -> way == Motion.Right && aim.compact }) at.x + 10f * dp else Float.MAX_VALUE
                val left = if (aims.any { (way, aim) -> way == Motion.Left && aim.compact }) at.x - 10f * dp else -Float.MAX_VALUE
                val x = (at.x - size.width / 2).coerceAtMost(min(right, area.right) - size.width).coerceAtLeast(max(left, area.left))
                val box = Rect(Offset(x, (low - size.height).coerceAtLeast(area.top)), size)
                val tone = look.tone(Action.Chat)
                scale(.94f + .06f * shown, Offset(box.center.x, box.bottom)) {
                    halo(Path().apply { addRoundRect(RoundRect(box, CornerRadius(size.height / 2))) }, tone.tip, look.shadow.copy(alpha = .16f * shown), 8.dp, 2.dp)
                    drawRoundRect(tone.tip, box.topLeft, box.size, CornerRadius(size.height / 2), alpha = .96f * shown)
                    drawText(text, tone.tipInk, Offset(box.center.x - text.size.width / 2, box.center.y - text.size.height / 2f), shown)
                }
            })

            // Spoken and testable state of what is drawn above.
            val armed = stage.reveal?.takeIf { it.armed }?.direction?.let { actions[it] }
            val label = when {
                stage.lifted -> stringResource(R.string.arrange)
                armed != null -> stringResource(armed.tip).replace('\n', ' ')
                stage.reveal != null -> stage.reveal?.direction?.let { actions[it] }?.let { stringResource(it.label) }
                stage.hint.targetValue == 1f -> stringResource(R.string.hold_on)
                else -> null
            }
            if (label != null) Spacer(Modifier.size(1.dp).semantics {
                contentDescription = label
                if (armed != null || stage.lifted) liveRegion = LiveRegionMode.Assertive
            })
        }
    }
}

/** The held picture is slightly larger than its place in the grid, and returns to size at the snap. */
private fun grown(stage: Stage) = 1f + .08f * stage.ring.value.coerceIn(0f, 1.2f) * (1f - .6f * stage.snap.value.coerceIn(0f, 1f))

/** Concentric rings, pastel light and the four turning arrows of concept image 1. */
private fun DrawScope.orbit(look: Look, c: Offset, scale: Float, alpha: Float, open: Set<Motion>, dp: Float) {
    val u = dp * scale
    fun light(color: Color, dx: Float, dy: Float, r: Float, strength: Float) {
        val at = c + Offset(dx, dy) * u
        drawCircle(Brush.radialGradient(0f to color.copy(alpha = strength * alpha), .5f to color.copy(alpha = strength * alpha * .62f),
            1f to color.copy(alpha = 0f), center = at, radius = r * u), r * u, at)
    }
    drawCircle(Brush.radialGradient(0f to look.disc.copy(alpha = alpha), .60f to look.disc.copy(alpha = .58f * alpha),
        .82f to lerp(look.disc, look.dash, .35f).copy(alpha = .34f * alpha), 1f to look.disc.copy(alpha = 0f), center = c, radius = 128f * u), 128f * u, c)
    val k = if (look.dark) .45f else 1f
    light(if (look.dark) Color(0xff6b5c34) else Color(0xfffff3cc), -62f, -58f, 46f, .55f * k)
    light(if (look.dark) Color(0xff2b6a66) else Color(0xffd2f3f3), 78f, -54f, 42f, .60f * k)
    light(if (look.dark) Color(0xff2b5a6a) else Color(0xffd8f1f3), 84f, 42f, 42f, .55f * k)
    light(if (look.dark) Color(0xff5a3a69) else Color(0xffeed6f6), -80f, 50f, 44f, .60f * k)
    fun circle(r: Float, width: Float, strength: Float) = drawCircle(look.orbit, r * u, c, strength * alpha, Stroke(width * dp))
    val box = { r: Float -> Rect(c, r * u) }
    fun arc(r: Float, start: Float, sweep: Float, width: Float, strength: Float) = drawArc(look.orbit, start, sweep, false,
        box(r).topLeft, box(r).size, strength * alpha, Stroke(width * dp, cap = StrokeCap.Round))
    circle(56f, .9f, .28f)
    arc(56f, 168f, 108f, 1.3f, .8f)
    arc(56f, 48f, 26f, 1.3f, .7f)
    circle(75f, 1f, .55f)
    circle(103f, 6f, .16f)
    circle(103f, 3.4f, .24f)
    circle(103f, 1.4f, .95f)
    // The arrows turn into place while the ring opens. An arrow leads from one button to the next. Where a button is missing the arrows beside it are too.
    val round = listOf(Motion.Up, Motion.Right, Motion.Down, Motion.Left)
    for (turn in 0..3) if (round[turn] in open && round[(turn + 1) % 4] in open) rotate(turn * 90f - (1f - scale) * 45f, c) {
        val r = 114f * u
        val from = Math.toRadians(-64.0); val to = Math.toRadians(-23.0)
        val head = c + Offset(cos(to).toFloat(), sin(to).toFloat()) * r
        val tail = c + Offset(cos(from).toFloat(), sin(from).toFloat()) * r
        val brush = Brush.linearGradient(listOf(look.orbit.copy(alpha = 0f), look.orbit.copy(alpha = .95f * alpha)), tail, head)
        drawArc(brush, -64f, 41f, false, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), style = Stroke(1.4f * dp, cap = StrokeCap.Round))
        val way = to + PI / 2
        for (s in listOf(-1, 1)) {
            val back = way + PI + s * .62
            drawLine(look.orbit.copy(alpha = .95f * alpha), head, head + Offset(cos(back).toFloat(), sin(back).toFloat()) * (8f * u), 1.4f * dp, StrokeCap.Round)
        }
    }
}

/** Halo of the solid target and the glowing bridge from the picture to it, concept image 2. */
private fun DrawScope.target(tone: Tone, look: Look, aim: Aim, face: Offset, rim: Float, link: Bridge?, fade: Float, dp: Float) {
    if (fade < .01f) return
    val r = aim.size
    val far = r + 27f * dp
    val white = if (look.dark) lerp(look.orbit, tone.glow, .3f) else Color.White
    fun halo() {
        drawCircle(Brush.radialGradient(0f to tone.glow.copy(alpha = .9f * fade), (r + 9f * dp) / far to tone.glow.copy(alpha = .72f * fade),
            (r + 16f * dp) / far to tone.glow.copy(alpha = .34f * fade), 1f to tone.glow.copy(alpha = 0f), center = aim.target, radius = far), far, aim.target)
        // A band of light, not a line: three soft strokes over each other.
        for ((wide, strength) in listOf(5.6f to .22f, 4.2f to .30f, 2.6f to .32f))
            drawCircle(white, r + 13.6f * dp, aim.target, strength * fade * (if (look.dark) .5f else 1f), Stroke(wide * dp))
    }
    val ring = r + 4.6f * dp
    if (link == null) {
        halo()
        drawCircle(white, ring, aim.target, (if (look.dark) .22f else .46f) * fade)
    } else {
        clipPath(link.body, ClipOp.Difference) {
            halo()
            // Barely visible shade that lets the bright wall stand off the page.
            if (!look.dark) for ((wide, strength) in listOf(8f to .006f, 5f to .009f, 2.6f to .014f))
                drawPath(link.walls, Color(0xff6a5f4c), strength * fade, Stroke(wide * dp))
        }
        // Clear glass: nothing fills it. The page shows through, the color of the circle pools at its end in the
        // shape of the circle, and light starts at the wall and fades inward only.
        clipPath(link.body) {
            val pool = r + 36f * dp
            fun d(v: Float) = (r + v * dp) / pool
            val deep = if (look.dark) .8f else 1f
            drawCircle(Brush.radialGradient(0f to tone.glow.copy(alpha = deep * fade), d(5f) to tone.glow.copy(alpha = deep * fade), d(9f) to tone.glow.copy(alpha = .82f * deep * fade),
                d(14f) to tone.glow.copy(alpha = .58f * deep * fade), d(20f) to tone.glow.copy(alpha = .27f * deep * fade), d(27f) to tone.glow.copy(alpha = .10f * deep * fade),
                1f to tone.glow.copy(alpha = 0f), center = aim.target, radius = pool), pool, aim.target)
        }
        drawCircle(white, ring, aim.target, (if (look.dark) .20f else .40f) * fade)
        clipPath(link.body) {
            val step = dp / (aim.target - face).getDistance()
            val end = link.far
            val soft = (end - 6f * step).coerceAtLeast(link.near + .02f)
            val full = (end - 17f * step).coerceIn(link.near + .01f, soft - .005f)
            val low = (link.near + 12f * step).coerceAtMost(full - .005f)
            val bright = if (look.dark) .5f else 1f
            for ((reach, strength) in sheen) {
                val a = strength * fade * bright
                drawPath(link.walls, Brush.linearGradient(link.near to white.copy(alpha = .55f * a), low to white.copy(alpha = a), full to white.copy(alpha = a),
                    soft to white.copy(alpha = .6f * a), end to white.copy(alpha = 0f), start = face, end = aim.target), style = Stroke(2 * reach * dp))
            }
        }
    }
    // Soft outline of the solid circle.
    drawCircle(tone.top, r + 1f * dp, aim.target, .30f * fade)
}

/** One button of the ring. Along the drag it grows into the solid circle that pulls the picture. */
private fun DrawScope.button(way: Motion, tone: Tone, look: Look, aim: Aim, icon: VectorPainter, chat: Boolean, name: TextLayoutResult, stage: Stage, open: Float, dp: Float) {
    val m = stage.morph(way)
    val alpha = max(stage.calm, m * stage.presence.value * (1f - stage.snap.value).coerceIn(0f, 1f))
    if (alpha < .01f) return
    val flat = way.unit.y == 0f
    val gap = 8f * dp
    val glyph = 20.5f * dp
    val wide = when { aim.compact -> 19f * dp; flat -> max(42f * dp, (glyph + gap + name.size.width) / 2 + 12f * dp); else -> 34.5f * dp }
    val tall = if (aim.compact) 19f * dp else 19.5f * dp
    val at = lerp(aim.pill - way.unit * (16f * dp * (1f - open)), aim.target, m)
    val half = Size(mix(wide, aim.size, m), mix(tall, aim.size, m))
    val box = Rect(at.x - half.width, at.y - half.height, at.x + half.width, at.y + half.height)
    val round = CornerRadius(min(half.width, half.height))
    // Frosted glass: the color spreads softly around it, the inside stays see-through.
    if (alpha > .05f) halo(Path().apply { addRoundRect(RoundRect(box, round)) }, tone.pale,
        lerp(tone.ink, tone.glow, .55f).copy(alpha = (if (look.dark) .16f else .42f) * alpha * (1f - .7f * m)), 15.dp, 4.dp)
    val glass = mix(.84f, 1f, m) * alpha
    val top = lerp(lerp(tone.pale, look.card, .28f), tone.top, m)
    drawRoundRect(Brush.verticalGradient(listOf(top, lerp(tone.pale, tone.low, m)), box.top, box.bottom), box.topLeft, box.size, round, glass)
    drawRoundRect(look.edge, box.topLeft, box.size, round, Stroke(1.1f * dp), alpha * (1f - m) * .9f)
    val size = mix(if (flat) glyph else if (chat) 20.8f * dp else 22.5f * dp, aim.size * (if (chat) 1.01f else 1.12f), m)
    val words = !aim.compact && flat
    // Both side icons face the picture, as drawn in the concept.
    val aside = if (words) -way.unit.x * (name.size.width + gap) / 2 * (1f - m) else 0f
    translate(at.x + aside - size / 2, at.y - size / 2) { with(icon) { draw(Size(size, size), alpha, ColorFilter.tint(lerp(tone.ink, Color.White, m))) } }
    val text = alpha * (1f - 2.5f * m).coerceIn(0f, 1f)
    if (text > .01f) {
        if (words) drawText(name, tone.ink, Offset(at.x + way.unit.x * (glyph + gap) / 2 - name.size.width / 2, at.y - name.size.height / 2f), text)
        else if (!flat) drawText(name, look.soft, Offset(at.x - name.size.width / 2,
            if (way == Motion.Up) box.top - 5f * dp - name.size.height else box.bottom + 5f * dp), text)
    }
}

/** Rings that settle around the picture when letting go will act, concept image 3. */
private fun DrawScope.waves(tone: Tone, look: Look, c: Offset, rim: Float, amount: Float, dp: Float) {
    val a = amount.coerceIn(0f, 1f)
    val far = rim + 46f * dp
    drawCircle(Brush.radialGradient(0f to tone.glow.copy(alpha = .55f * a), rim / far to tone.glow.copy(alpha = .55f * a), (rim + 12f * dp) / far to tone.glow.copy(alpha = .12f * a), 1f to tone.glow.copy(alpha = 0f), center = c, radius = far), far, c)
    drawCircle(tone.glow, rim + 5f * dp * amount, c, .35f * a)
    drawCircle(tone.glow, rim + 3.4f * dp * amount, c, a)
    drawCircle(if (look.dark) look.node else Color.White, rim - 1f * dp, c, a)
    listOf(14f to .75f, 25f to .48f, 37f to .24f).forEach { (gap, strength) ->
        drawCircle(tone.glow, rim + gap * dp * (.55f + .45f * amount), c, strength * a, Stroke(1.1f * dp))
    }
}

/** Corner of the label that names the action. It keeps clear of the finger: above the picture, below it only at the top edge. */
fun tipCorner(face: Offset, radius: Float, size: Size, gap: Float, area: Rect): Offset {
    val x = (face.x - size.width / 2).coerceIn(area.left, max(area.left, area.right - size.width))
    val above = face.y - radius - gap - size.height
    return Offset(x, if (above >= area.top) above else face.y + radius + gap)
}

private fun DrawScope.tooltip(tone: Tone, look: Look, text: TextLayoutResult, face: Offset, radius: Float, amount: Float, area: Rect, dp: Float) {
    val size = Size(text.size.width + 40f * dp, text.size.height + 16f * dp)
    val at = tipCorner(face, radius, size, 17f * dp, area)
    val above = at.y < face.y
    val box = Rect(at, size)
    val tipX = face.x.coerceIn(box.left + 24f * dp, box.right - 24f * dp)
    val path = Path().apply {
        addRoundRect(RoundRect(box, CornerRadius(15f * dp)))
        val y = if (above) box.bottom else box.top
        val s = if (above) 1f else -1f
        val nose = Path().apply {
            moveTo(tipX - 10f * dp, y - s * dp); quadraticTo(tipX - 4f * dp, y, tipX - 1.5f * dp, y + s * 6f * dp)
            quadraticTo(tipX, y + s * 8f * dp, tipX + 1.5f * dp, y + s * 6f * dp); quadraticTo(tipX + 4f * dp, y, tipX + 10f * dp, y - s * dp); close()
        }
        op(this, nose, PathOperation.Union)
    }
    val a = amount.coerceIn(0f, 1f)
    scale(.9f + .1f * amount, Offset(tipX, if (above) box.bottom else box.top)) {
        halo(path, tone.tip, lerp(tone.low, look.shadow, .4f).copy(alpha = .28f * a), 12.dp, 4.dp)
        drawPath(path, Brush.verticalGradient(listOf(tone.tip, lerp(tone.tip, tone.pale, .6f)), box.top, box.bottom), .97f * a)
        drawPath(path, look.edge, .9f * a, Stroke(1.2f * dp))
        drawText(text, tone.tipInk, Offset(box.center.x - text.size.width / 2, box.center.y - text.size.height / 2f), a)
    }
}
