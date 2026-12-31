package flow

import androidx.compose.ui.geometry.Offset
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

/** The liquid between decline and answer, without a screen. */
class RibbonTest {
    private fun outside(side: FloatArray, i: Int, cx: Float, cy: Float, r: Float) = hypot(side[2 * i] - cx, side[2 * i + 1] - cy) - r

    /** Both ends of both edges lie under their circles, and no edge has a jump. */
    private fun check(b: Ribbon, red: Offset, green: Offset, shrink: Float, grow: Float, size: Float = 1f) {
        val r = b.hides(1f, shrink, .38f); val g = b.hides(size, grow, .17f)
        for (side in listOf(b.top, b.low)) {
            assertTrue(side.all { it.isFinite() })
            assertTrue("decline", outside(side, 0, Ribbon.RED + red.x, red.y, r) <= 0f)
            for (i in (if (size == 1f) Ribbon.ALL - 2 else Ribbon.ALL - 1) until Ribbon.ALL) assertTrue("answer $i", outside(side, i, Ribbon.GREEN + green.x, green.y, g) <= 0f)
            if (size == 1f) for (i in 1 until Ribbon.ALL) assertTrue("jump at $i", hypot(side[2 * i] - side[2 * i - 2], side[2 * i + 1] - side[2 * i - 1]) < 45f)
        }
    }

    private val pulls = listOf(Offset(102f, -16f), Offset(0f, -173f), Offset(102f, -140f), Offset(60f, 20f), Offset(102f, 34f))

    @Test fun endsStayUnderTheCircles() {
        for (answer in listOf(true, false)) for (pull in pulls) for (start in 0..25 step 3) for (rate in listOf(60, 30, 8)) {
            val b = Ribbon(); var t = .9f + start * .1f; var at = Offset.Zero; var speed = Offset.Zero; var light: Float
            val to = if (answer) pull else Offset(-pull.x, pull.y)
            for (k in 0 until rate * 2) {
                val s = k / rate.toFloat()
                if (s < .5f) { val f = min(1f, s / .2f); at = to * f; light = min(1f, 1.6f * f) } else {
                    // The spring of HandleMotion.
                    repeat(16) { val d = 1f / rate / 16; speed += (at * -430f - speed * (2 * .83f * sqrt(430f))) * d; at += speed * d }
                    light = 1f - min(1f, (s - .5f) / .18f)
                }
                val red = if (answer) Offset.Zero else at; val green = if (answer) at else Offset.Zero
                b.move(t, red, green, if (answer) 0f else light, if (answer) light else 0f)
                check(b, red, green, if (answer) 0f else light, if (answer) light else 0f)
                t += 1f / rate
            }
        }
    }

    @Test fun endsStayUnderTheCirclesWhileTheCallIsAnswered() {
        val b = Ribbon(); var t = .9f
        for (k in 0..30) {
            val open = 1f - k / 60f; val red = Offset(185.5f * (1 - open), 0f); val green = Offset(-60f * (1 - open), 0f)
            b.move(t, red, green, 0f, 0f, open); check(b, red, green, 0f, 0f, open); t += .016f
        }
    }

    @Test fun flowsAtRestAndTrailsBehindAPull() {
        val b = Ribbon(); val n = Ribbon.N / 2
        val height = (0..160).map { b.move(.9f + it / 60f, Offset.Zero, Offset.Zero, 0f, 0f); b.y[n] }
        val width = (0..160).map { b.move(4f + it / 60f, Offset.Zero, Offset.Zero, 0f, 0f); b.low[2 * n + 1] - b.top[2 * n + 1] }
        assertTrue("sways", height.max() - height.min() > 10f)
        assertTrue("swells", width.max() - width.min() > 5f)
        val up = Offset(0f, -150f)
        b.move(6.7f, Offset.Zero, up, 0f, 1f); val first = b.y[n]
        for (i in 1..180) b.move(6.7f + i / 60f, Offset.Zero, up, 0f, 1f)
        assertTrue("follows late", first - b.y[n] > 40f)
    }

    @Test fun theSameMomentTwiceMovesNothing() {
        val b = Ribbon(); b.move(1f, Offset.Zero, Offset.Zero, 0f, 0f); b.move(1.03f, Offset.Zero, Offset(90f, 0f), 0f, 1f)
        val once = b.top.copyOf(); b.move(1.03f, Offset.Zero, Offset(90f, 0f), 0f, 1f)
        assertArrayEquals(once, b.top, 0f)
    }
}
