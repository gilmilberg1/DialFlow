package flow

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import kotlin.math.*

/** The bubble of a running call: how it moves, what a finger does to it, and what it looks like (build/screens/float). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "iw-rIL-w384dp-h832dp-xhdpi")
class CallFloatTest {
    @get:Rule val ui = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private val sound = Sound(listOf(Way("1", WayKind.Ear), Way("2", WayKind.Speaker)), "1")
    private val leg = Leg("1", LegState.Active, "054-555-0101", since = 1000, can = setOf(Can.Hold, Can.Mute))
    private fun Drift.run(seconds: Float) = repeat((seconds * 60).roundToInt()) { step(1 / 60f) }

    @Test fun comesRestsAndGoes() {
        val d = Drift().apply { arrive() }
        assertFalse(d.gone); d.run(1.5f)
        assertEquals(1f, d.here, .02f); assertTrue(d.rests); assertEquals(Drift.EDGE, d.x, .5f)
        d.leaving = true; d.run(.6f); assertTrue(d.gone)
    }
    @Test fun restsAtTheNearerSide() {
        val d = Drift().apply { arrive(); run(1f) }
        d.drag(Offset(150f, 500f), Offset.Zero); assertFalse(d.rests); d.drop(); d.run(2f)
        assertTrue(d.rests); assertFalse(d.right); assertEquals(500f, d.y, 1f)
        d.drag(Offset(150f, 500f), Offset(1500f, 0f)); d.drop(); d.run(2f)
        assertTrue("a flick carries it across", d.right); assertEquals(384f - Drift.EDGE, d.x, .5f)
        d.drag(Offset(5000f, 5000f), Offset.Zero); assertTrue("never off the screen", d.x <= 384f && d.y <= 832f); d.drop(); d.run(2f)
        assertTrue("the time below it stays visible", d.y + 63f <= 832f - 24f)
    }
    @Test fun waitsForItsWindowAndThenCatchesTheFinger() {
        val d = Drift().apply { arrive(); run(1f); waits = true }
        d.drag(Offset(200f, 400f), Offset.Zero); assertEquals(Drift.EDGE, d.x, .5f)
        d.waits = false; d.step(.016f); assertTrue("no jump: ${d.x}", d.x in Drift.EDGE + 1f..140f)
        d.run(.6f); assertEquals(200f, d.x, .5f); assertEquals(400f, d.y, .5f)
        d.drag(Offset(210f, 410f), Offset.Zero); assertEquals(210f, d.x, .1f)
        d.drop(); d.run(2f); d.waits = true; d.drag(Offset(330f, 600f), Offset.Zero); d.drop(); d.waits = false; d.run(2f)
        assertTrue("a flick while it waits goes where the finger went", d.right); assertEquals(600f, d.y, 1f)
    }
    @Test fun opensInTheMiddleAndFits() {
        for ((w, h) in listOf(384f to 832f, 320f to 560f, 832f to 384f, 360f to 640f)) for (down in listOf(0f, .5f, 1f)) {
            val d = Drift().apply { size(w, h, 24f, 24f); this.down = down; arrive(); run(1f); open = true; run(2f) }
            assertEquals(1f, d.disc, .02f); assertFalse(d.rests)
            for (orb in Orb.entries) d.spot(orb).let { assertTrue("$orb leaves a screen of $w x $h: $it", it.x in 28f..w - 28f && it.y in 28f..h - 28f) }
            d.open = false; d.run(2f); assertTrue(d.rests)
        }
    }
    @Test fun turningThePhoneKeepsItOnTheScreen() {
        val d = Drift().apply { right = true; down = .9f; arrive(); run(1f) }
        d.size(832f, 384f, 24f, 24f); d.run(.5f)
        assertTrue(d.rests); assertEquals(832f - Drift.EDGE, d.x, .5f); assertTrue(d.y < 384f - 63f)
    }
    @Test fun withoutAnimationsItIsThereAtOnceAndDrawsNothingTwice() {
        val d = Drift().apply { still = true; arrive(); step(.016f) }
        assertEquals(1f, d.here, 0f); val n = d.frame; d.run(1f); assertEquals(n, d.frame)
        d.open = true; d.step(.016f); assertEquals(1f, d.disc, 0f); assertEquals(n + 1, d.frame)
    }
    @Test fun onlyWhileACallGoesOnBehindAnotherApp() {
        val talks = Board(listOf(leg)); val rings = Leg("2", LegState.Ringing, "0545550102", incoming = true)
        assertTrue(FloatWindow.wanted(talks, false)); assertTrue(FloatWindow.wanted(Board(listOf(leg.copy(state = LegState.Held))), false)); assertTrue(FloatWindow.wanted(Board(listOf(leg.copy(state = LegState.Dialing))), false))
        assertFalse("the call screen is in front", FloatWindow.wanted(talks, true)); assertFalse(FloatWindow.wanted(Board(listOf(rings)), false))
        assertFalse("somebody rings", FloatWindow.wanted(Board(listOf(leg, rings)), false)); assertFalse(FloatWindow.wanted(Board(), false)); assertFalse(FloatWindow.wanted(Board(listOf(leg.copy(state = LegState.Ended))), false))
    }

    private val acts = mutableListOf<Orb>()
    private var board by mutableStateOf(Board(listOf(leg), sound))
    private lateinit var view: android.view.View
    private val drift = Drift()
    private fun show(dark: Boolean = false) {
        ui.mainClock.autoAdvance = false
        ui.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            FlowTheme(dark) { CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides LayoutDirection.Ltr) {
                CallFloat(drift, board, { Offset.Zero }, { 103_000 }, { acts += it }, Modifier.fillMaxSize().floats(drift, { Offset.Zero }, { it != Orb.Hold }) { acts += it })
            } }
        }
        drift.size(384f, 832f, 24f, 24f); drift.arrive(); go(1f)
    }
    private fun go(seconds: Float) { ui.runOnIdle { drift.run(seconds) }; ui.mainClock.advanceTimeByFrame() }
    private fun at(x: Float, y: Float) = Offset(x * 2, y * 2)

    @Test fun aFingerOpensPressesAndCloses() {
        show()
        fun tap(x: Float, y: Float) { ui.onRoot().performTouchInput { down(at(x, y)); up() }; ui.mainClock.advanceTimeByFrame() }
        tap(300f, 700f); assertFalse("beside it nothing happens", drift.open)
        tap(drift.x, drift.y); assertTrue(drift.open); go(2f)
        for (orb in listOf(Orb.Mute, Orb.End, Orb.Speaker, Orb.Full)) drift.spot(orb).let { tap(it.x, it.y) }
        assertEquals(listOf(Orb.Mute, Orb.End, Orb.Speaker, Orb.Full), acts)
        drift.spot(Orb.Hold).let { tap(it.x, it.y) }; assertEquals("a button that cannot act does not", 4, acts.size)
        ui.onNodeWithContentDescription(app.getString(R.string.float_mute)).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); assertEquals(5, acts.size)
        tap(drift.x, drift.y + 76f); assertTrue("the ground between the buttons is no way out", drift.open)
        tap(drift.x, drift.y + drift.radius + 30f); assertFalse("beside the disc it closes", drift.open)
        go(2f); assertTrue(drift.rests)
    }
    @Test fun aFingerCarriesIt() {
        show()
        ui.onRoot().performTouchInput { down(at(drift.x, drift.y)); repeat(20) { moveBy(at(12f, 15f), 16) } }
        assertTrue(drift.held); assertEquals(Drift.EDGE + 240f, drift.x, 2f)
        ui.onRoot().performTouchInput { up() }; go(2f)
        assertTrue(drift.rests); assertTrue(drift.right); assertTrue(acts.isEmpty()); assertFalse(drift.open)
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun looks() = sheet(false, "float")
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun darkLooks() = sheet(true, "float-dark")
    private fun sheet(dark: Boolean, name: String) {
        val face = javaClass.classLoader!!.getResourceAsStream("portraits/cast0.jpg")!!.use { android.graphics.BitmapFactory.decodeStream(it) }.asImageBitmap()
        board = Board(listOf(leg.copy(who = Who("נועה לוי", null, face))), sound)
        show(dark)
        val frames = mutableListOf<android.graphics.Bitmap>()
        fun frame(after: Float) {
            go(after)
            frames += ui.runOnIdle { android.graphics.Bitmap.createBitmap(view.width, 980, android.graphics.Bitmap.Config.ARGB_8888).also { val c = android.graphics.Canvas(it); c.drawColor(if (dark) 0xff39403e.toInt() else 0xffdcdad1.toInt()); view.draw(c) } }
        }
        frame(.1f)
        drift.drag(Offset(150f, 180f), Offset(900f, 300f)); frame(.12f); drift.drop(); frame(.1f); frame(1.5f)
        drift.open = true; repeat(4) { frame(.1f) }; frame(1.2f)
        board = board.copy(sound = sound.copy(muted = true)); frame(.25f); frame(1f)
        board = board.copy(sound = sound.copy(now = "2")); frame(1f)
        board = Board(listOf(leg.copy(state = LegState.Held, who = Who("אלכסנדרה בן-ישראל קופמן"))), sound); frame(1f)
        drift.open = false; frame(.12f); frame(1.5f)
        drift.leaving = true; frame(.1f)
        val w = 320; val h = 980 * w / frames[0].width
        val out = android.graphics.Bitmap.createBitmap(5 * w, (frames.size + 4) / 5 * h, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(out); val soft = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        frames.forEachIndexed { i, b -> canvas.drawBitmap(b, null, android.graphics.Rect(i % 5 * w, i / 5 * h, i % 5 * w + w, i / 5 * h + h), soft) }
        java.io.File("build/screens/float").apply { mkdirs() }.resolve("$name.webp").outputStream().use { check(out.compress(android.graphics.Bitmap.CompressFormat.WEBP_LOSSY, 86, it)) }
    }
}
