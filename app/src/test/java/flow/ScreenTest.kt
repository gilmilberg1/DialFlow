package flow

import android.graphics.Bitmap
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

    private fun render(name: String, dark: Boolean, empty: Boolean = false) {
        val app = RuntimeEnvironment.getApplication()
        val portrait = File("src/test/resources/portraits/astronaut.png").absoluteFile.toURI().toString()
        val names = listOf("Eileen Collins", "דנה לוי", "Ari", "מאיה", "Alex", "יונתן כהן")
        val people = if (empty) emptyList() else names.mapIndexed { i, label ->
            Person("fixture$i", label, if (i == 0) portrait else null, listOf(Line("123", "")), true)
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
            ui.setContent {
                view = LocalView.current
                Shell(dark) { page -> People(model, page, Options()) { _, _, _ -> error("Unexpected action") } }
            }
            val label = if (empty) app.getString(R.string.welcome) else names.last()
            ui.waitUntil(10000) { ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText(label).assertIsDisplayed()
            if (!empty) ui.waitUntil(10000) {
                coil.Coil.imageLoader(app).memoryCache?.keys?.any { it.key == "$portrait-0" } == true
            }
            ui.mainClock.advanceTimeBy(400)
            ui.waitForIdle()
            val image = ui.runOnIdle {
                Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also {
                    view.draw(android.graphics.Canvas(it))
                }
            }
            val file = File("build/screens/$name.png")
            checkNotNull(file.parentFile).mkdirs()
            file.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally { book.close() }
    }
}
