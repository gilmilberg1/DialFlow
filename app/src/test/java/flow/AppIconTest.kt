package flow

import android.content.*
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*

/** Exactly one door of the app is open at any time, whatever is chosen. The row of icons goes to build/screens/icons. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "iw-rIL-w384dp-h832dp-xhdpi")
class AppIconTest {
    @get:Rule val ui = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private fun doors() = app.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(app.packageName), 0).map { it.activityInfo.name }

    @Test fun oneDoorForEachChoice() {
        assertEquals("the old name, so that placed icons stay", listOf("flow.MainActivity"), doors())
        assertEquals(AppIcon.Ball, AppIcon.now(app))
        for (icon in AppIcon.entries + AppIcon.Bridge + AppIcon.Ball) {
            AppIcon.put(app, icon)
            assertEquals(listOf(icon.door), doors()); assertEquals(icon, AppIcon.now(app))
        }
        // The app itself is never shut, so calls, notes and the phone role do not depend on the icon.
        assertNotNull(Intent(app, Home::class.java).resolveActivity(app.packageManager))
    }

    @Test fun waitsForTheEndOfTheCallAndOfTheVisit() {
        AppIcon.wish(AppIcon.Ring)
        assertEquals(AppIcon.Ball, AppIcon.now(app))
        Desk.board.value = Board(listOf(Leg("1", LegState.Active, "0545550101")))
        try { AppIcon.settle(app); assertEquals("never during a call", AppIcon.Ball, AppIcon.now(app)) } finally { Desk.board.value = Board() }
        AppIcon.settle(app); assertEquals(AppIcon.Ring, AppIcon.now(app))
        AppIcon.put(app, AppIcon.Ball); AppIcon.settle(app); assertEquals("a wish counts once", AppIcon.Ball, AppIcon.now(app))
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun row() = draw(false, "icons")
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun darkRow() = draw(true, "icons-dark")
    private fun draw(dark: Boolean, name: String) {
        var chosen by mutableStateOf(AppIcon.Ball)
        lateinit var view: android.view.View
        ui.mainClock.autoAdvance = false
        ui.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            FlowTheme(dark) { androidx.compose.foundation.layout.Column { IconRow(chosen) { chosen = it } } }
        }
        val frames = mutableListOf<android.graphics.Bitmap>()
        fun frame(after: Long) {
            ui.mainClock.advanceTimeBy(after); ui.waitForIdle()
            frames += ui.runOnIdle { android.graphics.Bitmap.createBitmap(view.width, 340, android.graphics.Bitmap.Config.ARGB_8888).also { val c = android.graphics.Canvas(it); c.drawColor(if (dark) 0xff1d2221.toInt() else 0xfffcfcfa.toInt()); view.draw(c) } }
        }
        frame(600)
        ui.onNodeWithContentDescription(app.getString(R.string.icon_line)).performClick()
        repeat(6) { frame(80) }; frame(900)
        assertEquals(AppIcon.Line, chosen)
        ui.onNodeWithContentDescription(app.getString(R.string.icon_line)).assertIsSelected()
        val out = android.graphics.Bitmap.createBitmap(view.width * 2, 4 * 340, android.graphics.Bitmap.Config.ARGB_8888)
        frames.forEachIndexed { i, b -> android.graphics.Canvas(out).drawBitmap(b, (i % 2 * view.width).toFloat(), (i / 2 * 340).toFloat(), null) }
        java.io.File("build/screens/icons").apply { mkdirs() }.resolve("$name.webp").outputStream().use { check(out.compress(android.graphics.Bitmap.CompressFormat.WEBP_LOSSY, 86, it)) }
    }
}
