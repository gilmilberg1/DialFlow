package flow

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlin.math.*

/** The five buttons around the picture, in the order in which they come out. The degrees are those of the drawing. */
internal enum class Orb(val drop: Drop, degrees: Float) {
    Hold(Drop.Hold, -10f), Mute(Drop.Mute, 42f), End(Drop.Mute, 90f), Speaker(Drop.Speaker, 138f), Full(Drop.Keys, 190f);
    val angle = degrees * PI.toFloat() / 180f
}

/**
 * Where the floating bubble is and how it moves, in dp on the whole screen. No Android and no drawing in here. The
 * springs are those of the drawing docs/design/calls/floating.html, approved by the owner on 2027-01-01. The small, see-
 * through bubble at rest is docs/design/calls/floating-closed.png, approved on 2027-01-02.
 */
internal class Drift {
    class Bead { var out = 0f; var speed = 0f; var lit = 0f; var press = 0f; var on = false }
    var wide = 384f; var high = 832f; var top = 24f; var foot = 24f
    var still = false
    var x = 60f; var y = 200f; var vx = 0f; var vy = 0f
    /** The side it rests at and how far down. Kept from call to call. */
    var right = false; var down = .14f
    var open by mutableStateOf(false)
    var held = false
    /** A finger is on the closed bubble. It fills up and grows a little, before it is carried or opens. */
    var touched = false
    /** The large window is up. The bubble stays filled until the small one has it back, or both would shine through each other. */
    var lent = false
    /** 0 see-through at rest, 1 filled. */
    var solid = 0f; private set
    private var grown = 0f
    private val wakes get() = touched || lent || !rests
    private val little get() = REST + (TOUCH - REST) * grown
    /** The size of the ball against that in the open disc. */
    val scale get() = little + (1f - little) * disc.coerceIn(0f, 1f)
    /** The ground of the disc opens from under the ball. */
    val seat get() = (R + 8f) * little
    val veil get() = VEIL + (1f - VEIL) * solid * solid * (3f - 2f * solid)
    /** The window for movements is not up yet. The bubble waits for it and then catches up with the finger. */
    var waits = false
    /** The small window shows it. Then a drag only gathers, because that window has no room to move in. */
    var docked = false
    private var hand = Offset.Zero; private var lag = Offset.Zero
    /** 0 closed, 1 opened into the disc. */
    var disc = 0f; private var discSpeed = 0f
    var spread = 0f; var red = 0f; var amber = 0f
    /** Comes in with the first call and goes with the last. */
    var here = 0f; private var hereSpeed = 0f
    var leaving by mutableStateOf(false)
    var time = 0f
    val beads = List(Orb.entries.size) { Bead() }
    /** Read while drawing, so that each step is a new picture and nothing else is made anew. */
    var frame by mutableIntStateOf(0)

    private val first get() = top + 46f
    private val last get() = max(first, high - foot - 60f)
    val homeX get() = if (right) wide - EDGE else EDGE
    val homeY get() = first + (last - first) * down.coerceIn(0f, 1f)
    val middleY get() = homeY.coerceIn(min(top + 168f, high / 2), max(high - foot - 178f, high / 2))
    val goalX get() = if (open) wide / 2 else homeX
    val goalY get() = if (open) middleY else homeY
    val radius get() = min(min(wide, high) / 2 - 8f, 166f)
    fun spot(orb: Orb, out: Float = 1f) = Offset(x + D * out * cos(orb.angle), y + D * out * sin(orb.angle))

    /** At its place, closed and calm: then a small window is enough for it. */
    val rests get() = !open && !held && disc < .004f && spread < .01f && abs(x - homeX) < .3f && abs(y - homeY) < .3f && hypot(vx, vy) < 3f
    /** Nothing but the calm liquid moves. */
    val idle get() = rests && !touched && !lent && !leaving && solid == 0f && grown == 0f && here > .99f
    val gone get() = leaving && here < .01f

    fun size(wide: Float, high: Float, top: Float, foot: Float) {
        if (this.wide == wide && this.high == high && this.top == top && this.foot == foot) return
        this.wide = wide; this.high = high; this.top = top; this.foot = foot
        if (!held && !open) { x = homeX; y = homeY; vx = 0f; vy = 0f }
    }
    fun arrive() { leaving = false; open = false; held = false; waits = false; docked = false; touched = false; lent = false; solid = 0f; grown = 0f; lag = Offset.Zero; x = homeX; y = homeY; vx = 0f; vy = 0f; disc = 0f; discSpeed = 0f; spread = 0f; here = 0f; hereSpeed = 0f; beads.forEach { it.out = 0f; it.speed = 0f } }
    fun drag(to: Offset, speed: Offset) {
        held = true; open = false
        hand = Offset(to.x.coerceIn(34f, max(34f, wide - 34f)), to.y.coerceIn(top + 34f, max(top + 34f, high - foot - 50f))); vx = speed.x; vy = speed.y
        if (waits || docked) lag = hand - Offset(x, y) else follow()
    }
    private fun follow() { x = hand.x - lag.x; y = hand.y - lag.y }
    /** One more picture of the same. */
    fun again() { frame++ }
    /** Let go: it flies on for a moment and rests at the nearer side. */
    fun drop() {
        // Where the finger was counts, also when the bubble had not caught up with it yet.
        val at = Offset(x, y) + lag
        held = false; lag = Offset.Zero
        right = at.x + vx * .12f >= wide / 2
        down = if (last > first) ((at.y + vy * .12f - first) / (last - first)).coerceIn(0f, 1f) else 0f
    }

    fun step(seconds: Float) {
        val e = seconds.coerceIn(0f, .034f)
        if (waits) { fill(e); if (!still) time += e; frame++; return }
        if (still) {
            val before = look()
            if (!held) { x = goalX; y = goalY } else { lag = Offset.Zero; follow() }
            vx = 0f; vy = 0f; disc = if (open) 1f else 0f; spread = disc; here = if (leaving) 0f else 1f
            beads.forEach { it.out = disc; it.lit = if (it.on) 1f else 0f; it.press = 0f }
            fill(e)
            red = beads[Orb.Mute.ordinal].lit; amber = beads[Orb.Hold.ordinal].lit
            // Nothing has changed, so there is nothing to draw.
            if (before == look()) return
        } else {
            time += e
            if (held && lag != Offset.Zero) { lag = if (lag.getDistance() < .2f) Offset.Zero else lag * max(0f, 1f - e * 22f); follow() }
            val h = e / 3
            repeat(3) {
                if (!held) {
                    vx += ((goalX - x) * 190f - vx * 19f) * h; vy += ((goalY - y) * 190f - vy * 19f) * h
                    x += vx * h; y += vy * h
                }
                discSpeed += (((if (open) 1f else 0f) - disc) * 150f - discSpeed * 20f) * h; disc += discSpeed * h
                hereSpeed += (((if (leaving) 0f else 1f) - here) * (if (leaving) 420f else 190f) - hereSpeed * (if (leaving) 41f else 17f)) * h; here += hereSpeed * h
                beads.forEachIndexed { i, b ->
                    val goal = if (open && disc > .25f + .07f * i) 1f else if (open) b.out else 0f
                    b.speed += ((goal - b.out) * 210f - b.speed * 18f) * h; b.out = max(0f, b.out + b.speed * h)
                }
            }
            beads.forEach { it.lit = (it.lit + (if (it.on) 1f else -1f) * e / .56f).coerceIn(0f, 1f); it.press = max(0f, it.press - e * 4f) }
            red += ((if (beads[Orb.Mute.ordinal].on) 1f else 0f) - red) * min(1f, e * 7f)
            amber += ((if (beads[Orb.Hold.ordinal].on) 1f else 0f) - amber) * min(1f, e * 7f)
            spread += ((if (open || held) 1f else 0f) - spread) * min(1f, e * 9f)
            fill(e)
        }
        frame++
    }
    /** Quickly under a finger, so that it is not kept waiting, and slowly back. */
    private fun fill(e: Float) {
        val on = wakes
        if (still) { solid = if (on) 1f else 0f; grown = solid; return }
        solid = (solid + if (on) e / .09f else -e / .5f).coerceIn(0f, 1f)
        grown += ((if (on) 1f else 0f) - grown) * min(1f, e * if (on) 14f else 7f)
        if (!on && grown < .004f) grown = 0f
    }
    private fun look() = listOf(x, y, disc, here, solid, grown) + beads.map { it.lit }
    companion object { const val R = 41f; const val D = 108f; const val EDGE = 38f; const val REACH = 33f
        const val REST = .56f; const val TOUCH = .66f; const val VEIL = .58f
        /** Where a finger finds the closed bubble, a little more than what it sees. */
        const val GRIP = 34f
    }
}

private class Words(val name: TextLayoutResult, val state: TextLayoutResult, val time: TextLayoutResult, val labels: List<TextLayoutResult>, val letters: TextLayoutResult?)

/**
 * The bubble and its disc. [origin] is where the window of this picture begins on the screen, in dp. Everything in it is
 * drawn at once, from the numbers in [drift], so that a movement composes and measures nothing.
 */
@Composable
internal fun CallFloat(drift: Drift, board: Board, origin: () -> Offset, now: () -> Long, act: (Orb) -> Unit, modifier: Modifier = Modifier, small: Boolean = false) {
    val look = LocalLook.current
    val tint = if (look.dark) NightCall else DayCall
    val leg = board.ends ?: board.front ?: return
    val sound = board.sound
    val holding = leg.state == LegState.Held
    val loud = sound.current?.kind == WayKind.Speaker
    val ons = listOf(holding, sound.muted && !holding, false, loud, false)
    SideEffect { ons.forEachIndexed { i, on -> drift.beads[i].on = on } }
    val able = Orb.entries.map { when (it) {
        Orb.Hold -> holding || (leg.state == LegState.Active && Can.Hold in leg.can); Orb.Mute -> !holding
        Orb.Speaker -> sound.of(WayKind.Speaker).isNotEmpty(); else -> true
    } }
    val labels = listOf(stringResource(if (holding) R.string.float_held else R.string.hold), stringResource(if (sound.muted && !holding) R.string.muted else R.string.float_mute),
        stringResource(R.string.float_end), stringResource(if (loud) R.string.speaker_on else R.string.speaker), stringResource(R.string.float_full))
    val name = androidx.compose.ui.platform.LocalContext.current.nameOf(leg)
    val since = if (leg.since > 0) running(leg.since, now) else ""
    val status = when { holding -> stringResource(R.string.float_held); sound.muted -> stringResource(R.string.cannot_hear); since.isEmpty() -> stringResource(R.string.call_dialing); else -> since }
    val measurer = rememberTextMeasurer(16)
    val base = LocalTextStyle.current
    val initials = leg.who?.name.orEmpty().split(' ').filter { it.isNotEmpty() && it[0].isLetter() }.take(2).joinToString("") { it.take(1) }.uppercase()
    // Measured at a density of one, because the whole picture is drawn in dp and scaled once.
    fun word(text: String, size: Float, weight: FontWeight, wide: Int = 150) = measurer.measure(text, base.copy(fontSize = size.sp, lineHeight = (size * 1.2f).sp, fontWeight = weight), TextOverflow.Ellipsis, false, 1,
        Constraints(maxWidth = wide), LayoutDirection.Rtl, Density(1f))
    val words = remember(name, status, since, labels, initials, base) {
        Words(word(name, 25f, FontWeight.Medium, 226), word(status, 14f, FontWeight.Medium, 200), word(since.ifEmpty { "\u2022\u2022\u2022" }, 11.5f, FontWeight.Medium),
            labels.mapIndexed { i, label -> word(label, 12.5f, if (ons[i]) FontWeight.Medium else FontWeight.Normal, 110) }, initials.takeIf { it.isNotEmpty() }?.let { word(it, 27f, FontWeight.Medium) })
    }
    val icons = listOf(if (holding) CallGlyphs.play else CallGlyphs.pause, if (sound.muted) CallGlyphs.silent else Glyphs.mic, CallGlyphs.down, CallGlyphs.speaker, CallGlyphs.widen).map { rememberVectorPainter(it) }
    val person = rememberVectorPainter(Glyphs.person)
    val (ground, ink) = look.ground(leg.who?.name.orEmpty().ifEmpty { leg.number })
    val face = leg.who?.face
    val scratch = remember { Path() }
    val round = remember { Path() }
    Box(modifier) {
        Canvas(Modifier.fillMaxSize().clearAndSetSemantics {}) {
            drift.frame
            val s = density
            val from = origin()
            withTransform({ scale(s, s, Offset.Zero); translate(-from.x, -from.y) }) {
                val come = drift.here.coerceAtLeast(0f)
                if (come < .01f) return@withTransform
                val fade = min(1f, come * 1.5f)
                withTransform({ scale(.4f + .6f * come, .4f + .6f * come, Offset(drift.x, drift.y)) }) {
                    disc(drift, tint, fade)
                    Orb.entries.forEach { orb -> orb(drift, orb, tint, fade, able[orb.ordinal], icons[orb.ordinal], words.labels[orb.ordinal]) }
                    // Glass, liquid and picture are one layer. Each for itself they would shine through each other.
                    val k = drift.scale; val veil = drift.veil; val middle = Offset(drift.x, drift.y)
                    val canvas = drawContext.canvas
                    if (veil < .995f) canvas.saveLayer(Rect(middle, 84f * k), Paint().apply { alpha = veil })
                    withTransform({ scale(k, k, middle) }) {
                        ball(drift, tint, scratch, round, fade)
                        face(drift, face, ground, ink, words.letters, person, tint, round, fade)
                    }
                    if (veil < .995f) canvas.restore()
                    val p = drift.disc.coerceIn(0f, 1.1f)
                    val head = fade * (p * 2.5f - 1.5f).coerceIn(0f, 1f)
                    word(words.name, drift.x, drift.y - 105f, tint.ink, head)
                    word(words.state, drift.x, drift.y - 81.5f, when { holding -> tint.amber; sound.muted -> tint.red; else -> tint.green }, head)
                    val low = fade * (1f - p * 3f).coerceIn(0f, 1f)
                    if (low > .01f) {
                        // The time keeps its size, or nobody could read it, and is a little more solid than the ball.
                        val box = Size(max(44f, words.time.size.width + 16f), 18f); val at = Offset(drift.x - box.width / 2, drift.y + Drift.R * k + 1f)
                        drawRoundRect(tint.sheet, at, box, CornerRadius(9f), alpha = low * min(1f, veil + .1f))
                        drawRoundRect(drift.hue(tint.green, tint), at, box, CornerRadius(9f), alpha = .7f * low * min(1f, veil + .1f), style = Stroke(1.1f))
                        word(words.time, drift.x, at.y + 9f, drift.hue(tint.green, tint), low * min(1f, veil + .4f))
                    }
                }
            }
        }
        // What a screen reader and the emulator walk see. Fingers are taken by [floats].
        @Composable fun Spot(x: Float, y: Float, r: Float, label: String, on: Boolean = true, chosen: Boolean = false, go: () -> Unit) {
            val from = origin()
            Box(Modifier.offset((x - from.x - r).dp, (y - from.y - r).dp).size((2 * r).dp).semantics { contentDescription = label; role = Role.Button; selected = chosen; if (on) onClick { go(); true } else disabled() })
        }
        val shut = stringResource(R.string.float_open, name)
        if (small) Box(Modifier.fillMaxSize().semantics { contentDescription = shut; role = Role.Button; onClick { drift.open = true; true } })
        else if (drift.open) {
            val cx = drift.goalX; val cy = drift.goalY
            Orb.entries.forEach { orb -> Spot(cx + Drift.D * cos(orb.angle), cy + Drift.D * sin(orb.angle), 30f, labels[orb.ordinal], able[orb.ordinal], ons[orb.ordinal]) { act(orb) } }
            Spot(cx, cy, Drift.R, stringResource(R.string.float_close)) { drift.open = false }
        }
    }
}

private fun Drift.hue(calm: Color, tint: CallTint) = lerp(lerp(calm, tint.red, red), tint.amber, amber)

private fun DrawScope.word(text: TextLayoutResult, x: Float, y: Float, color: Color, alpha: Float) {
    if (alpha > .01f) drawText(text, color, Offset(x - text.size.width / 2f, y - text.size.height / 2f), alpha)
}

/** The round ground that opens behind the picture, and the fine line the buttons stand on. */
private fun DrawScope.disc(d: Drift, tint: CallTint, fade: Float) {
    val p = d.disc.coerceIn(0f, 1.1f)
    if (p < .01f) return
    val a = fade * (p * 1.5f).coerceIn(0f, 1f)
    val r = d.seat + (d.radius - d.seat) * p
    val c = Offset(d.x, d.y + 8f * p)
    drawCircle(Brush.radialGradient((r - 14f) / (r + 24f) to Color(0xff1f2937).copy(.2f), 1f to Color(0x001f2937), center = c + Offset(0f, 6f), radius = r + 24f), r + 24f, c + Offset(0f, 6f), a * if (tint.dark) 2f.coerceAtMost(1f) else .9f)
    drawCircle(tint.sheet, r, c, a * .97f)
    drawCircle(if (tint.dark) tint.rim else Color.White, r, c, a, Stroke(1.5f))
    drawCircle(tint.keyRim, Drift.D * p, Offset(d.x, d.y), a * .4f, Stroke(1f))
}

private fun DrawScope.orb(d: Drift, orb: Orb, tint: CallTint, fade: Float, able: Boolean, icon: VectorPainter, label: TextLayoutResult) {
    val bead = d.beads[orb.ordinal]
    val q = bead.out
    if (q < .02f) return
    val at = d.spot(orb, q)
    val a = fade * (q * 1.6f).coerceIn(0f, 1f) * if (able) 1f else .42f
    val grow = q.coerceIn(0f, 1.15f) * (1f - .07f * bead.press)
    // Halfway out it still hangs on the picture by a thread of liquid.
    val thread = (1f - abs(q - .5f) * 2.1f).coerceIn(0f, 1f) * .8f
    val t = if (d.still) 0f else d.time
    drawContext.canvas.let { canvas ->
        val room = 190f
        if (a < .99f) canvas.saveLayer(Rect(at, room), Paint().apply { alpha = a })
        if (orb == Orb.End) {
            if (thread > .02f) box(at, 28f / 48f * 160f * grow) { glass(orb.drop, tint, 0f, 0f, true, true, null, orb.angle, thread, hold(q, grow, d.scale)) }
            box(at, 28f / 58.5f * 150f * grow) { hangGlass(tint, t, .3f * bead.press, false, 0f, 1f) }
        } else box(at, 28f / 48f * 160f * grow) { glass(orb.drop, tint, bead.lit, bead.press, able, true, t, orb.angle, max(bead.lit, thread), hold(q, grow, d.scale)) }
        val size = (if (orb == Orb.End) 30f else 24f) * grow
        val ink = if (orb == Orb.End) Color.White else lerp(tint.soft, Color.White, ((bead.lit - .42f) * 4f).coerceIn(0f, 1f))
        translate(at.x - size / 2, at.y - size / 2) { with(icon) { draw(Size(size, size), colorFilter = ColorFilter.tint(ink)) } }
        if (a < .99f) canvas.restore()
    }
    word(label, at.x, at.y + 39.5f, if (bead.on) lerp(orb.drop.dye, if (tint.dark) Color.White else Color.Black, .3f) else tint.soft, fade * (q * 3f - 2f).coerceIn(0f, 1f) * if (able) 1f else .5f)
}
/** From the button to a little under the rim of the picture, in the units of [glass]. */
private fun hold(out: Float, grow: Float, scale: Float) = max(36f, (Drift.D * out - Drift.R * .8f * scale) / (28f / 48f * max(.05f, grow)))
/** A square of its own with its middle at [at], for drawings that fill what they are given. */
private inline fun DrawScope.box(at: Offset, side: Float, draw: DrawScope.() -> Unit) {
    if (side < 1f) return
    inset(at.x - side / 2, at.y - side / 2, size.width - at.x - side / 2, size.height - at.y - side / 2) { draw() }
}

/** Glass around the picture, with liquid that leans and swells as it is carried. Green while all is well, red when nobody hears us, sand on hold. */
private fun DrawScope.ball(d: Drift, tint: CallTint, scratch: Path, round: Path, fade: Float) {
    val c = Offset(d.x, d.y); val t = d.time
    val dye = d.hue(Color(0xff62cf92), tint)
    val life = (1f - .8f * d.red) * (1f - d.amber)
    val breath = 1f + .02f * sin(t * 1.5f) * life
    val white = Color.White
    // At rest the light ends with the small window. Out on the screen it has all the room of the drawing.
    val glow = (Drift.R + 22f + 13f * d.spread) * breath
    drawCircle(Brush.radialGradient(0f to dye, .6f to dye.copy(.85f), .74f to lerp(dye, white, .35f).copy(.5f), .87f to lerp(dye, white, .5f).copy(.2f), 1f to lerp(dye, white, .6f).copy(0f), center = c, radius = glow), glow, c, fade)
    val speed = hypot(d.vx, d.vy); val lean = atan2(d.vy, d.vx); val stretch = (speed / 3200f).coerceAtMost(.16f)
    fun wavy(r: Float, depth: Float, phase: Float, width: Float, alpha: Float) {
        scratch.rewind()
        for (i in 0..72) {
            val a = i / 36f * PI.toFloat()
            val l = (r + depth * cos(7f * a + phase)) * (1f + stretch * cos(2f * (a - lean)))
            if (i == 0) scratch.moveTo(c.x + l * cos(a), c.y + l * sin(a)) else scratch.lineTo(c.x + l * cos(a), c.y + l * sin(a))
        }
        scratch.close()
        drawPath(scratch, white, alpha * fade * if (tint.dark) .5f else 1f, Stroke(width))
    }
    wavy((Drift.R + 17f + 3f * d.spread) * breath, 2f * life + .4f + d.spread * life, t * .5f, 1.3f, .75f)
    wavy((Drift.R + 13f + d.spread) * breath, 2.2f * life + .3f + .6f * d.spread * life, -t * .7f + 1f, 1.8f, .95f)
    val q = Drift.R + 8f
    round.rewind(); round.addOval(Rect(c, q))
    clipPath(round) {
        drawCircle(if (tint.dark) tint.key else white, q, c, .92f * fade)
        rotate((d.vx / 900f).coerceIn(-.5f, .5f) * 180f / PI.toFloat(), c) {
            val level = c.y + q * (-.15f + .06f * sin(t * .8f)); val swell = 1.1f + min(3f, speed / 260f); val phase = t * 2.1f
            scratch.rewind(); scratch.moveTo(c.x - q - 2f, level)
            for (i in 0..40) { val x = i / 20f * q - q; val a = PI.toFloat() * x / q * 1.1f; scratch.lineTo(c.x + x, level + swell * (3.6f * sin(a - phase) + 1.15f * sin(2f * a + .73f * phase))) }
            scratch.lineTo(c.x + q + 2f, c.y + q * 1.6f); scratch.lineTo(c.x - q - 2f, c.y + q * 1.6f); scratch.close()
            drawPath(scratch, Brush.verticalGradient(listOf(lerp(dye, white, .3f), lerp(dye, Color(0xff005028), .18f * (1f - max(d.red, d.amber)))), c.y - q, c.y + q), fade)
            drawPath(scratch, white, .8f * fade, Stroke(1.5f))
        }
        for (i in 0..4) {
            val u = (t * .16f + i * .21f) % 1f; val a = PI.toFloat() * (.12f + .76f * ((i * .37f + .1f) % 1f))
            drawCircle(white, 1.5f, c + Offset((Drift.R + 4f) * cos(a) + 1.5f * sin(t + i), (Drift.R + 4f) * sin(a) - u * 10f), .8f * sin(PI.toFloat() * u) * fade)
        }
    }
    drawCircle(if (tint.dark) lerp(dye, white, .35f) else white, q, c, .95f * fade, Stroke(1.8f))
}

private fun DrawScope.face(d: Drift, face: ImageBitmap?, ground: Color, ink: Color, letters: TextLayoutResult?, person: VectorPainter, tint: CallTint, round: Path, fade: Float) {
    val c = Offset(d.x, d.y); val r = Drift.R
    drawCircle(ground, r, c, fade)
    if (face != null) {
        round.rewind(); round.addOval(Rect(c, r))
        val side = min(face.width, face.height)
        clipPath(round) { translate(c.x - r, c.y - r) { drawImage(face, IntOffset((face.width - side) / 2, (face.height - side) / 2), IntSize(side, side), IntOffset.Zero, IntSize((2 * r).toInt(), (2 * r).toInt()), fade, filterQuality = FilterQuality.Medium) } }
    } else if (letters != null) word(letters, c.x, c.y, ink, fade)
    else translate(c.x - 19f, c.y - 19f) { with(person) { draw(Size(38f, 38f), fade, ColorFilter.tint(ink)) } }
    drawCircle(tint.ring, r, c, fade, Stroke(3f))
    val shine = r + 4f
    drawArc(Color.White, 200f, 46f, false, c - Offset(shine, shine), Size(2 * shine, 2 * shine), .9f * fade, Stroke(3f, cap = StrokeCap.Round))
}

/** The finger on the bubble, in both of its windows. [origin] as in [CallFloat]. */
internal fun Modifier.floats(drift: Drift, origin: () -> Offset, able: (Orb) -> Boolean, act: (Orb) -> Unit) = pointerInput(drift) {
    awaitEachGesture {
        fun spot(change: PointerInputChange) = Offset(change.position.x / density, change.position.y / density) + origin()
        val down = awaitFirstDown(false)
        val start = spot(down)
        val from = Offset(drift.x, drift.y)
        val orb = if (drift.open) Orb.entries.find { (start - drift.spot(it, drift.beads[it.ordinal].out)).getDistance() < Drift.REACH } else null
        val ball = orb == null && (start - from).getDistance() < if (drift.disc > .5f) Drift.R + 14f else Drift.GRIP
        down.consume()
        if (ball && !drift.open) drift.touched = true
        if (orb != null) drift.beads[orb.ordinal].press = 1f
        var moved = false
        var speed = Offset.Zero; var last = start; var at = down.uptimeMillis
        try {
            while (true) {
                val change = awaitPointerEvent().changes.find { it.id == down.id } ?: break
                val here = spot(change)
                change.consume()
                // On a busy phone most of the way can come with the last event.
                if (ball && !moved && (here - start).getDistance() > 7f) moved = true
                if (!change.pressed) {
                    if (moved) { if (here != last) drift.drag(from + here - start, speed); drift.drop() }
                    else if (orb != null) { if ((here - start).getDistance() < 24f && able(orb)) act(orb) }
                    else if (ball) drift.open = !drift.open
                    else if (drift.open && (start - Offset(drift.x, drift.y)).getDistance() > drift.radius) drift.open = false
                    break
                }
                if (orb != null) { drift.beads[orb.ordinal].press = 1f; continue }
                if (!ball) continue
                if (moved) {
                    val ms = max(8L, change.uptimeMillis - at)
                    // A little smoothing, because single readings of a finger jump.
                    speed = speed * .4f + (here - last) / (ms / 1000f) * .6f
                    last = here; at = change.uptimeMillis
                    drift.drag(from + here - start, speed)
                }
            }
        } finally { if (drift.held) drift.drop(); drift.touched = false }
    }
}
