package flow

import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import kotlin.math.*

/**
 * The liquid between decline and answer while the phone rings. It flows towards the answer at rest, trails behind a circle
 * that is pulled and settles softly after it. [band] is the same ribbon standing still.
 *
 * Units are those of the pictures (756 wide) and y is counted from the middle of the circles. The strength of the flow is
 * the gentle one of three that the owner chose from an animation on 2026-12-31.
 */
internal class Ribbon {
    /** The outline above and below, and the fine light along the middle, from decline to answer. */
    val top = FloatArray(2 * ALL); val low = FloatArray(2 * ALL); val light = FloatArray(2 * ALL)
    /** The middle of the ribbon. */
    val x = FloatArray(ALL); val y = FloatArray(ALL)
    private val half = FloatArray(ALL)
    private val swing = Array(N + 1) { FloatArray(4) }
    private var grown = 0f; private var growing = 0f; private var shrunk = 0f; private var shrinking = 0f
    private var last = Float.NaN
    private var px = 0f; private var py = 0f

    /** Radius within which a circle surely hides what lies under it, also while a finger presses it. */
    fun hides(size: Float, pull: Float, extra: Float) = max(1f, DISC * size * (PRESSED + extra * pull))

    /**
     * [red] and [green] are how far the circles are from their places, [shrink] and [grow] how far each is pulled, from 0 to 1.
     * [greenSize] sinks to 0 when the call is answered.
     */
    fun move(t: Float, red: Offset, green: Offset, shrink: Float, grow: Float, greenSize: Float = 1f) {
        val gone = if (last.isNaN()) 0f else (t - last).coerceIn(0f, .05f)
        val steps = ceil(gone / .004f).toInt()
        val d = if (steps > 0) gone / steps else 0f
        repeat(steps) {
            growing += (190f * (grow - grown) - 8f * growing) * d; grown += growing * d
            shrinking += (190f * (shrink - shrunk) - 8f * shrinking) * d; shrunk += shrinking * d
        }
        val pull = max(grown.coerceIn(0f, 1.3f), shrunk.coerceIn(0f, 1.3f))
        val cx = GREEN + green.x; val cy = green.y
        val hidden = hides(greenSize, grow, .17f) - 1.5f
        for (i in 0..N) {
            val u = i / N.toFloat(); val s = swing[i]
            // Every point hangs on a spring at the place where a stiff ribbon would have it. The middle is the softest.
            warp(240f + 280f * u, 12f, red, green, shrink, grow)
            val ax = px - 240f - 280f * u; val ay = py - 12f
            if (last.isNaN()) { s[0] = ax; s[1] = ay }
            val stiff = 190f - 95f * arc[i]
            repeat(steps) {
                s[2] += (stiff * (ax - s[0]) - 7f * s[2]) * d; s[3] += (stiff * (ay - s[1]) - 7f * s[3]) * d
                s[0] += s[2] * d; s[1] += s[3] * d
            }
            val above = cubic(10.5f, 15.5f, 1.5f, -30.5f, u); val below = cubic(16.5f, 31.5f, 45.5f, 41.5f, u)
            warp(cubic(240f, 330f, 420f, 520f, u), (above + below) / 2, red, green, shrink, grow)
            // The width follows late in the middle and at once at the ends.
            val late = arc[i] * arc[i] * (1f - .35f * u)
            val wide = grow + (grown - grow) * late; val thin = shrink + (shrunk - shrink) * late
            var h = (below - above) / 2 * (1f + wide.coerceIn(-.3f, 1.4f) * (.45f + .35f * u) - .62f * thin.coerceIn(-.35f, 1.2f))
            h *= 1f - .42f * pull * waist[i]
            // Two swells travel towards the answer.
            h += free[i] * FLOW * (12f * (bell(u - swell(t, 0)) + bell(u - swell(t, 1))) - 2.5f) * (1f - .35f * pull)
            h = max(h, 2.4f)
            half[i] = h + (min(h, .84f * hidden) - h) * smooth((u - .45f) / .55f)
            val sway = free[i] * FLOW * (12f * sin(TURN * (u * .95f - t / FLOWS)) + 4f * sin(TURN * (u * 1.7f - t / 1.7f))) * (1f - .45f * pull)
            x[i] = px + free[i] * (s[0] - ax); y[i] = py + free[i] * (s[1] - ay) + sway
        }
        last = t
        // On into the green circle, so that no edge of the ribbon ever ends in sight.
        for (i in 1..2) { x[N + i] = x[N] + (cx - x[N]) * .35f * i; y[N + i] = y[N] + (cy - y[N]) * .35f * i; half[N + i] = half[N] }
        val rx = RED + red.x; val ry = red.y; val under = hides(1f, shrink, .38f) - 1.5f
        for (i in 0 until ALL) {
            val a = max(0, i - 1); val b = min(ALL - 1, i + 1)
            val dx = x[b] - x[a]; val dy = y[b] - y[a]; val l = hypot(dx, dy).coerceAtLeast(.001f)
            val nx = -dy / l * half[i]; val ny = dx / l * half[i]
            top[2 * i] = x[i] - nx; top[2 * i + 1] = y[i] - ny; low[2 * i] = x[i] + nx; low[2 * i + 1] = y[i] + ny
            light[2 * i] = x[i] + .16f * nx; light[2 * i + 1] = y[i] + .16f * ny
            tuck(top, i, rx, ry, under); tuck(top, i, cx, cy, hidden, i > N); tuck(low, i, rx, ry, under); tuck(low, i, cx, cy, hidden, i > N)
        }
        repeat(3) { calm(top); calm(low) }
    }

    /** Where the ribbon of [band] has the point ([x], [dy]) when the circles are pulled. Leaves it in [px] and [py]. */
    private fun warp(x: Float, dy: Float, red: Offset, green: Offset, shrink: Float, grow: Float) {
        val u = ((x - 240f) / 280f).coerceIn(0f, 1f); val blend = u * u * (3f - 2f * u)
        px = x + (2f * u - 1f) * (16f + 20f * u) * max(shrink, grow) + red.x * (1f - blend) + green.x * blend
        py = 12f + (dy - 12f) * (1f + grow * (.45f + .35f * u) - .77f * shrink) + 17f * grow * sin(PI.toFloat() * u) + red.y * (1f - blend) + green.y * blend
    }

    /** Draws an edge under the circle at ([cx], [cy]) once the middle of the ribbon is well inside it, or [always]. */
    private fun tuck(side: FloatArray, i: Int, cx: Float, cy: Float, r: Float, always: Boolean = false) {
        val w = if (always) 1f else smooth((.85f - hypot(x[i] - cx, y[i] - cy) / r) / .35f)
        val l = hypot(side[2 * i] - cx, side[2 * i + 1] - cy)
        if (w == 0f || l <= r) return
        val f = 1f + (r / l - 1f) * w
        side[2 * i] = cx + (side[2 * i] - cx) * f; side[2 * i + 1] = cy + (side[2 * i + 1] - cy) * f
    }

    /** Takes the corners out of an edge where it meets the green circle. */
    private fun calm(side: FloatArray) {
        for (i in N - 9..N + 1) for (c in 0..1) { val j = 2 * i + c; side[j] = (side[j - 2] + 2 * side[j] + side[j + 2]) / 4 }
    }

    companion object {
        const val N = 40
        const val ALL = N + 3
        const val RED = 192.5f
        const val GREEN = 563f
        /** Seconds in which the flow crosses the ribbon. */
        const val FLOWS = 2.6f
        private const val FLOW = .55f
        private const val DISC = 57f
        private const val PRESSED = .94f
        private const val TURN = 2 * PI.toFloat()
        private val arc = FloatArray(N + 1) { max(0f, sin(PI.toFloat() * it / N)) }
        private val free = FloatArray(N + 1) { if (it == 0 || it == N) 0f else arc[it].pow(.8f) }
        private val waist = FloatArray(N + 1) { exp(-((it / N.toFloat() - .36f) / .22f).pow(2)) }
        private fun bell(d: Float) = exp(-(d / .105f) * (d / .105f))
        private fun smooth(v: Float): Float { val z = v.coerceIn(0f, 1f); return z * z * (3f - 2f * z) }
        private fun cubic(a: Float, b: Float, c: Float, d: Float, u: Float): Float { val v = 1f - u; return v * v * v * a + 3 * v * v * u * b + 3 * v * u * u * c + u * u * u * d }
        /** Where swell [j] is, from before the ribbon to behind it. */
        fun swell(t: Float, j: Int) = (t / FLOWS + j * .5f) % 1f * 1.3f - .15f
    }
}

private fun Path.along(p: FloatArray, back: Boolean = false) {
    val n = p.size / 2
    fun at(i: Int) = 2 * if (back) n - 1 - i else i
    if (back) lineTo(p[at(0)], p[at(0) + 1]) else moveTo(p[0], p[1])
    for (i in 0 until n - 1) { val a = at(i); val b = at(i + 1); quadraticTo(p[a], p[a + 1], (p[a] + p[b]) / 2, (p[a + 1] + p[b + 1]) / 2) }
    lineTo(p[at(n - 1)], p[at(n - 1) + 1])
}

/** Draws [bridge] as it stands, in the colors of [band]. [y] is the middle of the circles. */
internal fun DrawScope.flowing(bridge: Ribbon, tint: CallTint, scratch: Path, paper: Paper, y: Float, t: Float, alpha: Float, shrink: Float, grow: Float) {
    if (alpha < .01f) return
    val strength = max(shrink, grow)
    val coral = if (tint.dark) Color(0xffb04a4a) else Color(0xfff5a3a3)
    val sand = if (tint.dark) Color(0xff6d5a45) else Color(0xfff1ddc6)
    val mint = if (tint.dark) Color(0xff2f8f58) else Color(0xff8fdcae)
    fun spark(at: Offset, r: Float, a: Float) {
        if (a > .004f) drawCircle(Brush.radialGradient(0f to tint.line, .4f to tint.line, 1f to tint.line.copy(alpha = 0f), center = at, radius = r), r, at, a.coerceAtMost(1f))
    }
    fun on(p: FloatArray, u: Float): Offset {
        val f = u * Ribbon.N; val i = min(Ribbon.N - 1, f.toInt()); val m = f - i
        return Offset(p[2 * i] + (p[2 * i + 2] - p[2 * i]) * m, p[2 * i + 1] + (p[2 * i + 3] - p[2 * i + 1]) * m)
    }
    withTransform({ scale(paper.k, paper.k, Offset.Zero); translate(paper.cx - 378f, y) }) {
        scratch.rewind(); scratch.along(bridge.top); scratch.along(bridge.low, back = true); scratch.close()
        val n = Ribbon.N
        drawPath(scratch, Brush.linearGradient(
            0f to lerp(coral, tint.redSoft, shrink).copy(alpha = .75f),
            (.45f - .22f * grow + .24f * shrink).coerceIn(.05f, .95f) to lerp(sand, if (grow > shrink) mint else coral, strength).copy(alpha = .6f + .2f * strength),
            1f to lerp(mint, tint.go, grow).copy(alpha = .8f + .18f * grow),
            start = Offset(bridge.x[0], bridge.y[0]), end = Offset(bridge.x[n], bridge.y[n])), alpha * if (tint.dark) .7f else 1f)
        clipPath(scratch) {
            for (j in 0..1) { val u = Ribbon.swell(t, j); if (u > 0f && u < 1f) spark(on(bridge.light, u), 46f, alpha * .17f * sin(PI.toFloat() * u)) }
        }
        scratch.rewind(); scratch.along(bridge.light)
        drawPath(scratch, tint.line, alpha * if (tint.dark) .4f else 1f, Stroke(2.6f))
        for (i in 0..2) {
            val u = (t / Ribbon.FLOWS + i * .34f) % 1f
            spark(on(bridge.light, u) + Offset(0f, (i - 1) * 8f * u), 9f - 2 * i, alpha * min(1f, min(u, 1f - u) * 5f))
        }
    }
}
