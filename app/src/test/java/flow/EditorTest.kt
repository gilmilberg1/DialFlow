package flow

import android.graphics.*
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.*
import org.robolectric.shadows.ShadowDialog

/** The card of a person and what is written on it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "iw-rIL-w384dp-h832dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorTest {
    @get:Rule val ui = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private fun text(id: Int) = app.getString(id)
    private lateinit var book: Book
    private var shown by mutableStateOf(true)
    private val yael = Person("y", "יעל", java.io.File("src/test/resources/portraits/cast6.jpg").absoluteFile.toURI().toString(), listOf(Line("0545550101", "נייד")))

    @Before fun prepare() { runBlocking { app.saveReply("y", ""); app.saveReply(null, "") }; book = Book.open(app, "editor.db") }
    @After fun close() { shown = false; ui.waitForIdle(); Thread.sleep(150); book.close() }

    private lateinit var cards: Cards
    private fun open(dark: Boolean = false, message: Boolean = false) {
        runBlocking { book.library().add(listOf("y")) }
        val model = Model(app, object : Directory {
            override suspend fun load(id: Long?) = listOf(yael)
            override suspend fun resolve(key: String) = yael
        }, book.library(), object : History { override fun allowed() = false; override suspend fun load() = emptyList<Recent>() })
        ui.setContent { FlowTheme(dark) { if (shown) { cards = rememberCards(model, mapOf("y" to yael)) { _, _, _ -> }; LaunchedEffect(Unit) { cards.message = message; cards.person = "y" } } } }
        ui.waitUntil(8000) { ui.onAllNodesWithText(if (message) text(R.string.reply_ready) else "0545550101", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }
    private fun kept() = runBlocking { app.replies.first()[replyKey("y")] }
    private fun field() = ui.onNode(hasSetTextAction())
    private fun row() = ui.onNode(hasText("ההודעה ליעל", substring = true) and hasClickAction())

    @Test fun theMessageIsWrittenFromTheCard() {
        open()
        row().assertTextContains(text(R.string.reply_inherited)).performScrollTo().performClick()
        field().assertIsDisplayed()
        ui.onNodeWithText(text(R.string.save)).assertIsNotEnabled()
        field().performTextInput("אחזור עד הערב")
        ui.onNodeWithText(text(R.string.save)).assertIsEnabled().performClick()
        ui.waitUntil(8000) { ui.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty() }
        assertEquals("אחזור עד הערב", kept())
        row().assertTextContains("אחזור עד הערב").assertTextContains(text(R.string.reply_personal))
        // And back to what everyone hears.
        row().performScrollTo().performClick()
        ui.onNodeWithText(text(R.string.reply_reset)).performScrollTo().performClick()
        ui.waitUntil(8000) { ui.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty() }
        assertNull(kept())
        row().assertTextContains(text(R.string.reply_inherited))
    }

    @Test fun nothingUnsavedIsLostWithoutAsking() {
        open(message = true)
        ui.onNodeWithText(text(R.string.reply_3)).performScrollTo().performClick()
        ui.onNode(hasText(text(R.string.reply_3)) and isSelected()).assertIsDisplayed()
        ui.onNodeWithContentDescription(text(R.string.close)).performClick()
        ui.waitUntil(8000) { ui.onNodeWithText(text(R.string.unsaved)).isDisplayed() }
        assertNull(kept())
        // Writing on takes the question back.
        field().performTextReplacement("x")
        ui.onNodeWithText(text(R.string.unsaved)).assertDoesNotExist()
        ui.onNodeWithText(text(R.string.cancel)).performClick()
        ui.onNodeWithText(text(R.string.leave_unsaved)).performClick()
        row().assertTextContains(text(R.string.reply_inherited))
        assertNull(kept())
        // From the card itself the sign closes everything.
        ui.onNodeWithContentDescription(text(R.string.close)).performClick()
        ui.waitForIdle()
        assertNull(cards.person)
    }

    @Test fun aNewKeyOfTheContactKeepsTheMessage() = runBlocking {
        app.saveReply("old", "שלי"); app.saveReply("here", "כאן"); app.saveReply("gone", "עוד")
        app.followReplies(setOf("here", "new")) { if (it == "old") "new" else null }
        val all = app.replies.first()
        assertEquals("שלי", all[replyKey("new")]); assertNull(all[replyKey("old")])
        assertEquals("כאן", all[replyKey("here")]); assertEquals("whoever cannot be found is not forgotten", "עוד", all[replyKey("gone")])
        for (key in listOf("new", "here", "gone")) app.saveReply(key, "")
    }

    @Test fun names() { assertEquals("יעל", toName("יעל")); assertEquals("\u05beDana", toName("Dana")) }

    @Test fun message() = sheet(false, "message")
    @Test fun messageDark() = sheet(true, "message-dark")
    @Test @Config(qualifiers = "iw-rIL-w360dp-h640dp-xhdpi", fontScale = 1.5f) fun messageLarge() = sheet(false, "message-large")

    /** A scroll needs the clock, so it runs for that long. */
    private fun reach(node: SemanticsNodeInteraction) { ui.mainClock.autoAdvance = true; node.performScrollTo(); ui.waitForIdle(); ui.mainClock.autoAdvance = false }

    /** One way through: the card, the turn, a ready text, the question, saving and the way back. */
    private fun sheet(dark: Boolean, name: String) {
        open(dark)
        val frames = mutableListOf<Bitmap>()
        fun frame(after: Long = 0) {
            if (after > 0) ui.mainClock.advanceTimeBy(after)
            val view = ShadowDialog.getLatestDialog().window!!.decorView
            frames += ui.runOnIdle { Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { val c = Canvas(it); c.drawColor(if (dark) 0xff0c0e0d.toInt() else 0xffbdbcb7.toInt()); view.draw(c) } }
        }
        Thread.sleep(300); ui.waitForIdle(); frame()
        row().performScrollTo()
        ui.mainClock.autoAdvance = false
        row().performClick(); frame(70); frame(90); frame(120); frame(1500)
        reach(ui.onNodeWithText(text(R.string.reply_3)))
        ui.onNodeWithText(text(R.string.reply_3)).performClick(); frame(180); frame(160); frame(1500)
        field().performClick(); frame(180); frame(900)
        ui.onNodeWithText(text(R.string.cancel)).performClick(); frame(900)
        ui.onNodeWithText(text(R.string.save)).performClick()
        repeat(40) { if (kept() == null) { ui.mainClock.advanceTimeBy(16); Thread.sleep(20) } }
        frame(200); frame(220); frame(200); frame(120); frame(1500)
        val w = 300; val h = frames[0].height * w / frames[0].width; val n = 6
        val out = Bitmap.createBitmap(n * w, (frames.size + n - 1) / n * h, Bitmap.Config.ARGB_8888); val canvas = Canvas(out); val soft = Paint(Paint.FILTER_BITMAP_FLAG)
        frames.forEachIndexed { i, b -> canvas.drawBitmap(b, null, Rect(i % n * w, i / n * h, i % n * w + w, i / n * h + h), soft) }
        java.io.File("build/screens/person").apply { mkdirs() }.resolve("$name.webp").outputStream().use { check(out.compress(Bitmap.CompressFormat.WEBP_LOSSY, 88, it)) }
        ui.mainClock.autoAdvance = true
    }
}
