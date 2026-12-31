package flow

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = [35])
class ScreenTest {
    @get:Rule val ui = createComposeRule()

    @Test @Config(qualifiers = "en-rUS-w411dp-h890dp-mdpi")
    fun english() = render("en-411-light", false)

    @Test @Config(qualifiers = "iw-rIL-w360dp-h780dp-mdpi")
    fun hebrew() = render("he-360-light", false)

    @Test @Config(qualifiers = "iw-rIL-w411dp-h890dp-mdpi")
    fun hebrewDark() = render("he-411-dark", true)

    @Test @Config(qualifiers = "en-rUS-w360dp-h780dp-mdpi")
    fun empty() = render("en-360-empty", false, true)

    @Test @Config(qualifiers = "iw-rIL-w360dp-h780dp-mdpi")
    fun slowDrag() = render("he-gesture", false, drag = true)

    private fun render(name: String, dark: Boolean, empty: Boolean = false, drag: Boolean = false) {
        val sent = mutableListOf<Action>()
        val app = RuntimeEnvironment.getApplication()
        fun mock(i: Int) = File("src/test/resources/portraits/mock$i.jpg").absoluteFile.toURI().toString()
        val portrait = mock(0)
        val names = listOf("נועה", "אמא", "אבא", "מאיה", "איתי", "עומר", "Alex", "יונתן כהן", "Ari")
        val people = if (empty) emptyList() else names.mapIndexed { i, label ->
            Person("fixture$i", label, if (i == 7) null else mock(i), listOf(Line("123", "")), true)
        }
        val book = Book.open(app, "screen.db")
        val model = Model(app, object : Directory {
            override suspend fun load(id: Long?) = people
            override suspend fun resolve(key: String) = null
        }, book.library())
        val keys = people.map { it.key }.toSet()
        runBlocking { model.db.reconcile(keys, keys) }
        model.address.value = AddressState(people)
        try {
            lateinit var view: android.view.View
            val wave = androidx.compose.runtime.mutableStateOf(false)
            ui.setContent {
                view = LocalView.current
                Shell(dark, wave = wave.value) { page -> People(model, page, Options()) { action, _, _ -> sent.add(action) } }
            }
            val label = if (empty) app.getString(R.string.welcome) else names.last()
            ui.waitUntil(10000) { ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText(label).assertIsDisplayed()
            if (!empty) ui.waitUntil(10000) {
                coil.Coil.imageLoader(app).memoryCache?.keys?.any { it.key == "$portrait-0" } == true && names.indices.all { i ->
                    i == 7 || coil.Coil.imageLoader(app).memoryCache?.keys?.any { it.key == "${mock(i)}-0" } == true }
            }
            ui.mainClock.advanceTimeBy(400)
            ui.waitForIdle()
            fun snapshot(suffix: String) {
                ui.waitForIdle()
                val image = ui.runOnIdle {
                    Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also {
                        view.draw(android.graphics.Canvas(it))
                    }
                }
                val file = File("build/screens/$suffix.png")
                checkNotNull(file.parentFile).mkdirs()
                file.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            }
            snapshot(name)
            if (!drag && !empty) {
                wave.value = true
                ui.mainClock.advanceTimeBy(500)
                snapshot("$name-wave")
                ui.onNodeWithText(app.getString(Page.Settings.label)).performClick()
                ui.mainClock.advanceTimeBy(1200)
                ui.onNodeWithText(app.getString(Page.Settings.label)).assertIsSelected()
                snapshot("$name-wave-edge")
                wave.value = false
                ui.mainClock.advanceTimeBy(500)
                snapshot("$name-edge")
            }
            if (!drag) check(sent.isEmpty())
            if (drag) {
                val tile = ui.onNodeWithContentDescription(names.first())
                fun move(distance: Int, right: Boolean) {
                    tile.performTouchInput {
                        val displacement = if (right) Offset(distance.toFloat(), 0f) else Offset(0f, -distance.toFloat())
                        moveTo(center + displacement, delayMillis = 48)
                    }
                }
                var index = 0
                fun frame() = snapshot("drag/" + (index++).toString().padStart(3, '0'))
                fun release() {
                    ui.mainClock.autoAdvance = false
                    try {
                        tile.performTouchInput { up() }
                        repeat(6) {
                            ui.mainClock.advanceTimeBy(48)
                            frame()
                        }
                    } finally { ui.mainClock.autoAdvance = true }
                }
                frame()
                // Leave the touch slop in one block. The idling test clock would otherwise run into the long press.
                fun grab(axis: Offset) = tile.performTouchInput { down(center); moveTo(center + axis * 10f, delayMillis = 96) }
                grab(Offset(0f, -1f))
                for (d in 12..76 step 2) {
                    move(d, false)
                    frame()
                    if (d in listOf(22,38,74)) {
                        // Only the action the finger is heading for is announced.
                        val said = if (d < 72) R.string.chat else R.string.tip_chat
                        ui.onNodeWithContentDescription(app.getString(said).replace('\n', ' ')).assertExists()
                        for (other in listOf(R.string.call, R.string.sms, R.string.menu)) ui.onNodeWithContentDescription(app.getString(other)).assertDoesNotExist()
                        snapshot("up-$d")
                    }
                    check(sent.isEmpty())
                }
                for (d in 74 downTo 26 step 2) {
                    move(d, false)
                    frame()
                }
                release()
                check(sent.isEmpty())
                ui.onNodeWithText(names.first()).assertIsDisplayed()
                grab(Offset(1f, 0f))
                for (d in 12..76 step 2) {
                    move(d, true)
                    frame()
                    check(sent.isEmpty())
                }
                ui.onNodeWithContentDescription(app.getString(R.string.tip_call)).assertExists()
                snapshot("right-76")
                release()
                check(sent == listOf(Action.Call))
            }
        } finally { book.close() }
    }
}
