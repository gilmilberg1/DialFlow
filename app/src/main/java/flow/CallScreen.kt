package flow

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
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
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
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

/** What a call screen asks for besides the call itself. Each of these leaves the screen. */
interface Turn {

    fun canPreviewSms() = true
    fun showReplies(show: () -> Unit) = show()
    /** WhatsApp with the caller. A call that still rings is declined first. */
    fun chat(leg: Leg) {}
    fun message(leg: Leg) {}
    fun favorites() {}
    fun redial(leg: Leg) {}
    fun close() {}
}

/** Never empty, because Android refuses a call notification without a name. */
fun android.content.Context.nameOf(leg: Leg): String = when {
    leg.members.isNotEmpty() -> getString(R.string.conference)
    !leg.who?.name.isNullOrBlank() -> leg.who!!.name
    leg.shown == Shown.Hidden -> getString(R.string.hidden_number)
    leg.shown == Shown.Payphone -> getString(R.string.payphone)
    leg.shown == Shown.Voicemail -> getString(R.string.voicemail)
    leg.number.isNotBlank() -> "\u2066${leg.number}\u2069"
    else -> getString(R.string.unknown_number)
}

private object Nobody : Hand {
    override fun answer(id: String) {}
    override fun endAndAnswer(id: String) {}
    override fun decline(id: String, text: String?) {}
    override fun hangUp(id: String) {}
    override fun hold(id: String, on: Boolean) {}
    override fun swap() {}
    override fun merge() {}
    override fun mute(on: Boolean) {}
    override fun route(way: Way) {}
    override fun tone(key: Char) {}
    override fun toneOff() {}
    override fun digits(id: String, send: Boolean) {}
    override fun choose(id: String, sim: String?) {}
}

/** How long the end of a call stays before the screen leaves by itself. */
const val END_MS = 1500
/** Somebody who touches the page of an ended call wants something of it, so it stays this long after each touch. */
const val END_TOUCHED_MS = 4000
/** A touch this soon after the end was still meant for the call. */
private const val END_DEAF_MS = 500L

/** Nothing moves by itself. For tests, for pictures, and for a phone whose owner has switched animations off. */
val LocalStill = staticCompositionLocalOf { false }
private val LocalPaper = staticCompositionLocalOf { Paper(1f, 756f, 1344f) }
private val LocalTint = staticCompositionLocalOf { DayCall }
private val LocalPageSide = staticCompositionLocalOf { LayoutDirection.Rtl }

private val ease = CubicBezierEasing(.2f, 0f, 0f, 1f)
private fun <T> soft() = spring<T>(dampingRatio = .84f, stiffness = 210f)

/** Centers its content on a point of the drawing. Reading [spot] here means that a movement measures and composes nothing. */
private fun Modifier.at(k: Float, spot: () -> Offset) = layout { item, _ ->
    val placed = item.measure(Constraints())
    layout(placed.width, placed.height) {
        val p = spot()
        placed.place((p.x * k - placed.width / 2f).roundToInt(), (p.y * k - placed.height / 2f).roundToInt())
    }
}
@Composable private fun Modifier.at(x: Float, y: Float) = LocalPaper.current.let { p -> at(p.k) { Offset(p.cx - 378f + x, y) } }
@Composable private fun u(units: Float): Dp = with(LocalDensity.current) { (units * LocalPaper.current.k).toDp() }

@Composable
private fun Word(text: String, size: Float, color: Color, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Normal, wide: Float = 640f, lines: Int = 1, align: TextAlign = TextAlign.Center) {
    val k = LocalPaper.current.k
    val sp = with(LocalDensity.current) { (size * k).toSp() }
    CompositionLocalProvider(LocalLayoutDirection provides LocalPageSide.current) {
        Text(text, modifier.widthIn(max = u(wide)), color = color, fontSize = sp, lineHeight = sp * 1.22f, fontWeight = weight, maxLines = lines, overflow = TextOverflow.Ellipsis, textAlign = align)
    }
}

/** The owner wants the name of the caller as large as it gets, see docs/CALLS.md. */
private const val NAME_WIDE = 690f
/** [size], or as much of it as lets [name] stand on one line. What is longer still ends in dots. */
@Composable
private fun fitted(name: String, size: Float): Float {
    val k = LocalPaper.current.k
    val density = LocalDensity.current
    val style = LocalTextStyle.current
    val measurer = rememberTextMeasurer()
    return remember(name, size, k, density, style) {
        val width = measurer.measure(name, style.copy(fontSize = with(density) { (size * k).toSp() }, fontWeight = FontWeight.Bold), softWrap = false, maxLines = 1).size.width
        (size * min(1f, NAME_WIDE * k / max(1, width))).coerceAtLeast(36f)
    }
}

/** Where a picture stands: its middle and its radius in units of the drawing. */
private data class Spot(val x: Float, val y: Float, val r: Float)
private val spots = TwoWayConverter<Spot, AnimationVector3D>({ AnimationVector3D(it.x, it.y, it.r) }, { Spot(it.v1, it.v2, it.v3) })

/** The heights of all blocks for one scene. A phone taller than the drawing shares its extra room between them. */
private class Plan(paper: Paper, scene: Scene, two: Boolean, keys: Boolean, foot: Float) {
    private val more = paper.extra
    val head = more * when { keys -> .22f; scene == Scene.Incoming -> .34f; else -> .30f }
    val ring = !keys && !two && (scene == Scene.Talking || scene == Scene.Holding || scene == Scene.Dialing || scene == Scene.Choosing)
    val title = 193f + more * .39f
    val face = if (ring) 708f + more * .5f else head + when { keys -> 238f; scene == Scene.Incoming -> if (two) 478f else 425f; else -> 365f }
    val radius = when { keys -> 50f; scene == Scene.Incoming -> 118f; else -> 90f }
    /** Pictures 1 and 2 are drawn at this size, the ring grows and shrinks with the picture. */
    val scale = if (scene == Scene.Incoming) 1f else radius / 90f
    val grid = more * .60f
    val bottom = more - foot
    val card = 100f + head * .55f
}

@Composable
fun CallScreen(board: Board, hand: Hand? = null, beside: Turn = object : Turn {}, covered: Boolean = false, vibrate: Boolean = true, keysOpen: Boolean = false, now: () -> Long = System::currentTimeMillis) {
    val desk = hand ?: Nobody
    val look = LocalLook.current
    val tint = if (look.dark) NightCall else DayCall
    val still = LocalStill.current
    val side = LocalLayoutDirection.current
    val density = LocalDensity.current
    val clock = remember { mutableFloatStateOf(.9f) }
    if (!still) LaunchedEffect(Unit) {
        // The calm movements need no more than 60 pictures a second, also on a screen that can show 120.
        val start = withFrameNanos { it }
        var last = 0L
        while (true) withFrameNanos { if (it - last > 14_000_000) { last = it; clock.floatValue = .9f + (it - start) / 1e9f } }
    }
    val foot = WindowInsets.navigationBars.getBottom(density)
    BoxWithConstraints(Modifier.fillMaxSize().background(look.canvas)) {
        val paper = remember(constraints) { Paper.of(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()) }
        // The size of the letters belongs to the drawing. Large text is honored up to where the screen still holds together.
        val letters = density.fontScale.coerceIn(1f, 1.12f)
        CompositionLocalProvider(LocalPaper provides paper, LocalTint provides tint, LocalPageSide provides side, LocalLayoutDirection provides LayoutDirection.Ltr,
            LocalDensity provides Density(density.density, letters)) {
            // Physical left and right are the same in every language, so everything inside is placed from the left.
            val touch = remember { Touch() }
            Box(Modifier.fillMaxSize().pointerInput(touch) { awaitEachGesture { awaitFirstDown(false, PointerEventPass.Initial); touch.came() } }) {
                Scenery(board, desk, beside, clock, covered, vibrate, keysOpen, (foot / paper.k - 66f).coerceIn(0f, 70f), touch, now)
            }
        }
    }
}

/** Tells the page that a finger came down anywhere on it. */
private class Touch { var came: () -> Unit = {} }

@Composable
private fun BoxScope.Scenery(board: Board, hand: Hand, beside: Turn, clock: State<Float>, covered: Boolean, vibrate: Boolean, keysOpen: Boolean, foot: Float, touch: Touch, now: () -> Long) {
    val paper = LocalPaper.current
    val tint = LocalTint.current
    val still = LocalStill.current
    val haptic = LocalHapticFeedback.current
    // The last call stays on the page while the page leaves.
    var kept by remember { mutableStateOf(board) }
    if (board.front != null) kept = board
    val shown = if (board.front != null) board else kept
    val leg = shown.front ?: return
    val other = shown.other
    val scene = shown.scene
    val latest by rememberUpdatedState(shown)
    var keys by remember { mutableStateOf(keysOpen) }
    if (scene != Scene.Talking && scene != Scene.Dialing) keys = false
    var typed by remember(leg.id) { mutableStateOf("") }
    var replies by remember { mutableStateOf<String?>(null) }
    var ways by remember { mutableStateOf(false) }
    val plan = remember(paper, scene, other != null, keys, foot) { Plan(paper, scene, other != null, keys, foot) }

    @Composable fun part(on: Boolean, ms: Int = 420): State<Float> = if (still) rememberUpdatedState(if (on) 1f else 0f) else animateFloatAsState(if (on) 1f else 0f, tween(ms, easing = ease), label = "part")
    val rings = part(scene == Scene.Incoming, 480)
    val talks = part(scene == Scene.Talking || scene == Scene.Dialing, 560)
    val speaks = part(scene == Scene.Talking, 700)
    val dials = part(scene == Scene.Dialing || scene == Scene.Choosing)
    val waits = part(scene == Scene.Holding, 560)
    val over = part(scene == Scene.Ended, 420)
    val life = part(!shown.sound.muted, 500)
    val pads = part(keys, 380)
    val pair = part(other != null && scene != Scene.Incoming)

    // The pull of the picture. Everything that answers to it is read while drawing only.
    val pull = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var reveal by remember(leg.id) { mutableStateOf<Reveal?>(null) }
    var preview by remember(leg.id, scene) { mutableStateOf<String?>(null) }
    val autoText = if (scene == Scene.Incoming && !covered && Can.Message in leg.can &&
        leg.shown == Shown.Number && leg.number.isNotBlank() && LocalContext.current.unlocked) {
        val context = LocalContext.current
        val data by remember(context) { context.replies }.collectAsState(initial = null)
        data?.takeIf { it[autoSmsKey] == true }?.replyFor(leg.who?.person?.key, stringResource(R.string.reply_1))
    } else null
    val scope = rememberCoroutineScope()

    // Every call has its own picture and carries it from place to place.
    val places = remember { mutableStateMapOf<String, Animatable<Spot, AnimationVector3D>>() }
    val big = Spot(paper.cx, plan.face, plan.radius)
    val small = Spot(paper.cx + 170f, plan.card, 26f)
    for ((one, goal) in listOfNotNull(leg to big, other?.let { it to small })) {
        val place = places.getOrPut(one.id) { Animatable(if (goal == big) goal.copy(r = goal.r * .86f) else goal, spots) }
        LaunchedEffect(one.id, goal, still) { if (still) place.snapTo(goal) else place.animateTo(goal, soft()) }
    }
    LaunchedEffect(leg.id, other?.id) { places.keys.retainAll(setOfNotNull(leg.id, other?.id)) }

    val closing = remember(leg.id) { Animatable(0f) }
    var touched by remember(leg.id) { mutableIntStateOf(0) }
    val ended = remember(leg.id, scene == Scene.Ended) { android.os.SystemClock.uptimeMillis() }
    SideEffect { touch.came = { if (scene == Scene.Ended && android.os.SystemClock.uptimeMillis() - ended > END_DEAF_MS) touched++ } }
    if (scene == Scene.Ended) LaunchedEffect(leg.id, touched) {
        val time = if (touched == 0) END_MS else END_TOUCHED_MS
        if (still) { closing.snapTo(.65f); delay(time.toLong()) } else {
            if (touched > 0) closing.animateTo(0f, tween(180))
            closing.animateTo(1f, tween(time, easing = LinearEasing))
        }
        beside.close()
    }

    val scratch = remember { Path() }
    Canvas(Modifier.fillMaxSize().clearAndSetSemantics {}) {
        val place = if (still) big else places[leg.id]?.value ?: big
        val k = paper.k
        val c = Offset(place.x, place.y) * k
        val t = clock.value
        val s = k * place.r / if (scene == Scene.Incoming) 118f else 90f
        val seen = reveal
        val open = rings.value
        orbit(tint, c, k * place.r / 118f, t, open, seen?.direction, seen?.progress ?: 0f)
        if (plan.ring) {
            drawCircle(tint.soft.copy(.1f), 270f*k, c, style = Stroke(1.4f*k))
            drawCircle(Color.White.copy(.52f), 254f*k, c, style = Stroke(2f*k))
        }
        voice(tint, scratch, c, s, t, talks.value * (1f - open), .25f + .75f * life.value, speaks.value)
        calling(tint, c, s, t, dials.value * (1f - open), 104f, 300f, if (tint.dark) Color(0xff74d9a3) else Color(0xff7fd6a2))
        quiet(tint, c, s, t, waits.value * (1f - open))
        ended(tint, c, s, over.value * (1f - open), closing.value)
        trade(scratch, paper, plan.card - 104f, plan.face - 365f, pair.value * (1f - open) * (1f - pads.value) * if (scene == Scene.Ended) 0f else 1f)
    }

    // The other call, as a card at the top.
    Appear(other != null, from = -60f) { other?.let { OtherCard(it, plan.card, now) { if (latest.swaps) hand.swap() else if (it.state == LegState.Held) hand.hold(it.id, false) } } }

    val row = plan.ring || keys || (other != null && scene != Scene.Incoming)
    val stateText = stringResource(when (scene) {
        Scene.Incoming -> R.string.call_incoming
        Scene.Dialing, Scene.Choosing -> R.string.call_dialing
        Scene.Holding -> R.string.call_held
        Scene.Ended -> when (leg.finish) { Finish.Busy -> R.string.call_busy; Finish.Failed -> R.string.call_failed; else -> R.string.call_ended }
        else -> if (leg.members.isNotEmpty()) R.string.conference else R.string.call_active
    })
    val top = rememberFresh(Triple(scene == Scene.Incoming, row, leg.id))
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = top.value }) {
    if (scene == Scene.Incoming) Row(Modifier.at(378f, plan.face - if (other != null) 297f else 304f).background(tint.state.copy(alpha = .85f), CircleShape).padding(horizontal = u(19f)).height(u(50f)),
        Arrangement.spacedBy(u(15f)), Alignment.CenterVertically) {
        Word(stateText, 25f, tint.soft)
        leg.sim?.let { sim -> Box(Modifier.background(tint.chip, RoundedCornerShape(u(8f))).padding(horizontal = u(9f)).height(u(30f)), contentAlignment = Alignment.Center) { Word(sim, 19f, tint.chipInk, weight = FontWeight.Medium) } }
    } else if (row) Row(Modifier.at(378f, if (plan.ring) plan.title - 81f else if (keys) plan.face - 122f else plan.face - 171f), Arrangement.spacedBy(u(13f)), Alignment.CenterVertically) {
        Word(stateText, 26f, tint.soft); leg.sim?.let { SimChip(it) }
    } else {
        leg.sim?.let { Box(Modifier.at(378f, plan.face - 230.5f)) { SimChip(it) } }
        Word(stateText, 27f, tint.soft, Modifier.at(378f, plan.face - 180f).semantics { liveRegion = LiveRegionMode.Polite })
    }
    }

    if (scene == Scene.Incoming) Ways(leg, plan.face, reveal, rings)

    // Pictures come after the ring, so that a pulled one passes over the labels. Each keeps its own identity while two trade places.
    for (one in shown.legs) if (one.id == leg.id || one.id == other?.id) key(one.id) {
        val main = one.id == leg.id
        places[one.id]?.let { place ->
            Face(one, {
                // Without animations it stands in its place at once, not one picture later.
                val spot = if (still) (if (main) big else small) else place.value
                // Between the card and the ring a picture travels on an arc, the two on opposite sides, so that they pass each other.
                val way = ((spot.r - small.r) / (90f - small.r)).coerceIn(0f, 1f)
                val bend = if (other == null || scene == Scene.Incoming) 0f else sin(PI.toFloat() * way) * if (main) 58f else -58f
                // Pulled, it makes itself small so that the label it heads for stays readable.
                if (main) Spot(spot.x + bend + pull.value.x, spot.y + pull.value.y, spot.r * (1f - .24f * min(1f, pull.value.getDistance() / 100f))) else spot.copy(x = spot.x + bend)
            }, main && scene == Scene.Holding, Modifier.zIndex(if (main) 2f else 1f), if (main) over else null)
        }
    }
    // The finger works on a still surface over the picture, because the picture itself moves away under it.
    if (scene == Scene.Incoming) Box(Modifier.zIndex(3f).at(378f, plan.face).size(u(250f)).clip(CircleShape).answering(leg, covered, paper, { beside.showReplies { replies = leg.id } }, { r, armed ->
        if (armed && vibrate) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (r?.direction != Motion.Left) preview = null
        else if (reveal?.direction != Motion.Left && beside.canPreviewSms()) preview = autoText
        reveal = r
    }, { move -> scope.launch { pull.snapTo(move) } }) { way ->
        when (way) {
            Pull.Answer -> hand.answer(leg.id)
            Pull.Decline -> hand.decline(leg.id)
            Pull.Chat -> beside.chat(leg)
            Pull.Reply -> {
                val text = preview
                if (text != null && text == autoText && beside.canPreviewSms()) hand.decline(leg.id, text)
                else beside.showReplies { replies = leg.id }
            }
            null -> Unit
        }
        preview = null
        scope.launch {
            // An answered or declined call leaves the picture where it was pulled until the next scene takes it on.
            if (way == Pull.Answer || way == Pull.Decline) delay(420)
            reveal = null
            pull.animateTo(Offset.Zero, spring(dampingRatio = .72f, stiffness = 380f))
        }
    })

    // Name, number and time.
    val named = LocalContext.current
    val name = named.nameOf(leg)
    // Two calls leave less height between the picture and the buttons.
    val tight = other != null && scene != Scene.Incoming
    val names = if (plan.ring) plan.title + 11f else plan.face + when { keys -> 105f; scene == Scene.Incoming -> 355f; tight -> 163f; else -> 171f }
    val size = if (keys) 38f * when { name.length > 22 -> .62f; name.length > 13 -> .78f; else -> 1f } else fitted(name, if (scene == Scene.Incoming) 92f else 84f)
    /** How far the lines under the name give way to its size. */
    val give = if (tight) 22f else 26f
    val fresh = rememberFresh(leg.id)
    val line = remember(leg.id) { Animatable(names) }
    val grow = remember(leg.id) { Animatable(size) }
    LaunchedEffect(leg.id, names, size) { if (still) { line.snapTo(names); grow.snapTo(size) } else { launch { grow.animateTo(size, soft()) }; line.animateTo(names, soft()) } }
    Word(name, size, tint.ink, Modifier.at(paper.k) { Offset(paper.cx, if (still) names else line.value) }.graphicsLayer { alpha = fresh.value; val g = if (still) 1f else grow.value / size; scaleX = g; scaleY = g }.semantics { heading() }, FontWeight.Bold, wide = NAME_WIDE + 8f)
    val below = rememberFresh(leg.id to (scene to keys))
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = below.value }) {
    if (scene == Scene.Incoming) {
        val label = leg.who?.label
        val plain = "\u2066${leg.number}\u2069"
        val line = if (name == plain || leg.number.isEmpty()) label.orEmpty() else listOfNotNull(label, plain).joinToString(" \u2022 ")
        if (line.isNotEmpty()) Word(line, 28f, if (tint.dark) tint.soft else Color(0xff5b6478), Modifier.at(378f, names + 59f + give))
        val hint = when {
            covered -> stringResource(R.string.covered)
            other != null && Can.Drop in leg.can -> stringResource(R.string.answer_drops, named.nameOf(other))
            other?.state == LegState.Active -> stringResource(R.string.answer_holds, named.nameOf(other))
            else -> null
        }
        if (hint != null) CompositionLocalProvider(LocalLayoutDirection provides LocalPageSide.current) { Row(Modifier.at(378f, names + 104f + give), Arrangement.spacedBy(u(9f)), Alignment.CenterVertically) {
            if (!covered) Icon(CallGlyphs.pause, null, Modifier.size(u(21f)), tint = tint.amber)
            Word(hint, 23f, if (covered) tint.soft else tint.amber)
        } }
    } else if (!keys) {
        val y = names + 54f + give
        when (scene) {
            Scene.Holding -> Word(stringResource(R.string.held_line), 25f, tint.amber, Modifier.at(378f, y))
            Scene.Ended -> {
                val line = leg.note ?: if (leg.seconds > 0) stringResource(R.string.lasted, "\u2066${clock(leg.seconds)}\u2069") else null
                if (line != null) Word(line, 26f, tint.mute, Modifier.at(378f, y), lines = 2)
            }
            else -> {
                val line = leg.members.filter { it.isNotBlank() }.joinToString(", ").ifEmpty { leg.who?.label.orEmpty() }
                if (scene == Scene.Talking && shown.sound.muted) {
                    Word(stringResource(R.string.cannot_hear), 27f, tint.red, Modifier.at(378f, y))
                } else if (line.isNotEmpty() || scene == Scene.Talking) Row(Modifier.at(378f, y), Arrangement.spacedBy(u(12f)), Alignment.CenterVertically) {
                    if (line.isNotEmpty()) Word(line, 26f, tint.green, wide = 520f)
                    if (scene == Scene.Talking) Equalizer(clock, life)
                }
            }
        }
    }
    if (scene == Scene.Talking || scene == Scene.Holding) Box(Modifier.at(378f, if (keys) plan.face + 150f else names + 110f + give)) {
        Timer(leg.since, if (keys) 28f else 34f, scene == Scene.Holding, clock, now)
    }
    }

    // The six buttons, or the keys that rise in their place.
    val sound = shown.sound
    val buttons = scene == Scene.Talking || scene == Scene.Holding || scene == Scene.Dialing || scene == Scene.Choosing
    Appear(buttons && !keys, from = 46f) {
        Box(Modifier.matchParentSize()) {
            val holding = scene == Scene.Holding
            val y = 748f + plan.grid
            val y2 = 938f + plan.grid
            val speaker = sound.of(WayKind.Speaker).firstOrNull()
            val loud = sound.current?.kind == WayKind.Speaker
            val blue = sound.of(WayKind.Bluetooth)
            val onBlue = sound.current?.kind == WayKind.Bluetooth
            CallButton(plan, clock, Drop.Keys, 215f, y, CallGlyphs.keys, stringResource(R.string.call_keys), enabled = !holding) { keys = true }
            CallButton(plan, clock, Drop.Speaker, 378f, y, CallGlyphs.speaker, stringResource(if (loud) R.string.speaker_on else R.string.speaker), loud, speaker != null) {
                (if (loud) sound.quiet else speaker)?.let(hand::route)
            }
            CallButton(plan, clock, Drop.Mute, 541f, y, if (sound.muted) CallGlyphs.silent else Glyphs.mic, stringResource(if (sound.muted) R.string.muted else R.string.mute), sound.muted && !holding, !holding) { hand.mute(!sound.muted) }
            if (other == null) {
                CallButton(plan, clock, Drop.Add, 215f, y2, CallGlyphs.add, stringResource(R.string.add_call), enabled = scene == Scene.Talking || holding) { beside.favorites() }
                CallButton(plan, clock, Drop.Hold, 378f, y2, if (holding) CallGlyphs.play else CallGlyphs.pause, stringResource(if (holding) R.string.resume else R.string.hold), holding, holding || (scene == Scene.Talking && Can.Hold in leg.can)) { hand.hold(leg.id, !holding) }
            } else {
                CallButton(plan, clock, Drop.Add, 215f, y2, CallGlyphs.merge, stringResource(R.string.merge), enabled = shown.joins) { hand.merge() }
                CallButton(plan, clock, Drop.Hold, 378f, y2, CallGlyphs.swap, stringResource(R.string.swap), enabled = shown.swaps) { hand.swap() }
            }
            val device = sound.current?.takeIf { onBlue }?.name?.takeIf { it.isNotBlank() }
            CallButton(plan, clock, Drop.Bluetooth, 541f, y2, CallGlyphs.bluetooth, device ?: stringResource(R.string.bluetooth), onBlue, blue.isNotEmpty()) {
                if (blue.size > 1) ways = true else (if (onBlue) sound.quiet else blue.firstOrNull())?.let(hand::route)
            }
        }
    }
    Appear(keys, from = 120f) {
        Box(Modifier.matchParentSize()) {
            Typed(typed, 466f + plan.head + (plan.grid - plan.head) * .3f)
            CallKeys(582f + plan.grid * .8f, vibrate, { typed = (typed + it).takeLast(18); hand.tone(it) }) { hand.toneOff() }
        }
    }
    leg.digits?.let { digits -> WidePill(plan.bottom + 1050f, stringResource(R.string.send_digits, "\u2066$digits\u2069"), CallGlyphs.keys, tint.green) { hand.digits(leg.id, true) } }

    var handleProgress by remember(leg.id, scene) { mutableFloatStateOf(0f) }
    val thirdAlpha by animateFloatAsState((1f - handleProgress * 1.8f).coerceIn(0f, 1f), tween(90), label = "third")
    // A third choice above the bottom.
    if (scene == Scene.Incoming) {
        val active = other?.takeIf { it.state == LegState.Active }
        val sms = preview
        if (sms != null && sms == autoText) {
            Column(Modifier.at(378f, plan.bottom + 1002f).width(u(646f))
                .background(tint.pill, RoundedCornerShape(u(32f))).padding(horizontal = u(22f), vertical = u(12f)),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Word(stringResource(if (reveal?.armed == true) R.string.sms_release else R.string.sms_pull),
                    23f, tint.chipInk, weight = FontWeight.Medium)
                Word(sms, 27f, tint.ink, wide = 600f, lines = 3)
            }
        } else if (thirdAlpha > .01f) Box(Modifier.matchParentSize().graphicsLayer { alpha = thirdAlpha }) {
            if (active != null) WidePill(plan.bottom + 1030f, stringResource(R.string.end_and_answer, named.nameOf(active)), CallGlyphs.down, tint.redSoft) { hand.endAndAnswer(leg.id) }
            else if (Can.Message in leg.can) WidePill(plan.bottom + 1033f, stringResource(R.string.reply), CallGlyphs.message, tint.soft, below = true) { beside.showReplies { replies = leg.id } }
        }
    }
    Appear(scene == Scene.Ended && leg.who?.chats == true, from = 30f) { WidePill(plan.face + 381f, stringResource(R.string.chat), Glyphs.conversation, tint.green) { beside.chat(leg) } }

    Bottom(shown, leg, plan.bottom, rings, over, clock, covered, keys, vibrate, { handleProgress = it }, hand, beside) { keys = false }

    if (replies != null && replies == leg.id && scene == Scene.Incoming) ReplyTray(leg, { replies = null }, { replies = null; beside.message(leg) }) { text -> replies = null; hand.decline(leg.id, text) }
    if (ways) WayTray(sound, { ways = false }) { hand.route(it) }
    if (scene == Scene.Choosing) SimTray(remember(leg.id) { hand.sims(leg.id) }, { hand.choose(leg.id, null) }) { hand.choose(leg.id, it) }
}

/** Comes in softly whenever [key] changes. */
@Composable
private fun rememberFresh(key: Any): State<Float> {
    val still = LocalStill.current
    val at = remember(key) { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(key) { at.animateTo(1f, tween(340, 60, ease)) }
    return at.asState()
}

/** Fades in while it settles into its place, and leaves the same way. */
@Composable
private fun Appear(on: Boolean, from: Float, content: @Composable BoxScope.() -> Unit) {
    val still = LocalStill.current
    val k = LocalPaper.current.k
    val at by if (still) rememberUpdatedState(if (on) 1f else 0f) else animateFloatAsState(if (on) 1f else 0f, tween(if (on) 380 else 200, easing = ease), label = "appear")
    val here by remember { derivedStateOf { at > .01f } }
    if (on || here) Box(Modifier.fillMaxSize().graphicsLayer { alpha = at; translationY = (1f - at) * from * k }, content = content)
}

@Composable
private fun SimChip(text: String) {
    val tint = LocalTint.current
    Row(Modifier.height(u(37f)).background(tint.chip, CircleShape).border(u(1.7f), tint.chipRim, CircleShape).padding(start = u(17f), end = u(16f)), Arrangement.spacedBy(u(10f)), Alignment.CenterVertically) {
        Box(contentAlignment = Alignment.Center) {
            Icon(CallGlyphs.sim, null, Modifier.size(u(23f)), tint = tint.chipInk)
            Word(text.filter(Char::isDigit), 12f, tint.chipInk, Modifier.clearAndSetSemantics {}, FontWeight.Bold)
        }
        Word(text, 20f, tint.chipInk, weight = FontWeight.Medium)
    }
}

/** The picture of a caller in its light rim. Without a picture it carries the initials, and a hidden caller a plain figure. */
@Composable
private fun Face(leg: Leg, spot: () -> Spot, held: Boolean, modifier: Modifier = Modifier, over: State<Float>? = null) {
    val paper = LocalPaper.current
    val tint = LocalTint.current
    val look = LocalLook.current
    val name = leg.who?.name.orEmpty()
    val (ground, ink) = look.ground(name.ifEmpty { leg.number })
    val full = 118f
    // Drawn once at the largest size and scaled by its layer, so that growing and shrinking never decodes or measures.
    Box(modifier.at(paper.k) { spot().let { Offset(it.x, it.y) } }.graphicsLayer { val s = spot().r / full; scaleX = s; scaleY = s }.size(u((full + 9f) * 2)), contentAlignment = Alignment.Center) {
        Box(Modifier.size(u((full + 9f) * 2)).soft(3.dp, CircleShape, look).background(tint.ring, CircleShape))
        Box(Modifier.size(u(full * 2)).clip(CircleShape).background(ground), contentAlignment = Alignment.Center) {
            val face = leg.who?.face
            val bare = remember(leg.id) { booleanArrayOf(false) }
            if (face == null) {
                SideEffect { bare[0] = true }
                val letters = name.split(' ').filter { it.isNotEmpty() && it[0].isLetter() }.take(2).joinToString("") { it.take(1) }.uppercase()
                if (letters.isEmpty()) Icon(Glyphs.person, null, Modifier.size(u(full * .9f)), tint = ink)
                else Word(letters, full * .62f, ink, Modifier.clearAndSetSemantics {}, FontWeight.Medium)
            } else {
                // A picture that is there from the start stands there. Only one that comes later fades in over the initials.
                val fresh = remember(face) { Animatable(if (bare[0]) 0f else 1f) }
                val still = LocalStill.current
                LaunchedEffect(face) { if (still) fresh.snapTo(1f) else fresh.animateTo(1f, tween(320)) }
                Image(face, null, Modifier.fillMaxSize().graphicsLayer { alpha = if (still) 1f else fresh.value }, contentScale = ContentScale.Crop,
                    colorFilter = over?.value?.takeIf { it > .01f }?.let { v -> ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1f - .22f * v) }) })
            }
        }
        if (held) Box(Modifier.align(Alignment.Center).offset(u(70f * full / 90f), u(70f * full / 90f)).size(u(66f)).soft(3.dp, CircleShape, look).background(if (tint.dark) Color(0xff3a3020) else Color(0xfffdf6ea), CircleShape)
            .border(u(2f), Color(0xffedcf9f).copy(alpha = if (tint.dark) .4f else 1f), CircleShape), contentAlignment = Alignment.Center) { Icon(CallGlyphs.pause, null, Modifier.size(u(33f)), tint = tint.amber) }
    }
}

@Composable
private fun OtherCard(leg: Leg, y: Float, now: () -> Long, touch: () -> Unit) {
    val tint = LocalTint.current
    val look = LocalLook.current
    val held = leg.state == LegState.Held
    val name = LocalContext.current.nameOf(leg)
    val line = stringResource(if (held) R.string.card_held else R.string.card_talking)
    Row(Modifier.at(378f, y).size(u(420f), u(76f)).tappable("$name, $line", depth = .98f, onClick = touch).soft(4.dp, CircleShape, look).background(tint.pill, CircleShape)
        .border(u(1.5f), if (tint.dark) tint.rim else Color.White, CircleShape).padding(start = u(21f), end = u(84f)), verticalAlignment = Alignment.CenterVertically) {
        if (held) Box(Modifier.size(u(46f)).background(if (tint.dark) Color(0xff3a3020) else Color(0xfffdf1dd), CircleShape), contentAlignment = Alignment.Center) { Icon(CallGlyphs.pause, null, Modifier.size(u(22f)), tint = tint.amber) }
        else Equalizer(null, null, Modifier.padding(horizontal = u(8f)))
        Spacer(Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End) {
            Word(name, 25f, tint.ink, weight = FontWeight.SemiBold, wide = 250f)
            Row(horizontalArrangement = Arrangement.spacedBy(u(8f))) {
                val ink = if (held) tint.amber else tint.green
                Word(running(leg.since, now), 19f, ink, weight = FontWeight.Medium)
                Word(line, 19f, ink)
            }
        }
    }
}

/** Time since [since], renewed on the second. */
@Composable
internal fun running(since: Long, now: () -> Long): String {
    val text by produceState(clock(((now() - since) / 1000).coerceAtLeast(0)), since) {
        while (true) {
            val ms = (now() - since).coerceAtLeast(0)
            value = clock(ms / 1000)
            delay(1000 - ms % 1000 + 8)
        }
    }
    return text
}

@Composable
private fun Timer(since: Long, size: Float, held: Boolean, clock: State<Float>, now: () -> Long) {
    val tint = LocalTint.current
    val z = size / 34f
    Row(horizontalArrangement = Arrangement.spacedBy(u(12f * z)), verticalAlignment = Alignment.CenterVertically) {
        Word(running(since, now), size, if (held) tint.mute else tint.green, weight = FontWeight.Medium)
        Canvas(Modifier.size(u(24f * z))) {
            val beat = if (held) 1f else .86f + .14f * sin(clock.value * 3.2f)
            drawCircle((if (held) Color(0xffedcf9f) else Color(0xff8fd0a8)).copy(alpha = if (tint.dark) .22f else .45f), this.size.minDimension / 2 * beat)
            drawCircle(if (held) Color(0xffd39a4d) else Color(0xff33a765), this.size.minDimension / 4)
        }
    }
}

private val steps = listOf(9f to 1f, 17f to .95f, 29f to .45f, 17f to .5f, 8f to .4f)
@Composable
private fun Equalizer(clock: State<Float>?, life: State<Float>?, modifier: Modifier = Modifier) {
    val tint = LocalTint.current
    val k = LocalPaper.current.k
    Canvas(modifier.size(u(28f), u(30f)).clearAndSetSemantics {}) {
        steps.forEachIndexed { i, (h, a) ->
            val t = clock?.value ?: 0f
            val part = if (clock == null) 1f else (.72f + .28f * sin(t * (3.1f + i * .7f) + i * 1.7f)) * (life?.value ?: 1f)
            val tall = (h * part).coerceAtLeast(4f) * k
            drawRoundRect(if (tint.dark) Color(0xff58c78c) else Color(0xff3fae72), Offset(i * 5.8f * k, (size.height - tall) / 2), Size(3.5f * k, tall), CornerRadius(1.7f * k), alpha = a)
        }
    }
}

/** One of the six round buttons. Switched on it lies in soft green light. */
@Composable
private fun CallButton(plan: Plan, clock: State<Float>, drop: Drop, gridX: Float, gridY: Float, icon: ImageVector, label: String, on: Boolean = false, enabled: Boolean = true, act: () -> Unit) {
    val tint = LocalTint.current
    val still = LocalStill.current
    val x = if (plan.ring) 378f + drop.dx else gridX
    val y = if (plan.ring) plan.face + drop.dy else gridY
    val above = plan.ring && drop.dy < 0f
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val lit by animateFloatAsState(if (on && enabled) 1f else 0f, if (still) snap() else tween(560), label = "liquid")
    val glow by animateFloatAsState(if (pressed) 1f else 0f, if (still) snap() else tween(110), label = "press")
    val ink = lerp(tint.soft, Color.White, ((lit - .42f) * 4f).coerceIn(0f, 1f))
    val accent = lerp(drop.dye, if (tint.dark) Color.White else Color.Black, .24f)
    Canvas(Modifier.at(x, y).size(u(160f))) {
        val time = if (on && enabled && !still && lit > 0f) clock.value else null
        glass(drop, tint, lit, glow, enabled, plan.ring, time)
    }
    Box(Modifier.at(x, y + if (above) -17f else 17f).size(u(if (plan.ring && drop.dy != 0f) 228f else 158f), u(144f)).graphicsLayer { alpha = if (enabled) 1f else .42f }
        .gives(source).clickable(source, null, enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = act)
        .semantics(mergeDescendants = true) { if (on) selected = true }) {
        Box(Modifier.align(Alignment.Center).offset(y = u(if (above) 17f else -17f)).size(u(96f)), contentAlignment = Alignment.Center) {
            Crossfade(icon, animationSpec = if (still) snap() else tween(200), label = "icon") { Icon(it, null, Modifier.size(u(43f)), tint = ink) }
        }
        Word(label, 22.6f, if (on) accent else tint.soft, Modifier.align(if (above) Alignment.TopCenter else Alignment.BottomCenter), if (on) FontWeight.Bold else FontWeight.Normal, wide = if (plan.ring && drop.dy != 0f) 228f else 158f)
    }
}

private val pads = listOf("1" to "", "2" to "ABC אבג", "3" to "DEF דהו", "4" to "GHI זחט", "5" to "JKL יכל", "6" to "MNO מנס", "7" to "PQRS עפצ", "8" to "TUV קרש", "9" to "WXYZ ת", "*" to "", "0" to "", "#" to "")

/** Keys during a call. The tone sounds as long as the key is held. */
@Composable
private fun CallKeys(top: Float, vibrate: Boolean, press: (Char) -> Unit, lift: () -> Unit) {
    val tint = LocalTint.current
    val haptic = LocalHapticFeedback.current
    val down by rememberUpdatedState(press)
    val up by rememberUpdatedState(lift)
    pads.forEachIndexed { i, (key, letters) ->
        val light = remember { Animatable(0f) }
        val ripple = remember { Animatable(0f) }
        val scope = rememberCoroutineScope()
        fun hit() { if (vibrate) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); down(key[0]); scope.launch { light.animateTo(1f, tween(60)) }; scope.launch { ripple.snapTo(0f); ripple.animateTo(1f, tween(520, easing = LinearOutSlowInEasing)) } }
        fun rise() { up(); scope.launch { light.animateTo(0f, tween(320)) } }
        Box(Modifier.at(215f + 163f * (i % 3), top + 122f * (i / 3)).size(u(122f)).pointerInput(key) {
            awaitEachGesture { awaitFirstDown().consume(); hit(); try { waitForUpOrCancellation()?.consume() } finally { rise() } }
        }.semantics(mergeDescendants = true) { role = androidx.compose.ui.semantics.Role.Button; onClick { hit(); scope.launch { delay(160); rise() }; true } }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                val k = size.width / 122f
                val on = light.value
                val r = ripple.value
                if (r > 0f && r < 1f) {
                    drawCircle(Brush.radialGradient(.5f to Color(0xff7be0a4).copy(alpha = .42f * (1f - r)), 1f to Color(0x007be0a4), radius = 92f * k, center = center), 92f * k)
                    drawCircle(Color(0xff8fe3b1), (52f + 32f * r) * k, alpha = .75f * (1f - r), style = Stroke(2.2f * k))
                    drawCircle(Color(0xffa9ebc4), (52f + 18f * r) * k, alpha = .5f * (1f - r), style = Stroke(1.6f * k))
                }
                drawCircle(androidx.compose.ui.graphics.lerp(tint.key, tint.on, on), 52f * k)
                drawCircle(androidx.compose.ui.graphics.lerp(tint.keyRim, tint.onRim, on), 52f * k, style = Stroke(1.5f * k))
            }
            val ink = androidx.compose.ui.graphics.lerp(tint.ink, tint.green, light.value)
            if (letters.isEmpty()) Word(key, 40f, ink, if (key == "*") Modifier.offset(y = u(6f)) else Modifier)
            else {
                Word(key, 40f, ink, Modifier.offset(y = -u(10f)))
                Word("\u2066$letters\u2069", 14f, androidx.compose.ui.graphics.lerp(tint.mute, tint.green, light.value), Modifier.offset(y = u(23f)).clearAndSetSemantics {})
            }
        }
    }
}

/** The digits that were sent, the newest one in green on a small light. */
@Composable
private fun Typed(text: String, y: Float) {
    val tint = LocalTint.current
    Row(Modifier.at(378f, y).height(u(58f)), Arrangement.spacedBy(u(if (text.length > 9) 3f else 14f)), Alignment.CenterVertically) {
        text.forEachIndexed { i, c -> key(i) {
            val newest = i == text.lastIndex
            Word("$c", if (text.length > 12) 34f else 48f, if (newest) tint.green else tint.ink, if (!newest) Modifier else Modifier.drawBehind {
                drawCircle(Brush.radialGradient(listOf(Color(0x808be8b1), Color(0x008be8b1)), radius = size.height * .62f), size.height * .62f)
            })
        } }
    }
    Box(Modifier.at(378f, y + 40f).size(u(220f), u(1.5f)).background(if (tint.dark) tint.rim else Color(0xffd9dade), CircleShape))
}

@Composable
private fun WidePill(y: Float, text: String, icon: ImageVector, ink: Color, below: Boolean = false, act: () -> Unit) {
    val tint = LocalTint.current
    val look = LocalLook.current
    Row(Modifier.at(378f, y).height(u(60f)).tappable(depth = .96f, onClick = act).soft(5.dp, CircleShape, look).background(tint.pill, CircleShape)
        .border(u(2f), if (tint.dark) tint.rim else Color.White, CircleShape).padding(horizontal = u(25f)), Arrangement.spacedBy(u(16f)), Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(u(29f)), tint = ink)
        Word(text, 24f, tint.soft, wide = 470f)
        if (below) Icon(Glyphs.below, null, Modifier.size(u(22f)), tint = tint.soft)
    }
}

/** The four ways out of the picture. The one the finger heads for fills with its color, the others step back. */
@Composable
private fun Ways(leg: Leg, y: Float, reveal: Reveal?, shown: State<Float>) {
    val tint = LocalTint.current
    val paper = LocalPaper.current
    val still = LocalStill.current
    val chats = leg.who?.chats == true
    val texts = Can.Message in leg.can
    val share by if (still) rememberUpdatedState(reveal?.progress ?: 0f) else animateFloatAsState(reveal?.progress ?: 0f, if (reveal == null) tween(200) else spring(dampingRatio = 1f, stiffness = 2600f), label = "share")
    val armed by if (still) rememberUpdatedState(if (reveal?.armed == true) 1f else 0f) else animateFloatAsState(if (reveal?.armed == true) 1f else 0f, spring(dampingRatio = .55f, stiffness = 700f), label = "armed")
    var last by remember { mutableStateOf<Motion?>(null) }
    if (reveal != null) last = reveal.direction
    fun toward(m: Motion) = if (last == m) share else 0f
    fun fade(m: Motion) = shown.value * if (last == null || last == m) 1f else 1f - .85f * share

    @Composable fun way(m: Motion, x: Float, dy: Float, label: String, icon: ImageVector, pale: Color, solid: Color, ink: Color, sign: Color, narrow: Boolean = false, after: Boolean = false) {
        val push = when (m) { Motion.Up -> Offset(0f, -1f); Motion.Down -> Offset(0f, 1f); Motion.Left -> Offset(-1f, 0f); else -> Offset(1f, 0f) }
        val look = LocalLook.current
        // Entering, each one comes out of the picture. Pulled, it grows and takes its full color.
        Row(Modifier.at(paper.k) { val s = shown.value; Offset(paper.cx + x * (.72f + .28f * s), y + dy * (.72f + .28f * s)) }.graphicsLayer {
            alpha = fade(m)
            val g = 1f + .10f * toward(m) + (if (last == m) .08f * armed else 0f)
            scaleX = g; scaleY = g
            val out = if (push.x == 0f) 16f else 5f
            translationX = push.x * out * paper.k * toward(m); translationY = push.y * out * paper.k * toward(m)
        }.height(u(if (narrow) 66f else 54f)).soft(6.dp, CircleShape, look).drawBehind {
            drawRoundRect(androidx.compose.ui.graphics.lerp(pale, solid, (toward(m) * toward(m)).coerceIn(0f, 1f)), cornerRadius = CornerRadius(size.height / 2))
        }.border(u(2f), (if (tint.dark) Color(0xff4b5552) else Color.White).copy(alpha = .85f), CircleShape).padding(start = u(if (after) 15f else 20f), end = u(if (after) 20f else 16f)),
            Arrangement.spacedBy(u(10f)), Alignment.CenterVertically) {
            val own = toward(m)
            val icons: @Composable () -> Unit = { Icon(icon, null, Modifier.size(u(30f)), tint = androidx.compose.ui.graphics.lerp(sign, Color.White, own)) }
            if (after) icons()
            Word(label, 22.5f, androidx.compose.ui.graphics.lerp(ink, Color.White, own), lines = if (narrow) 2 else 1, wide = if (narrow) 100f else 260f, align = if (narrow) TextAlign.Start else TextAlign.Center)
            if (!after) icons()
        }
    }
    val dark = tint.dark
    val inkOf = if (dark) Color(0xffe8edea) else Color(0xff263042)
    if (chats) way(Motion.Up, 0f, -214f, stringResource(R.string.quick_chat), Glyphs.conversation, if (dark) Color(0xff1f3a2a) else Color(0xffe6f8ec), Color(0xff22b356), inkOf, tint.green)
    if (texts) way(Motion.Left, -263f, 0f, stringResource(R.string.reply), CallGlyphs.message, if (dark) Color(0xff33284a) else Color(0xfff1ebfb), Color(0xff8b63c9), inkOf, if (dark) Color(0xffc3a8ee) else Color(0xff7a5cc0), narrow = true)
    way(Motion.Right, 248f, 0f, stringResource(R.string.answer), CallGlyphs.handset, if (dark) Color(0xff1f4430) else Color(0xffd6f5e2), Color(0xff2fa85c), inkOf, tint.green, after = true)
    way(Motion.Down, 0f, 230f, stringResource(R.string.decline), CallGlyphs.down, if (dark) Color(0xff472627) else Color(0xfffcd9d9), Color(0xffe0484a), if (dark) Color(0xffffdada) else Color(0xff6d2027), if (dark) Color(0xffff9a97) else Color(0xffdc4444))

    val measure = rememberTextMeasurer(64)
    val hint = stringResource(R.string.pull_hint)
    val family = MaterialTheme.typography.bodyLarge.fontFamily
    val density = LocalDensity.current
    val letters = remember(hint, paper, density, tint) {
        val style = TextStyle(color = if (dark) tint.mute else Color(0xff5b6272), fontSize = with(density) { (21f * paper.k).toSp() }, fontFamily = family)
        hint.map { measure.measure(it.toString(), style) }
    }
    Canvas(Modifier.fillMaxSize().clearAndSetSemantics {}) {
        val k = paper.k
        val c = Offset(paper.cx, y) * k
        fun arrow(from: Offset, to: Offset, color: Color, alpha: Float) {
            if (alpha < .01f) return
            val d = (to - from).let { it / it.getDistance() }; val n = Offset(-d.y, d.x)
            val a = c + from * k; val b = c + to * k
            drawLine(Brush.linearGradient(0f to color.copy(alpha = 0f), .5f to color.copy(alpha = .9f), 1f to color, start = a, end = b), a, b, 2.6f * k, StrokeCap.Round, alpha = alpha)
            val head = Path().apply { (b - d * 11f * k + n * 10f * k).let { moveTo(it.x, it.y) }; lineTo(b.x, b.y); (b - d * 11f * k - n * 10f * k).let { lineTo(it.x, it.y) } }
            drawPath(head, color, alpha, Stroke(2.6f * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        val go = if (dark) Color(0xff74d9a3) else Color(0xff4fb87a)
        fun rest(m: Motion) = fade(m) * (1f - toward(m))
        if (chats) arrow(Offset(0f, -141f), Offset(0f, -174f), go, rest(Motion.Up))
        arrow(Offset(142f, 0f), Offset(173f, 0f), go, rest(Motion.Right))
        if (texts) arrow(Offset(-142f, 0f), Offset(-173f, 0f), Color(0xffa78bd6), rest(Motion.Left))
        val quiet = shown.value * (1f - .9f * share)
        for (m in intArrayOf(1, -1)) arrow(Offset(m * 132f, 119f), Offset(m * 144f, 101f), if (dark) tint.mute else Color(0xff6b7280), .55f * quiet)
        // The line under the picture follows its circle. Hebrew starts at the right end of the arc.
        val rtl = hint.any { it in '\u0590'..'\u05ff' }
        val radius = 176f * k
        val total = letters.sumOf { it.size.width.toDouble() }.toFloat() / radius
        var a = if (rtl) total / 2 else -total / 2
        letters.forEach { letter ->
            val w = letter.size.width / radius
            val mid = if (rtl) a - w / 2 else a + w / 2
            a = if (rtl) a - w else a + w
            val p = Offset(c.x + radius * sin(mid), c.y + radius * cos(mid))
            withTransform({ rotate(Math.toDegrees(-mid.toDouble()).toFloat(), p) }) { drawText(letter, topLeft = Offset(p.x - letter.size.width / 2f, p.y - letter.size.height / 2f), alpha = quiet) }
        }
    }
}

/**
 * The screen comes by itself, over whatever somebody is scrolling or typing at that moment. Touches count only when it has
 * been seen for a moment, measured from the first picture that was really drawn.
 */
@Composable
private fun arrival(id: String): PocketGuard {
    val guard = remember(id) { PocketGuard(android.os.SystemClock.uptimeMillis()) }
    LaunchedEffect(id) { withFrameNanos {}; withFrameNanos {}; guard.shown = android.os.SystemClock.uptimeMillis() }
    return guard
}

/** The pointer stream of the caller's picture. [CallPull] alone decides, the rest only shows it. */
@Composable
private fun Modifier.answering(leg: Leg, covered: Boolean, paper: Paper, manualReply: () -> Unit, show: (Reveal?, Boolean) -> Unit, move: (Offset) -> Unit, done: (Pull?) -> Unit): Modifier {
    val showing by rememberUpdatedState(show); val moving by rememberUpdatedState(move); val ending by rememberUpdatedState(done)
    val chats = leg.who?.chats == true
    val texts = Can.Message in leg.can
    val names = Pull.entries.filter { when (it) { Pull.Chat -> chats; Pull.Reply -> texts; else -> true } }
    val actions = names.map { p ->
        CustomAccessibilityAction(stringResource(when (p) { Pull.Answer -> R.string.answer; Pull.Decline -> R.string.decline; Pull.Chat -> R.string.quick_chat; Pull.Reply -> R.string.reply })) { if (p == Pull.Reply) manualReply() else ending(p); true }
    }
    val slop = LocalViewConfiguration.current.touchSlop
    val label = stringResource(R.string.pull_hint)
    val guard = arrival(leg.id)
    return this.semantics { contentDescription = label; customActions = actions }.pointerInput(leg.id, chats, texts, covered) {
        awaitEachGesture {
            val first = awaitFirstDown()
            if (!guard.takes(android.os.SystemClock.uptimeMillis())) return@awaitEachGesture
            val start = first.position
            val finger = CallPull(slop / density, chats, texts, covered)
            var way: Pull? = null
            var armed = false
            finger.start()
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.find { it.id == first.id } ?: break
                    if (change.isConsumed || event.changes.size != 1) break
                    val ms = change.uptimeMillis - first.uptimeMillis
                    val d = change.position - start
                    if (!change.pressed) {
                        // Where the finger left the glass counts. A busy phone may not have reported the last bit of the way before.
                        finger.move(d.x / density, d.y / density, ms)
                        way = finger.release(ms); change.consume(); break
                    }
                    val reveal = finger.move(d.x / density, d.y / density, ms, event.changes.count { it.pressed })
                    showing(reveal, reveal?.armed == true && !armed)
                    armed = reveal?.armed == true
                    // It follows the finger closely at first and gives way more slowly the further it goes.
                    val far = d.getDistance() / paper.k
                    val give = if (far < 1f) 0f else 130f * (1f - exp(-far / 150f)) / far
                    moving(d / paper.k * give)
                    change.consume()
                }
            } finally { if (way == null) finger.cancel(); ending(way) }
        }
    }
}

/** Circle and bridge read exactly the same position, even during spring return. */
private class HandleMotion {
    var drag by mutableStateOf(Offset.Zero)
    var amount by mutableFloatStateOf(0f)
    var held by mutableStateOf(false)
}

@Composable
private fun HandleMotion.position(loose: Boolean = false): State<Offset> =
    animateOffsetAsState(drag, if (held || LocalStill.current) snap() else if (loose) spring(.49f, 300f) else spring(.83f, 430f), label = "handle")

@Composable
private fun HandleMotion.light(): State<Float> =
    animateFloatAsState(amount, if (held || LocalStill.current) snap() else tween(180), label = "light")

/** The bottom of the screen. Answering lets the two circles of a caller become the one that hangs up. */
@Composable
private fun Bottom(board: Board, leg: Leg, shift: Float, rings: State<Float>, over: State<Float>, clock: State<Float>, covered: Boolean, keys: Boolean, vibrate: Boolean, onPull: (Float) -> Unit, hand: Hand, beside: Turn, hide: () -> Unit) {
    val paper = LocalPaper.current
    val tint = LocalTint.current
    val scratch = remember { Path() }
    val incoming = board.scene == Scene.Incoming
    val closed = board.scene == Scene.Ended
    val green = remember(leg.id, incoming) { HandleMotion() }
    val red = remember(leg.id, incoming, closed, board.ends?.id) { HandleMotion() }
    val greenPos by green.position()
    val redPos by red.position(!incoming)
    val greenLight by green.light()
    val redLight by red.light()
    val still = LocalStill.current
    val after = remember(leg.id) { Animatable(0f) }
    LaunchedEffect(leg.id, closed) { if (!closed) after.snapTo(0f) else if (still) after.snapTo(1f) else after.animateTo(1f, tween(900, easing = LinearEasing)) }
    val glassy = remember { derivedStateOf { 1f - rings.value } }
    val bridge = remember(leg.id) { Ribbon() }
    Canvas(Modifier.fillMaxSize().clearAndSetSemantics {}) {
        val open = rings.value
        ground(tint, scratch, paper, shift + 1181f - 37f * open, open)
        val seen = ((open - .5f) * 2f).coerceIn(0f, 1f)
        if (still) band(tint, scratch, paper, shift + 1180.5f, clock.value, seen, redPos, greenPos, redLight, greenLight)
        else if (seen > 0f) {
            // Moved here and not by a timer of its own, so that its ends are where the circles are in this very picture.
            bridge.move(clock.value, redPos / paper.k + Offset(185.5f * (1f - open), 0f), greenPos / paper.k - Offset(60f * (1f - open), 0f), redLight, greenLight, open)
            flowing(bridge, tint, scratch, paper, shift + 1180.5f, clock.value, seen, redLight, greenLight)
        }
    }
    val guard = arrival(leg.id)
    guard.covered = covered
    // The red circle turns into the green one that calls again, or into the red one of the other call. A second tap that was
    // meant for the call that has just ended must do neither.
    val duty = when { incoming -> null; closed -> "again"; else -> board.ends?.id }
    val duties = remember { intArrayOf(0) }
    val turned = remember(duty) { PocketGuard(android.os.SystemClock.uptimeMillis(), if (duties[0]++ == 0) 0L else PocketGuard.TURN_MS) }
    Appear(!incoming, from = 20f) {
        SideAction(208f, shift, CallGlyphs.message, stringResource(R.string.sms), leg.number.isNotEmpty() && leg.shown == Shown.Number) { beside.message(leg) }
        if (keys) SideAction(546f, shift, CallGlyphs.hide, stringResource(R.string.hide_keys), true, hide)
        else SideAction(546f, shift, Glyphs.star, stringResource(R.string.favorites), true) { beside.favorites() }
    }
    val live by rememberUpdatedState(board)
    // The green circle. After the end of a call it comes back in the middle to call again.
    val rest = remember { derivedStateOf { rings.value > .01f } }
    if (rest.value) {
        BigCircle({ Offset(paper.cx + 185f - 60f * (1f - rings.value), shift + 1180.5f) }, { rings.value }, 48f, tint.go, CallGlyphs.handset, 56f, stringResource(R.string.answer), incoming, clock, guard, true, CallHandle.Answer, vibrate, onPull, green, greenPos, greenLight) { hand.answer(leg.id) }
        Word(stringResource(R.string.answer), 24.5f, tint.soft, Modifier.at(563f, shift + 1263.5f).graphicsLayer { alpha = rings.value }.clearAndSetSemantics {})
    }
    val text = stringResource(when { incoming -> R.string.decline; closed -> R.string.redial; else -> R.string.hang_up })
    val redials = !closed || (leg.number.isNotEmpty() && leg.shown == Shown.Number)
    if (redials) {
        val fill = androidx.compose.ui.graphics.lerp(androidx.compose.ui.graphics.lerp(tint.red, tint.redSoft, rings.value), tint.go, over.value * (1f - rings.value))
        // The sign of the end falls over before the one for calling again takes its place.
        val fallen = closed && after.value > .25f
        // Nobody is asked to pull while the finger is on it, over the keys, or while digits wait for a yes in the same place.
        if (!incoming && !closed && !keys && leg.digits == null) {
            val hint by animateFloatAsState(if (red.held || redPos.y < -1f) 0f else 1f, if (still) snap() else tween(200), label = "hint")
            Canvas(Modifier.at(paper.cx, shift + 1179f).size(u(150f)).clearAndSetSemantics {}) { hangHint(tint, clock.value, hint * glassy.value) }
        }
        BigCircle({ Offset(paper.cx - 185.5f * rings.value, shift + 1179f + 1.5f * rings.value) }, { 1f }, 58.5f - 10.5f * rings.value, fill, if (fallen) CallGlyphs.handset else CallGlyphs.down, 62f - 6f * rings.value, text, true, clock, if (incoming) guard else turned, incoming,
            when { incoming -> CallHandle.Decline; closed -> CallHandle.Redial; else -> CallHandle.HangUp }, vibrate, onPull, red, redPos, redLight, glassy, if (closed) after.asState() else null) {
            when { incoming -> hand.decline(leg.id); closed -> beside.redial(leg); else -> (live.ends ?: leg).let { hand.hangUp(it.id) } }
        }
        val armed = !incoming && !closed && red.amount >= 1f
        Word(if (armed) stringResource(R.string.release_to_hang_up) else text, 23.5f, if (armed) tint.red else tint.soft, Modifier.at(paper.k) { Offset(paper.cx - 185.5f * rings.value, shift + 1265f) }.clearAndSetSemantics {}, if (armed) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
private fun SideAction(x: Float, shift: Float, icon: ImageVector, label: String, enabled: Boolean, act: () -> Unit) {
    val tint = LocalTint.current
    Column(Modifier.at(x, shift + 1251f).size(u(150f), u(100f)).graphicsLayer { alpha = if (enabled) 1f else .35f }.tappable(enabled = enabled, onClick = act), Arrangement.spacedBy(u(3f), Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(u(38f)), tint = tint.mute)
        Word(label, 19.8f, tint.mute, wide = 150f)
    }
}

/** A large round button. While someone calls it breathes in its own light and takes no touch from a pocket. */
@Composable
private fun BigCircle(spot: () -> Offset, size: () -> Float, radius: Float, fill: Color, icon: ImageVector, sign: Float, label: String, enabled: Boolean, clock: State<Float>, guard: PocketGuard, glows: Boolean, handle: CallHandle, vibrate: Boolean, onPull: (Float) -> Unit, motion: HandleMotion, offset: Offset, light: Float,
                      /** How much of it is the liquid glass of the running call, and how long ago that call ended, see [hangGlass]. */
                      glassy: State<Float>? = null, after: State<Float>? = null, act: () -> Unit) {
    val paper = LocalPaper.current
    val tint = LocalTint.current
    val source = remember { MutableInteractionSource() }
    val latest by rememberUpdatedState(act)
    val haptic = LocalHapticFeedback.current
    val slop = LocalViewConfiguration.current.touchSlop
    val press by animateFloatAsState(if (motion.held) .94f else 1f, tween(90), label = "press")
    val progress = motion.amount
    Box(Modifier.at(paper.k, spot).size(u(150f))
        // Keep the touch surface stationary. Consume physical touches here and leave keyboard and accessibility to clickable.
        .pointerInput(guard, handle, enabled, guard.covered, vibrate, motion) {
            awaitEachGesture {
                val first = awaitFirstDown(pass = PointerEventPass.Initial)
                first.consume()
                val at = android.os.SystemClock.uptimeMillis()
                if (!enabled || !guard.takes(at)) return@awaitEachGesture
                motion.held = true
                var moved = false
                var armed = false
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.singleOrNull() ?: break
                        if (change.id != first.id || change.isConsumed || !guard.takes(at)) break
                        val delta = change.position - first.position
                        change.consume()
                        val distance = delta.getDistance()
                        moved = moved || distance > slop
                        val fraction = handle.progress(delta.x / density, delta.y / density)
                        if (!change.pressed) {
                            if (!moved || fraction >= 1f) latest()
                            break
                        }
                        if (moved) {
                            motion.amount = fraction
                            if (glows) onPull(fraction)
                            val travel = delta * min(1f, 88.dp.toPx() / distance.coerceAtLeast(1f))
                            val limit = 102f * paper.k
                            motion.drag = if (fraction > 0f) Offset(travel.x.coerceIn(-limit, limit), travel.y)
                                else travel * .12f
                            if (!armed && fraction >= 1f && vibrate) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            armed = fraction >= 1f
                        }
                    }
                } finally {
                    motion.held = false
                    motion.drag = Offset.Zero
                    motion.amount = 0f
                    if (glows) onPull(0f)
                }
            }
        }
        .clickable(source, null, enabled, role = androidx.compose.ui.semantics.Role.Button) { latest() }
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        if (glassy != null && offset.y < 0f) Canvas(Modifier.matchParentSize()) { hangNeck(tint, clock.value, offset, light, glassy.value) }
        Box(Modifier.matchParentSize().graphicsLayer {
            translationX = offset.x; translationY = offset.y
            val s = size() * (press + light * when { handle == CallHandle.Decline -> .38f; glassy != null -> .07f + 1f - press; else -> .17f })
            scaleX = s; scaleY = s; alpha = (s * 1.4f).coerceIn(0f, 1f)
        }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                val k = this.size.width / 150f
                val beat = if (glows) .5f + .5f * sin(clock.value * 2.6f + if (icon === CallGlyphs.down) 2f else 0f) else 0f
                if (glows) {
                    drawCircle(Brush.radialGradient(.5f to fill.copy(alpha = .34f + .12f * beat), 1f to fill.copy(alpha = 0f), center = center + Offset(0f, 3f * k), radius = 75f * k), 75f * k, center + Offset(0f, 3f * k))
                    drawCircle(if (tint.dark) tint.sheet else Color.White, 57f * k)
                    drawCircle(fill, (54f + 2f * beat) * k, alpha = .28f)
                } else if (glassy == null) drawCircle(Brush.radialGradient(.72f to Color(0xff1f2937).copy(alpha = .2f), 1f to Color(0x001f2937), center = center + Offset(0f, 5f * k), radius = 70f * k), 70f * k, center + Offset(0f, 5f * k))
                val glass = glassy?.value ?: 0f
                if (glass < 1f) drawCircle(fill, radius * k)
                if (glass > 0f) hangGlass(tint, clock.value, light, after != null, after?.value ?: 0f, glass)
                if (progress > 0f) {
                    val rim = (radius + if (glass > .5f) 13f else 8f) * k
                    drawArc(fill, -90f, 360f * progress, false, center - Offset(rim, rim),
                        Size(2 * rim, 2 * rim), style = Stroke(5f * k, cap = StrokeCap.Round))
                }
            }
            Icon(icon, null, Modifier.size(u(sign)).graphicsLayer { val a = after?.value ?: 0f; if (a < .25f) rotationZ = -28.6f * (a * 2f).coerceAtMost(1f) }, tint = Color.White)
        }
    }
}

/** Ready answers. Android sends the chosen one as a text message and declines the call. */
@Composable
private fun ReplyTray(leg: Leg, dismiss: () -> Unit, write: () -> Unit, send: (String) -> Unit) = Paged {
    Tray(stringResource(R.string.reply), dismiss, stringResource(R.string.reply_note)) { _ ->
        val context = LocalContext.current
        val saved by remember(context) { context.replies }.collectAsState(initial = null)
        val chosen = saved?.replyFor(leg.who?.person?.key, stringResource(R.string.reply_1)) ?: return@Tray
        Column(Modifier.verticalScroll(rememberScrollState())) {
            val other = listOf(R.string.reply_2, R.string.reply_3, R.string.reply_4).map { stringResource(it) }
            (listOf(chosen) + other).distinct().forEach { text ->
                Pick(text, false, { Icon(CallGlyphs.message, null, Modifier.size(20.dp), tint = it) }) { send(text) }
            }
            Pick(stringResource(R.string.reply_own), false, { Icon(Glyphs.pencil, null, Modifier.size(20.dp), tint = it) }) { write() }
        }
    }
}

@Composable
private fun WayTray(sound: Sound, dismiss: () -> Unit, choose: (Way) -> Unit) = Paged {
    Tray(stringResource(R.string.sound_through), dismiss) { leave ->
        sound.ways.forEach { way ->
            val name = way.name.takeIf { it.isNotBlank() && way.kind == WayKind.Bluetooth } ?: stringResource(when (way.kind) {
                WayKind.Ear -> R.string.earpiece; WayKind.Speaker -> R.string.speaker; WayKind.Bluetooth -> R.string.bluetooth; WayKind.Wired -> R.string.headset; WayKind.Other -> R.string.other_sound
            })
            Pick(name, way.id == sound.now, { Icon(when (way.kind) { WayKind.Speaker -> CallGlyphs.speaker; WayKind.Bluetooth -> CallGlyphs.bluetooth; else -> Glyphs.receiver }, null, Modifier.size(21.dp), tint = it) }) { choose(way); leave() }
        }
    }
}

/** Two SIMs and no standing choice: Android holds the call until one is named. Closing the sheet ends the call. */
@Composable
private fun SimTray(sims: List<Sim>, dismiss: () -> Unit, choose: (String) -> Unit) = Paged {
    Tray(stringResource(R.string.choose_sim), dismiss) { _ ->
        sims.forEach { sim -> Pick(sim.name, false, { Icon(Glyphs.card, null, Modifier.size(20.dp), tint = it) }) { choose(sim.id) } }
    }
}

/** Sheets follow the page again: its own direction and the phone's own size of letters. */
@Composable
private fun Paged(content: @Composable () -> Unit) = CompositionLocalProvider(LocalLayoutDirection provides LocalPageSide.current, content = content)
