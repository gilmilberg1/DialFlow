package flow

import android.content.*
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.util.Log
import android.view.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.savedstate.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.abs

/**
 * The bubble of a running call over other apps. It needs Android's leave to draw there. Without it nothing here happens
 * and calls are as they always were.
 *
 * Two windows share one [Drift]. At rest a small one stands just around the bubble, so that everything beside it stays
 * free for the app below. As soon as the bubble is carried or opens, a second one over the whole screen draws it, so
 * that no window has to be moved or resized while something moves. They hand over only when both show the same picture.
 */
internal class FloatWindow(private val service: Context) {
    private val drift = Drift()
    private val context: Context = try {
        // A context of the screen itself, which knows its size and whether it is dark.
        if (Build.VERSION.SDK_INT >= 31) service.createWindowContext(service.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY), TYPE, null) else service
    } catch (e: RuntimeException) { Log.w(TAG, "no window context", e); service }
    /** The same with the language of the app, which a context of the screen does not know. */
    private val words: Context = context.createConfigurationContext(Configuration().apply { setLocales(service.resources.configuration.locales) })
    private val windows = context.getSystemService(WindowManager::class.java)
    private val density get() = context.resources.displayMetrics.density
    private var small: Page? = null
    private var big: Page? = null
    /** The small window of the last place, until the one at the new place is there. */
    private var old: Page? = null
    private var since = 0L
    private var clock = 0L
    private var skipped = false
    private var measured = 0L
    private var said = ""

    /** Called with every change of a call. */
    fun show(on: Boolean) { if (on) enter() else leave() }

    private fun enter() {
        if (small != null) { drift.leaving = false; return }
        drift.still = Settings.Global.getFloat(service.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        measure(); drift.arrive()
        val page = Page(false)
        windows.addView(page.view, page.params())
        small = page; clock = 0L
        up.value = true
        Choreographer.getInstance().postFrameCallback(tick)
    }
    /** It shrinks away. A new call screen does not wait for that. */
    private fun leave() { if (small != null) { drift.open = false; drift.leaving = true; up.value = false } }

    fun close() {
        Choreographer.getInstance().removeFrameCallback(tick)
        for (page in listOfNotNull(big, small, old)) page.end()
        big = null; small = null; old = null; up.value = false
    }

    private val tick = object : Choreographer.FrameCallback {
        override fun doFrame(time: Long) {
            try { if (!step(time)) { close(); return } }
            catch (e: RuntimeException) { Log.w(TAG, "the bubble failed", e); try { close() } catch (_: RuntimeException) {}; return }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun step(time: Long): Boolean {
        val own = small ?: return false
        val calm = drift.idle && big == null
        // At rest the liquid moves at half the rate of the screen. Nobody sees the difference, the battery does.
        skipped = calm && !skipped
        if (skipped) return true
        if (time - measured > 1_000_000_000L) { measured = time; measure(); if (calm) own.place() }
        hand(own)
        drift.step(if (clock == 0L) 0f else (time - clock) / 1e9f)
        clock = time
        if (drift.gone) return false
        // For the emulator walk: where a finger would find it. Nothing about the call.
        if (Log.isLoggable("DialFlowCall", Log.DEBUG) && !drift.held && abs(drift.vx) + abs(drift.vy) < 1f) {
            val now = "float=${if (drift.open) "open" else "rest"} at ${(drift.x * density).toInt()} ${(drift.y * density).toInt()}"
            if (now != said && (drift.disc > .98f || drift.rests)) { said = now; Log.d("DialFlowCall", now) }
        }
        return true
    }

    /**
     * Passes the picture from one window to the other. Nothing moves until that is done, a few frames, or both would be seen.
     * It happens only while the bubble is filled: two that are see-through, one over the other, would flash.
     */
    private fun hand(own: Page) {
        val wide = big
        val now = SystemClock.uptimeMillis()
        val moves = !drift.rests
        if (moves || drift.touched) {
            if (!moves || wide == null) since = now
            // It is made ready as soon as a finger comes down, and shows nothing yet.
            if (wide == null) { big = Page(true).also { it.show(false); windows.addView(it.view, it.params()) }; drift.lent = true }
            else {
                wide.ending = 0
                if (moves && !wide.shown && (wide.drawn > 0 && drift.solid >= 1f || now - since > 250)) wide.show(true)
                if (wide.shown && wide.drawn > 1) own.show(false)
            }
            drift.waits = moves && now - since < 400 && (wide == null || !wide.shown || own.shown || own.blank < 2)
            if (own.blank in 0..1) own.blanks()
        } else if (wide != null) {
            drift.waits = false; drift.again()
            // First a small one stands in its place and has drawn, then the large one goes. A new window instead of a moved
            // one, because Android lets a window that is moved glide there.
            if (wide.ending++ == 0) {
                if (own.stands()) own.show(true)
                else { old?.end(); old = own; small = Page(false).also { windows.addView(it.view, it.params()) } }
            }
            if (wide.ending > 1 && small.let { it != null && it.shown && it.drawn > 1 } || wide.ending > 24) { wide.end(); big = null; drift.lent = false; old?.end(); old = null }
        }
        drift.docked = !moves || drift.waits
    }

    private fun measure() {
        val s = density
        if (Build.VERSION.SDK_INT >= 30) {
            val now = windows.currentWindowMetrics
            val edge = now.windowInsets.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
            drift.size(now.bounds.width() / s, now.bounds.height() / s, edge.top / s, edge.bottom / s)
        } else {
            val size = android.graphics.Point()
            @Suppress("DEPRECATION") windows.defaultDisplay.getRealSize(size)
            drift.size(size.x / s, size.y / s, 28f, 48f)
        }
    }

    private fun able(orb: Orb): Boolean {
        val board = Desk.board.value; val leg = board.ends ?: return false
        return when (orb) {
            Orb.Hold -> leg.state == LegState.Held || (leg.state == LegState.Active && Can.Hold in leg.can)
            Orb.Mute -> leg.state != LegState.Held
            Orb.Speaker -> board.sound.of(WayKind.Speaker).isNotEmpty()
            else -> true
        }
    }
    private fun act(orb: Orb) {
        val board = Desk.board.value; val leg = board.ends ?: return; val hand = Desk.hand ?: return; val sound = board.sound
        when (orb) {
            Orb.Hold -> hand.hold(leg.id, leg.state != LegState.Held)
            Orb.Mute -> hand.mute(!sound.muted)
            Orb.Speaker -> (if (sound.current?.kind == WayKind.Speaker) sound.quiet else sound.of(WayKind.Speaker).firstOrNull())?.let(hand::route)
            Orb.End -> hand.hangUp(leg.id)
            Orb.Full -> { drift.open = false; service.launchSafe(CallNotice.screen(service)) }
        }
    }

    /** One of the two windows. */
    private inner class Page(private val whole: Boolean) {
        var drawn = 0
        var ending = 0
        var shown by mutableStateOf(true); private set
        /** Frames since it has drawn itself empty, -1 as long as it has not. */
        var blank = -1; private set
        fun show(on: Boolean) { if (shown != on) { shown = on; drawn = 0; blank = -1 } }
        fun blanks() { blank++ }
        private val at = IntArray(2)
        private val owner = Owner()
        /** Where this window really is, in dp. A phone may put it somewhere else than it was told. */
        private val origin: () -> Offset = { view.getLocationOnScreen(at); Offset(at[0] / density, at[1] / density) }
        val view: ComposeView = ComposeView(words).apply {
            setViewTreeLifecycleOwner(owner); setViewTreeSavedStateRegistryOwner(owner)
            owner.begin()
            // The bubble has its own dark colors, and behind it there is only the app below.
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            if (Build.VERSION.SDK_INT >= 29) isForceDarkAllowed = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                val board by Desk.board.collectAsStateWithLifecycle()
                // The last picture stays while the bubble leaves, although the call is gone by then.
                var kept by remember { mutableStateOf(board) }
                if (board.busy) kept = board
                val dark = when (Desk.options?.theme) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
                FlowTheme(dark) {
                    CompositionLocalProvider(LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr, LocalDensity provides androidx.compose.ui.unit.Density(density, 1f)) {
                        CallFloat(drift, kept, origin, System::currentTimeMillis, ::act, Modifier.fillMaxSize().floats(drift, origin, ::able, ::act)
                            .drawWithContent { if (shown) drawContent() else if (blank < 0) blank = 0; drawn++ }, !whole)
                    }
                }
            }
        }
        fun params() = WindowManager.LayoutParams(TYPE, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            title = if (whole) "DialFlow call" else "DialFlow bubble"
            windowAnimations = 0
            if (Build.VERSION.SDK_INT >= 34) setCanPlayMoveAnimation(false)
            if (Build.VERSION.SDK_INT >= 30) { fitInsetsTypes = 0; layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS }
            else if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            if (whole) { width = WindowManager.LayoutParams.MATCH_PARENT; height = WindowManager.LayoutParams.MATCH_PARENT }
            else { width = (WIDE * density).toInt(); height = (TALL * density).toInt(); x = ((drift.homeX - WIDE / 2) * density).toInt(); y = ((drift.homeY - ABOVE) * density).toInt() }
        }
        fun stands(): Boolean { val now = view.layoutParams as? WindowManager.LayoutParams ?: return false; val goal = params(); return now.x == goal.x && now.y == goal.y && now.width == goal.width }
        fun place() { if (!stands()) windows.updateViewLayout(view, params()) }
        fun end() { owner.end(); try { windows.removeViewImmediate(view) } catch (_: RuntimeException) {} }
    }

    /** Compose asks every window for these. */
    private class Owner : SavedStateRegistryOwner {
        private val cycle = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = cycle
        override val savedStateRegistry get() = saved.savedStateRegistry
        fun begin() { saved.performRestore(null); cycle.currentState = Lifecycle.State.RESUMED }
        fun end() { cycle.currentState = Lifecycle.State.DESTROYED }
    }

    companion object {
        private const val TAG = "DialFlowFloat"
        private const val TYPE = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        /** The small window: the glass and its light under a finger, and the time below. No larger, because the app below gets no touch there. */
        private const val WIDE = 88f
        private const val TALL = 94f
        private const val ABOVE = 45f
        /** The bubble is on the screen. The green capsule inside DialFlow is not needed then. */
        val up = MutableStateFlow(false)
        fun allowed(context: Context) = try { Settings.canDrawOverlays(context) } catch (_: RuntimeException) { false }
        fun page(context: Context) = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", context.packageName, null))
        /** A call that goes on while its own screen is not in front. Whoever rings has the screen and the note for themselves. */
        fun wanted(board: Board, open: Boolean) = board.busy && !board.rings && !open
    }
}
