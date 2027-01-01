package flow

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.unit.dp
import kotlin.math.*

/**
 * Everything the call screens draw, measured on the owner's pictures in docs/design/calls. Those are 756 units wide and
 * so are all numbers here. [Paper] turns them into pixels.
 */
@Immutable
data class Paper(val k: Float, val width: Float, val height: Float) {
    /** What a taller phone has more than the pictures. It is shared out between the blocks of the screen. */
    val extra get() = max(0f, height - 1344f)
    val cx get() = width / 2
    companion object {
        fun of(width: Float, height: Float): Paper { val k = min(width / 756f, height / 1344f); return Paper(k, width / k, height / k) }
    }
}

/** Colors of the call screens. The dark ones are ours, the pictures are light. */
@Immutable
data class CallTint(
    val dark: Boolean, val ink: Color, val soft: Color, val mute: Color, val green: Color, val amber: Color,
    val sheet: Color, val rim: Color, val key: Color, val keyRim: Color, val on: Color, val onRim: Color,
    /** The fine lines around a picture. */
    val line: Color, val lineAlpha: Float, val halo: Float, val ring: Color,
    val red: Color, val redSoft: Color, val go: Color, val chip: Color, val chipInk: Color, val chipRim: Color, val pill: Color, val state: Color
)

val DayCall = CallTint(false, Color(0xff111827), Color(0xff434a5a), Color(0xff747a87), Color(0xff1f9d55), Color(0xffa8681c),
    Color(0xfffdfcf9), Color(0xffdcdcdf), Color(0xfffcfbfa), Color(0xffbcbcca), Color(0xffdcf7e6), Color(0xff7ccf9f),
    Color.White, 1f, 1f, Color(0xfff8f5ee), Color(0xffe42326), Color(0xffe95d5c), Color(0xff40b468), Color(0xffeef3fe), Color(0xff3a6fd0), Color(0xffcddafb), Color(0xfffcfbf8), Color(0xffe6e5e1))
val NightCall = CallTint(true, Color(0xfff2f5f3), Color(0xffc7cfcb), Color(0xff9ba5a1), Color(0xff74d9a3), Color(0xffe0ac66),
    Color(0xff1d2221), Color(0xff343c3a), Color(0xff1d2322), Color(0xff4a5451), Color(0xff20503a), Color(0xff3f8f68),
    Color(0xffc9f2da), .42f, .42f, Color(0xff2b3230), Color(0xffd6302f), Color(0xffcf4a48), Color(0xff2f9c58), Color(0xff1e2b44), Color(0xff9cbcf5), Color(0xff34486e), Color(0xff232928), Color(0xff272d2c))

private val turn = (2 * PI).toFloat()
private fun wave(t: Float, seconds: Float, shift: Float = 0f) = sin(turn * (t / seconds + shift))
private fun DrawScope.glow(c: Offset, r: Float, alpha: Float, vararg stops: Pair<Float, Color>) {
    if (alpha > .004f && r > 0f) drawCircle(Brush.radialGradient(*stops, center = c, radius = r), r, c, alpha.coerceAtMost(1f))
}
private fun Color.a(alpha: Float) = copy(alpha = (this.alpha * alpha).coerceIn(0f, 1f))

private val petal = FloatArray(121 * 2) { i -> val a = turn * (i / 2) / 120f; if (i % 2 == 0) cos(a) else sin(a) }
private fun Path.wavy(c: Offset, r: Float, depth: Float, phase: Float) {
    rewind()
    for (i in 0..120) {
        val l = r + depth * cos(8 * turn * i / 120f + phase)
        val x = c.x + l * petal[2 * i]; val y = c.y + l * petal[2 * i + 1]
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/** Height and strength of the bars beside the picture, from the outside in, measured on picture 1. */
private val bars = listOf(291f to (10f to .18f), 278f to (13f to .25f), 266f to (25f to .36f), 253f to (37f to .52f), 241f to (26f to .52f), 228f to (16f to .65f),
    216f to (12f to .75f), 203f to (33f to .85f), 190.5f to (57f to .85f), 177.5f to (100f to .9f), 165f to (81f to .8f), 152.5f to (58f to .4f), 140f to (40f to .3f), 128f to (54f to .25f))
/** How far bar [i] stands out at [t]. A calm movement that means nothing: Android gives an app no sound of a call. */
private fun sway(t: Float, i: Int, side: Int) = .9f + .2f * (.6f * wave(t, 1.9f + .13f * (i % 5), i * .37f + side * .21f) + .4f * wave(t, 3.1f, i * .23f + side * .5f))

/**
 * A call that is running. [life] is 1 while the line is open and sinks when the microphone is off: the bars lie down.
 * [bars] fades them, since a call that is still dialing has none.
 */
fun DrawScope.voice(tint: CallTint, scratch: Path, c: Offset, s: Float, t: Float, alpha: Float, life: Float, bar: Float) {
    if (alpha < .01f) return
    val halo = alpha * tint.halo * (.94f + .06f * wave(t, 4.2f))
    fun voiceColor(color: Color) = lerp(Color(0xffff7777), color, ((life - .25f) / .75f).coerceIn(0f, 1f))
    val deep = voiceColor(Color(0xff62cf92))
    glow(c, 260 * s, halo, 0f to deep, .38f to deep.a(.95f), .43f to voiceColor(Color(0xff83dda9)).a(.8f), .48f to voiceColor(Color(0xffa4ebc3)).a(.62f), .56f to voiceColor(Color(0xffb4edcc)).a(.48f),
        .66f to voiceColor(Color(0xffc4f0d6)).a(.3f), .76f to voiceColor(Color(0xffd4f3e0)).a(.13f), .88f to voiceColor(Color(0xffe8f7ee)).a(0f))
    val white = tint.line
    val la = alpha * tint.lineAlpha
    fun ring(r: Float, depth: Float, phase: Float, brush: Brush, width: Float, a: Float, soft: Boolean) {
        scratch.wavy(c, r * s, depth * s * (.82f + .18f * wave(t, 5f, r / 300f)) * (.55f + .45f * life), phase)
        if (soft) { drawPath(scratch, brush, a * .16f * la, Stroke(width * 4.2f * s)); drawPath(scratch, brush, a * .22f * la, Stroke(width * 2.4f * s)) }
        drawPath(scratch, brush, a * la, Stroke(width * s))
    }
    val fall = Brush.verticalGradient(0f to white.a(.15f), .25f to white.a(.85f), .75f to white.a(.85f), 1f to white.a(.15f), startY = c.y - 230 * s, endY = c.y + 230 * s)
    val green = voiceColor(Color(0xffa5e2c0))
    val side = Brush.horizontalGradient(0f to green.a(0f), .22f to green.a(.75f), .5f to green.a(.25f), .78f to green.a(.75f), 1f to green.a(0f), startX = c.x - 190 * s, endX = c.x + 190 * s)
    val slant = Brush.linearGradient(0f to voiceColor(Color(0xff8df5b4)), .35f to white, .7f to white, 1f to voiceColor(Color(0xff8df5b4)), start = c - Offset(150f, 150f) * s, end = c + Offset(150f, 150f) * s)
    ring(209f, 10f, t * .22f, fall, 3f, .95f, true)
    ring(172f, 10f, -t * .28f + 1f, side, 2.5f, .9f, false)
    ring(138f, 11f, t * .36f, slant, 3.2f, 1f, true)
    ring(121f, 9f, -t * .3f, slant, 2.6f, .8f, false)
    ring(110f, 6f, t * .24f, SolidColor(voiceColor(Color(0xffc9f7dc))), 1.5f, .45f, false)
    val show = alpha * bar
    if (show < .01f) return
    val ink = if (tint.dark) voiceColor(Color(0xff58c78c)) else voiceColor(Color(0xff3fae72))
    for (m in intArrayOf(1, -1)) {
        bars.forEachIndexed { i, (x, shape) ->
            val h = (shape.first * (.12f + .88f * life * sway(t, i, m))).coerceAtLeast(6f) * s
            drawRoundRect(ink, Offset(c.x + m * x * s - 3 * s, c.y + s - h / 2), Size(6 * s, h), CornerRadius(3 * s), alpha = shape.second * show)
        }
        // The thin lens the bars stand in.
        fun x(v: Float) = c.x - m * (378 - v) * s
        val lens = voiceColor(Color(0xff9ad3b3))
        val along = Brush.horizontalGradient(0f to lens.a(0f), .3f to lens.a(.8f), .75f to lens.a(.7f), 1f to lens.a(.1f), startX = x(60f), endX = x(255f))
        for (v in intArrayOf(1, -1)) {
            fun y(d: Float) = c.y + s + v * d * s * (.5f + .5f * life) * (1f + .05f * wave(t, 3.7f, m * .2f))
            scratch.rewind()
            scratch.moveTo(x(60f), y(10f)); scratch.cubicTo(x(90f), y(20f), x(98f), y(36f), x(122f), y(36f))
            scratch.cubicTo(x(146f), y(36f), x(160f), y(9f), x(182f), y(9f)); scratch.cubicTo(x(204f), y(9f), x(222f), y(34f), x(252f), y(36f))
            drawPath(scratch, along, show * if (tint.dark) .6f else 1f, Stroke(2 * s))
        }
    }
}

/** Rings that leave the picture one after another, while someone is being called or calls. */
fun DrawScope.calling(tint: CallTint, c: Offset, s: Float, t: Float, alpha: Float, from: Float, to: Float, color: Color) {
    if (alpha < .01f) return
    for (i in 0 until 3) {
        val at = (t / 3.6f + i / 3f) % 1f
        val out = 1f - (1f - at) * (1f - at)
        drawCircle(color, (from + (to - from) * out) * s, c, alpha * (1f - at) * min(1f, at * 6f) * if (tint.dark) .4f else .75f, Stroke((3.2f - 1.8f * at) * s))
    }
}

/** On hold everything is still: round lines and dots in sand, and only the light breathes. */
fun DrawScope.quiet(tint: CallTint, c: Offset, s: Float, t: Float, alpha: Float) {
    if (alpha < .01f) return
    val sand = Color(0xfff0c48a)
    glow(c, 260 * s, alpha * (if (tint.dark) .34f else 1f) * (.95f + .05f * wave(t, 6f)), 0f to sand.a(.9f), .38f to sand.a(.75f), .44f to Color(0xfff3d0a0).a(.55f), .54f to Color(0xfff6dcb8).a(.38f),
        .68f to Color(0xfff7e6cd).a(.22f), .84f to Color(0xfff7eedf).a(0f))
    val line = if (tint.dark) Color(0xffe9cfa4) else Color(0xfffffaf1)
    for ((r, shape) in listOf(112f to (1.5f to .6f), 128f to (3f to .95f), 152f to (2.6f to .85f), 180f to (2.2f to .7f), 209f to (2f to .5f)))
        drawCircle(line, r * s, c, alpha * shape.second * tint.lineAlpha, Stroke(shape.first * s))
    drawCircle(Color(0xffe8c796), 166 * s, c, .45f * alpha, Stroke(1.5f * s))
    for (m in intArrayOf(1, -1)) bars.take(12).forEach { (x, shape) ->
        drawCircle(Color(0xffcf9a52), 3 * s, Offset(c.x + m * x * s, c.y + s), alpha * min(shape.second, .75f) * .85f)
    }
}

private class Cloud(val x: Float, val y: Float, val r: Float, val color: Color, val a: Float, val motion: Motion?, val night: Color)
private val clouds = listOf(
    Cloud(0f, -150f, 185f, Color(0xffb9e9c8), .75f, Motion.Up, Color(0xff2f9e62)), Cloud(-160f, 10f, 175f, Color(0xffcfbdf2), .85f, Motion.Left, Color(0xff7a58c8)),
    Cloud(160f, 10f, 175f, Color(0xff9fe4bb), .85f, Motion.Right, Color(0xff27a35c)), Cloud(0f, 205f, 190f, Color(0xfff9bcbc), .8f, Motion.Down, Color(0xffc04648)),
    Cloud(-160f, -150f, 190f, Color(0xfff8dcbb), .6f, null, Color(0xffa8743a)), Cloud(150f, -150f, 180f, Color(0xffcfe3f3), .55f, null, Color(0xff3f74b0)),
    Cloud(-150f, 150f, 165f, Color(0xfff6e3cf), .6f, null, Color(0xff8a5a4a)), Cloud(160f, 150f, 165f, Color(0xffd3eedc), .65f, null, Color(0xff2c7f6a)))
private fun Cloud.hue(tint: CallTint) = if (tint.dark) night else color
private class Spark(val x: Float, val y: Float, val r: Float, val color: Color)
private val sparks = listOf(Spark(-198f, -188f, 6f, Color(0xffa8efcb)), Spark(-172f, -164f, 12f, Color(0xfffbdcb4)), Spark(126f, -114f, 6f, Color(0xffffe3bf)), Spark(174f, -122f, 4.5f, Color(0xffa8efcb)),
    Spark(200f, 183f, 9f, Color(0xffb6f5d3)), Spark(285f, 135f, 11f, Color(0xffc2f7da)), Spark(-164f, 181f, 5f, Color(0xfffbdcb4)), Spark(-219f, 164f, 4.5f, Color(0xffa8efcb)))
private val still = listOf(231f to (1.8f to .5f), 270f to (1.6f to .38f), 316f to (1.6f to .4f))
private val glints = listOf(Triple(196f, 66f, Color(0xfffffaf0)), Triple(280f, 65f, Color(0xfff8f8ff)), Triple(15f, 55f, Color(0xfff6fffa)), Triple(110f, 55f, Color(0xfffff8f6)))
private val ticks = listOf(160f to .5f, 170f to .42f, 181f to .32f, 200f to .4f, 210f to .33f, 221f to .25f, 240f to .28f, 250f to .2f)

/**
 * Someone calls. Four clouds of color stand for the four ways, and the one the picture is pulled towards ([toward] with
 * [share] of the way) fills while the others step back.
 */
fun DrawScope.orbit(tint: CallTint, c: Offset, s: Float, t: Float, alpha: Float, toward: Motion?, share: Float) {
    if (alpha < .01f) return
    val base = alpha * if (tint.dark) .46f else 1f
    clouds.forEachIndexed { i, cloud ->
        val own = when { toward == null -> 1f; cloud.motion == toward -> 1f + .55f * share; else -> 1f - .72f * share }
        val drift = Offset(6 * wave(t, 7f, i * .13f), 6 * wave(t, 8f, i * .29f))
        glow(c + (Offset(cloud.x, cloud.y) + drift) * s, cloud.r * s * (1f + .05f * wave(t, 5f, i * .17f) + if (cloud.motion == toward) .16f * share else 0f), base * own * cloud.a,
            0f to cloud.hue(tint), .45f to cloud.hue(tint).a(.5f), 1f to cloud.hue(tint).a(0f))
    }
    val la = alpha * tint.lineAlpha
    val white = tint.line
    fun breathe(i: Int) = 1f + .014f * wave(t, 3.6f, -i * .16f)
    drawCircle(white, 137 * s * breathe(0), c, .3f * la, Stroke(27 * s))
    drawCircle(white, 170 * s * breathe(1), c, .13f * la, Stroke(38 * s))
    drawCircle(white, 190 * s * breathe(1), c, .65f * la, Stroke(2.4f * s))
    drawCircle(white, 150 * s * breathe(0), c, .7f * la, Stroke(2 * s))
    still.forEachIndexed { i, (r, shape) -> drawCircle(white, r * s * breathe(i + 2), c, shape.second * la, Stroke(shape.first * s)) }
    calling(tint, c, s, t, alpha * .8f * (1f - .7f * share), 128f, 330f, white)
    for ((at, sweep, color) in glints) {
        val r = 190 * s * breathe(1)
        val box = Offset(c.x - r, c.y - r)
        for ((w, a) in listOf(13f to .16f, 8f to .28f, 3.5f to .75f))
            drawArc(color, at + t * 7f, sweep, false, box, Size(2 * r, 2 * r), a * la, Stroke(w * s, cap = StrokeCap.Round))
    }
    for (m in intArrayOf(1, -1)) ticks.forEachIndexed { i, (r, half) ->
        val deg = Math.toDegrees(half.toDouble()).toFloat() * (.86f + .14f * wave(t, 2.6f, i * .12f))
        val q = r * s
        drawArc(white, (if (m > 0) 0f else 180f) - deg, 2 * deg, false, Offset(c.x - q, c.y - q), Size(2 * q, 2 * q), .42f * la, Stroke(2.4f * s, cap = StrokeCap.Round))
    }
    sparks.forEachIndexed { i, spark ->
        val p = c + Offset(spark.x + 9 * wave(t, 6.4f, i * .21f), spark.y + 11 * wave(t, 5.2f, i * .33f)) * s
        glow(p, spark.r * 1.5f * s, alpha * (.55f + .3f * wave(t, 3.4f, i * .27f)), 0f to spark.color, .5f to spark.color.a(.85f), 1f to spark.color.a(0f))
    }
}

/** The end of a call. The color is gone, and the line around the picture closes with [closing]. */
fun DrawScope.ended(tint: CallTint, c: Offset, s: Float, alpha: Float, closing: Float) {
    if (alpha < .01f) return
    val haze = Color(0xffd5d8e6)
    glow(c, 250 * s, alpha * if (tint.dark) .16f else 1f, 0f to haze.a(.9f), .38f to haze.a(.7f), .5f to Color(0xffe0e2ea).a(.45f), .7f to Color(0xffebebef).a(.25f), 1f to Color(0xfff3f2f0).a(0f))
    for ((r, shape) in listOf(138f to (2.6f to .9f), 172f to (2.2f to .6f), 209f to (1.8f to .35f))) drawCircle(tint.line, r * s, c, alpha * shape.second * tint.lineAlpha, Stroke(shape.first * s))
    val r = 115 * s
    drawCircle(if (tint.dark) Color(0xff3a4142) else Color(0xffe3e4ec), r, c, alpha, Stroke(3 * s))
    drawArc(Color(0xffa3a9bd), -90f, 360f * closing, false, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), alpha, Stroke(3 * s, cap = StrokeCap.Round))
}

/** The hill under a running call, or, with [open] at 1, the wider bed under decline and answer. */
fun DrawScope.ground(tint: CallTint, scratch: Path, paper: Paper, top: Float, open: Float) {
    val k = paper.k; val w = paper.width; val m = w / 756f
    fun mix(a: Float, b: Float) = a + (b - a) * open
    fun x(v: Float) = v * m * k
    fun y(a: Float, b: Float) = (top + mix(a, b)) * k
    scratch.rewind()
    // The same seven points carry both shapes, so one flows into the other. The picture has a shallow valley between two shoulders.
    scratch.moveTo(x(0f), (paper.height + 6) * k); scratch.lineTo(x(0f), y(58f, 42f))
    scratch.quadraticTo(x(2f), y(56f, 4f), x(36f), y(47f, 0f))
    scratch.cubicTo(x(62f), y(41f, 0f), x(95f), y(33f, 17f), x(140f), y(24f, 27f))
    scratch.cubicTo(x(245f), y(-7f, 56f), x(511f), y(-7f, 56f), x(616f), y(24f, 27f))
    scratch.cubicTo(x(661f), y(33f, 17f), x(694f), y(41f, 0f), x(720f), y(47f, 0f))
    scratch.quadraticTo(x(754f), y(56f, 4f), x(756f), y(58f, 42f))
    scratch.lineTo(x(756f), (paper.height + 6) * k); scratch.close()
    halo(scratch, tint.sheet, Color(0xff1f2937).copy(alpha = if (tint.dark) .5f else .10f * mix(.4f, 1f)), (6 * k / density).dp, (1.5f * k / density).dp)
    drawPath(scratch, tint.sheet)
    drawPath(scratch, androidx.compose.ui.graphics.lerp(tint.rim, tint.sheet.a(1f).compositeOver(Color.White), open * if (tint.dark) 0f else 1f), style = Stroke(1.7f * k))
}

/** The band between decline and answer. A small light travels along it, always towards the answer. */
fun DrawScope.band(tint: CallTint, scratch: Path, paper: Paper, y: Float, t: Float, alpha: Float, red: Offset, green: Offset, shrink: Float, grow: Float) {
    if (alpha < .01f) return
    val k = paper.k; val o = paper.cx - 378f
    // Warp the original ribbon, highlight and sparks together. End caps tuck beneath the circles.
    val strength = max(shrink, grow)
    fun p(x: Float, dy: Float): Offset {
        val u = ((x - 240f) / 280f).coerceIn(0f, 1f)
        val blend = u * u * (3f - 2f * u)
        val width = 1f + grow * (.45f + .35f * u) - .77f * shrink
        val bend = 17f * grow * sin(PI.toFloat() * u)
        val inset = (2f * u - 1f) * (16f + 20f * u) * strength
        return Offset((o + x + inset) * k, (y + 12f + (dy - 12f) * width + bend) * k) +
            red * (1f - blend) + green * blend
    }
    scratch.rewind()
    p(240f, 10.5f).let { scratch.moveTo(it.x, it.y) }
    fun to(a: Offset, b: Offset, c: Offset) = scratch.cubicTo(a.x, a.y, b.x, b.y, c.x, c.y)
    to(p(330f, 15.5f), p(420f, 1.5f), p(520f, -30.5f)); p(520f, 41.5f).let { scratch.lineTo(it.x, it.y) }
    to(p(420f, 45.5f), p(330f, 31.5f), p(240f, 16.5f)); scratch.close()
    val start = p(240f, 12f)
    val end = p(520f, 12f)
    val coral = if (tint.dark) Color(0xffb04a4a) else Color(0xfff5a3a3)
    val sand = if (tint.dark) Color(0xff6d5a45) else Color(0xfff1ddc6)
    val mint = if (tint.dark) Color(0xff2f8f58) else Color(0xff8fdcae)
    val gradient = Brush.linearGradient(
        0f to lerp(coral, tint.redSoft, shrink).a(.75f),
        (.45f - .22f * grow + .24f * shrink) to lerp(sand, if (grow > shrink) mint else coral, strength).a(.6f + .2f * strength),
        1f to lerp(mint, tint.go, grow).a(.8f + .18f * grow), start = start, end = end)
    if (strength > 0f) drawPath(scratch, gradient, .18f * strength * alpha, Stroke(14f * k))
    drawPath(scratch, gradient, alpha * if (tint.dark) .7f else 1f)
    scratch.rewind()
    p(245f, 12.5f).let { scratch.moveTo(it.x, it.y) }
    to(p(330f, 23.5f), p(420f, 25.5f), p(512f, 10.5f))
    drawPath(scratch, tint.line, alpha * (if (tint.dark) .4f else 1f), Stroke(2.6f * k))
    for (i in 0 until 3) {
        val at = (t / 3.4f + i * .34f) % 1f
        val u = 1f - at
        val x = u * u * u * 245 + 3 * u * u * at * 330 + 3 * u * at * at * 420 + at * at * at * 512
        val dy = u * u * u * 12.5f + 3 * u * u * at * 23.5f + 3 * u * at * at * 25.5f + at * at * at * 10.5f
        glow(p(x, dy + (i - 1) * 9f * at), (9f - 2 * i) * k, alpha * min(1f, min(at, u) * 5f), 0f to tint.line, .4f to tint.line, 1f to tint.line.a(0f))
    }
}

/** The way two waiting pictures trade places: a thin arc between the card and the picture. */
fun DrawScope.trade(scratch: Path, paper: Paper, card: Float, face: Float, alpha: Float) {
    if (alpha < .01f) return
    val k = paper.k; val o = paper.cx - 378f
    fun p(x: Float, y: Float, f: Float) = Offset((o + x) * k, (y + card * (1 - f) + face * f) * k)
    val sand = Color(0xffdba65e); val green = Color(0xff4fb87a)
    val a = p(583f, 152f, 0f); val b = p(590f, 205f, .3f); val c = p(566f, 252f, .8f); val d = p(520f, 278f, 1f)
    scratch.rewind(); scratch.moveTo(a.x, a.y); scratch.cubicTo(b.x, b.y, c.x, c.y, d.x, d.y)
    drawPath(scratch, Brush.linearGradient(listOf(sand, green), a, d), alpha, Stroke(2.4f * k, cap = StrokeCap.Round))
    fun tip(at: Offset, l: Offset, r: Offset, color: Color) {
        scratch.rewind(); (at + l * k).let { scratch.moveTo(it.x, it.y) }; scratch.lineTo(at.x, at.y); (at + r * k).let { scratch.lineTo(it.x, it.y) }
        drawPath(scratch, color, alpha, Stroke(2.4f * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    tip(a - Offset(0f, 2f) * k, Offset(-9f, 13f), Offset(10f, 12f), sand)
    tip(d - Offset(1f, -1f) * k, Offset(16f, 2f), Offset(6f, -15f), green)
}

/** Line icons of the call screens. Paths marked with a star follow Lucide (ISC licence, see assets/licenses). */
object CallGlyphs {
    private fun icon(name: String, width: Float, vararg paths: String, fill: String? = null) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        for (path in paths) addPath(addPathNodes(path), stroke = SolidColor(Color.Black), strokeLineWidth = width, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        fill?.let { addPath(addPathNodes(it), fill = SolidColor(Color.Black)) }
    }.build()
    private fun ring(x: Float, y: Float, r: Float) = "M${x - r} ${y}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

    val speaker by lazy { icon("speaker", 1.75f, "M11 4.7a.7.7 0 0 0-1.2-.5L6.4 7.6A1.4 1.4 0 0 1 5.4 8H3a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.4a1.4 1.4 0 0 1 1 .4l3.4 3.4a.7.7 0 0 0 1.2-.5z", "M16 9a5 5 0 0 1 0 6", "M19.4 18.4a9 9 0 0 0 0-12.8") } // *
    val silent by lazy { icon("silent", 1.75f, "M12 19v3M9 22h6", "M15 9.34V5a3 3 0 0 0-5.68-1.33", "M16.95 16.95A7 7 0 0 1 5 12v-2", "M18.89 13.23A7 7 0 0 0 19 12v-2", "M2 2l20 20", "M9 9v3a3 3 0 0 0 5.12 2.12") } // *
    val bluetooth by lazy { icon("bluetooth", 1.75f, "M7 7l10 10-5 5V2l5 5L7 17") } // *
    val message by lazy { icon("message", 1.8f, "M22 17a1.5 1.5 0 0 1-1.5 1.5H6L2 22V4.5A1.5 1.5 0 0 1 3.5 3h17A1.5 1.5 0 0 1 22 4.5z", "M7 9h10M7 13.5h6") }
    val pause by lazy { icon("pause", 1.75f, "M5.2 3.5h3.6a1 1 0 0 1 1 1v15a1 1 0 0 1-1 1H5.2a1 1 0 0 1-1-1v-15a1 1 0 0 1 1-1z", "M15.2 3.5h3.6a1 1 0 0 1 1 1v15a1 1 0 0 1-1 1h-3.6a1 1 0 0 1-1-1v-15a1 1 0 0 1 1-1z") }
    val play by lazy { icon("play", 1.75f, "M6 5a2 2 0 0 1 3-1.7l11 6.9a2 2 0 0 1 0 3.5L9 20.7a2 2 0 0 1-3-1.7z") } // *
    val swap by lazy { icon("swap", 1.75f, "M8 4L4 8l4 4M4 8h13", "M16 12l4 4-4 4M20 16H7") }
    val merge by lazy { icon("merge", 1.75f, "M3 5h3.5c3 0 4.5 7 8 7H21", "M3 19h3.5c3 0 4.5-7 8-7", "M17.5 8.5l3.5 3.5-3.5 3.5") }
    /** A person and a small handset. No plus sign. */
    val add by lazy { icon("add", 1.45f, ring(9.2f, 8.4f, 4f), "M1.7 20.9c0-4 3-6.5 7.5-6.5s7.5 2.5 7.5 6.5z",
        fill = "M18.3 4.9c.6 1.2 1.6 2.2 2.8 2.8l.9-.9c.1-.1.3-.2.4-.1.5.2 1 .2 1.5.2.2 0 .4.2.4.4v1.500c0 .2-.2.4-.4.4-3.900 0-7.100-3.200-7.100-7.100 0-.2.2-.4.4-.4h1.500c.2 0 .4.2.4.4 0 .5.1 1 .2 1.500 0 .1 0 .3-.1.4z") }
    val keys by lazy { icon("keys", 1.15f, *(listOf(5.3f, 12f, 18.7f).flatMap { y -> listOf(5.3f, 12f, 18.7f).map { x -> ring(x, y, 1.75f) } }.toTypedArray())) }
    val hide by lazy { icon("hide", 1.1f, *(listOf(2.6f, 8f, 13.4f).flatMap { y -> listOf(6.6f, 12f, 17.4f).map { x -> ring(x, y, 1.4f) } }.toTypedArray()), "M8.700 19l3.300 3.200 3.300-3.200") }
    val sim by lazy { icon("sim", 2f, "M7 2.500h7.500L20 8v12a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V4.500a2 2 0 0 1 2-2z") }
    val info by lazy { icon("info", 1.6f, ring(12f, 12f, 10f), "M12 16.500v-5M12 8h.01") }
    /** Two arrows that pull a corner each: to the whole screen. */
    val widen by lazy { icon("widen", 1.7f, "M14 4h6v6M20 4l-7 7", "M10 20H4v-6M4 20l7-7") }
    /** Full handset. Turned by 135 degrees it is the one that hangs up. */
    val handset by lazy { icon("handset", .8f, fill = CALL) }
    /** The handset of a red button: wide and flat, as drawn. */
    val down by lazy { icon("down", .8f, fill = END) }
    private const val CALL = "M6.62 10.79c1.44 2.83 3.76 5.14 6.59 6.59l2.2-2.2c.27-.27.67-.36 1.02-.24 1.12.37 2.33.57 3.57.57.55 0 1 .45 1 1V20c0 .55-.45 1-1 1-9.39 0-17-7.61-17-17 0-.55.45-1 1-1h3.5c.55 0 1 .45 1 1 0 1.25.2 2.45.57 3.57.11.35.03.74-.25 1.02l-2.2 2.2z"
    private const val END = "M12 9c-1.6 0-3.15.25-4.6.72v3.1c0 .39-.23.74-.56.9-.98.49-1.87 1.12-2.66 1.85-.18.18-.43.28-.7.28-.28 0-.53-.11-.71-.29L.29 13.08c-.18-.17-.29-.42-.29-.7 0-.28.11-.53.29-.71C3.34 8.78 7.46 7 12 7s8.66 1.78 11.71 4.67c.18.18.29.43.29.71 0 .28-.11.53-.29.71l-2.48 2.48c-.18.18-.43.29-.71.29-.27 0-.52-.11-.7-.28-.79-.74-1.69-1.36-2.67-1.85-.33-.16-.56-.5-.56-.9v-3.100C15.15 9.25 13.6 9 12 9z"
}
