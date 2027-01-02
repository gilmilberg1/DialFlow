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
    private lateinit var model: Model
    /** The phone's contacts of this test. */
    private val phone = mutableMapOf("y" to yael, "d" to Person("d", "דניאל", null, listOf(Line("0545550102", "נייד"))))
    private val pen = object : Pen {
        var leave = true; var answer: Written? = null; var wrote: List<Entry>? = null; var picture: Picture? = null; var gone: String? = null
        val shelf = Shelf("com.google", "someone@example.com")
        override fun allowed() = leave
        override suspend fun read(key: String) = phone[key]?.let { p -> Form(key, p.name, listOf(Part(1, shelf, 1, true), Part(2, Shelf("com.whatsapp", "WhatsApp"), 1, false)), listOf(
            Entry(0, Field.Given, p.name, spots = listOf(Cell(1, 10))), Entry(1, Field.Family, if (key == "y") "כהן" else "", spots = listOf(Cell(1, 10))), Entry(2, Field.Phone, p.lines[0].raw, 2, spots = listOf(Cell(1, 11)))), p.photo, listOf(Cell(1, 12)), 1, 1) }
        override suspend fun shelves() = listOf(shelf, Shelf(null, null))
        override suspend fun write(form: Form, entries: List<Entry>, picture: Picture?, shelf: Shelf?): Written {
            answer?.let { return it }
            wrote = entries; this.picture = picture
            val key = "new"
            phone.remove(form.key)
            phone[key] = Person(key, entries.filter { it.field == Field.Given || it.field == Field.Family }.joinToString(" ") { it.text }.trim(), form.photo, entries.filter { it.field == Field.Phone && it.text.isNotBlank() }.map { Line(it.text, "נייד") })
            return Written.Saved(key)
        }
        override suspend fun delete(key: String): Written { gone = key; phone.remove(key); return Written.Saved(key) }
    }
    private fun start(dark: Boolean = false, begin: () -> Unit) {
        model = Model(app, object : Directory {
            override suspend fun load(id: Long?) = phone.values.toList()
            override suspend fun resolve(key: String) = phone[key]
        }, book.library(), object : History { override fun allowed() = false; override suspend fun load() = emptyList<Recent>() }, DeviceSims(app), pen)
        model.address.value = AddressState(phone.values.toList())
        ui.setContent { FlowTheme(dark) { if (shown) {
            val state by model.address.collectAsState()
            cards = rememberCards(model, state.people.associateBy { it.key }) { _, _, _ -> }; LaunchedEffect(Unit) { begin() }
        } } }
    }
    private fun visible(id: Int) = ui.waitUntil(8000) { ui.onAllNodesWithText(text(id)).fetchSemanticsNodes().isNotEmpty() }
    private fun line(id: Int, last: Boolean = false) = ui.onAllNodes(hasSetTextAction() and hasContentDescription(text(id))).let { if (last) it.onLast() else it.onFirst() }

    @Test fun aPersonIsEditedInTheirCard() {
        runBlocking { app.saveReply("y", "שלי"); book.library().add(listOf("y")); book.library().remember("y", "0545550101") }
        start { cards.open("y") }
        visible(R.string.contact_edit)
        ui.onNodeWithText(text(R.string.contact_edit)).performScrollTo().performClick()
        visible(R.string.another_number)
        ui.onNodeWithText(text(R.string.save)).assertIsNotEnabled()
        line(R.string.field_family).performTextReplacement("לוי")
        line(R.string.field_phone).performScrollTo().performTextReplacement("054-5550109x")
        ui.onNodeWithText(text(R.string.another_number)).performScrollTo().performClick()
        line(R.string.field_phone, true).performTextInput("035550101")
        // Nobody leaves with something unsaved by accident.
        ui.onNodeWithContentDescription(text(R.string.close)).performClick()
        visible(R.string.unsaved); assertNull(pen.wrote)
        // The phone does not allow it yet: the first touch explains and nothing is lost.
        pen.leave = false
        ui.onNodeWithText(text(R.string.save)).performClick()
        visible(R.string.write_why); visible(R.string.write_allow); assertNull(pen.wrote)
        pen.leave = true
        ui.onNodeWithText(text(R.string.write_allow)).performClick()
        ui.waitUntil(8000) { cards.side == Side.Details }
        assertEquals(listOf("יעל", "לוי", "054-5550109", "035550101"), pen.wrote!!.filter { it.text.isNotBlank() }.map { it.text })
        assertEquals("new", cards.person)
        ui.waitUntil(8000) { ui.onAllNodesWithText("יעל לוי").fetchSemanticsNodes().isNotEmpty() }
        // What belongs to the person came along with the new key.
        runBlocking {
            assertEquals("שלי", app.replies.first()[replyKey("new")]); app.saveReply("new", "")
            val row = book.library().records().single(); assertEquals("new", row.key); assertEquals("054-5550109", row.preferred)
        }
    }
    @Test fun whatWasTypedStaysWhenThePhoneSaysNo() {
        start { cards.open("y", Side.Edit) }
        visible(R.string.another_number)
        line(R.string.field_given).performTextReplacement("יעלי")
        for ((answer, words) in listOf(Written.Failed to R.string.write_failed, Written.Changed to R.string.write_changed, Written.Refused to R.string.write_refused)) {
            pen.answer = answer
            ui.onNodeWithText(text(R.string.save)).performClick()
            visible(words)
            line(R.string.field_given).assertTextContains("יעלי")
        }
        visible(R.string.app_settings)
    }
    @Test fun someoneNewBecomesACardAndAFavorite() {
        start { cards.dial("0545550175") }
        visible(R.string.save_new)
        ui.onNodeWithText(text(R.string.save_new)).performClick()
        visible(R.string.to_favorites)
        line(R.string.field_phone).assertTextContains("0545550175")
        line(R.string.field_given).performTextInput("נטע")
        ui.onNodeWithText(text(R.string.to_favorites)).performScrollTo().performClick().assertIsOn()
        ui.onAllNodesWithText(app.getString(R.string.kept_in, "Google")).onLast().performScrollTo().performClick()
        ui.onNodeWithText("someone@example.com", substring = true).performScrollTo().assertIsDisplayed()
        ui.onNodeWithText(text(R.string.save)).performClick()
        ui.waitUntil(8000) { cards.side == Side.Details }
        ui.waitUntil(8000) { ui.onAllNodesWithText("נטע").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf("new"), runBlocking { book.library().records().map { it.key } })
    }
    @Test fun aNumberIsAddedToSomeoneWhoIsThere() {
        start { cards.dial("0545550175") }
        visible(R.string.save_to)
        ui.onNodeWithText(text(R.string.save_to)).performClick()
        ui.waitUntil(8000) { ui.onAllNodesWithText("דניאל").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("דניאל").performClick()
        visible(R.string.contact_edit)
        assertEquals(listOf("0545550102", "0545550175"), model.draft!!.lasting.filter { it.field == Field.Phone }.map { it.text })
        ui.onNodeWithText(text(R.string.save)).assertIsEnabled()
    }
    @Test fun deletingAsksByName() {
        runBlocking { book.library().add(listOf("y")) }
        start { cards.open("y", Side.Edit) }
        visible(R.string.contact_delete)
        ui.onNodeWithText(text(R.string.contact_delete)).performScrollTo().performClick()
        ui.waitUntil(8000) { ui.onAllNodesWithText(app.getString(R.string.delete_ask, "יעל")).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText(text(R.string.cancel)).performClick()
        visible(R.string.another_number); assertNull(pen.gone)
        ui.onNodeWithText(text(R.string.contact_delete)).performScrollTo().performClick()
        visible(R.string.delete_yes)
        ui.onNodeWithText(text(R.string.delete_yes)).performClick()
        ui.waitUntil(8000) { cards.side == null }
        assertEquals("y", pen.gone); assertEquals(emptyList<Star>(), runBlocking { book.library().records() })
    }

    @Test fun contact() = form(false, "contact")
    @Test fun contactDark() = form(true, "contact-dark")
    @Test @Config(qualifiers = "iw-rIL-w360dp-h640dp-xhdpi", fontScale = 1.5f) fun contactLarge() = form(false, "contact-large")
    private fun form(dark: Boolean, name: String) {
        start(dark) { cards.open("y") }
        visible(R.string.contact_edit); Thread.sleep(300); ui.waitForIdle()
        val film = Film(dark)
        ui.onNodeWithText(text(R.string.contact_edit)).performScrollTo()
        ui.mainClock.autoAdvance = false
        ui.onNodeWithText(text(R.string.contact_edit)).performClick()
        repeat(20) { if (cards.side != Side.Edit) { ui.mainClock.advanceTimeBy(16); Thread.sleep(20) } }
        film.frame(90); film.frame(90); film.frame(140); film.frame(1500)
        line(R.string.field_family).performClick(); film.frame(260); film.frame(900)
        reach(ui.onNodeWithText(text(R.string.another_number)))
        ui.onNodeWithText(text(R.string.another_number)).performClick(); film.frame(70); film.frame(60); film.frame(80); film.frame(1200)
        ui.runOnIdle { model.draft!!.run { put(entries.last { it.field == Field.Phone }.copy(text = "035550101")); add(Field.Birthday.let { Field.Company }, "מאפייה") } }; film.frame(1500)
        ui.runOnIdle { model.draft!!.run { focus = entries.first { it.field == Field.Birthday }.id } }; ui.mainClock.advanceTimeBy(900)
        reach(ui.onNodeWithContentDescription(text(R.string.wheel_month))); film.frame(100)
        ui.runOnIdle { model.draft!!.crop = Crop(android.graphics.BitmapFactory.decodeFile("src/test/resources/portraits/cast1.jpg")) }; film.frame(160); film.frame(1300)
        ui.onNodeWithText(text(R.string.photo_take)).performClick(); repeat(60) { if (model.draft!!.crop != null) { ui.mainClock.advanceTimeBy(16); Thread.sleep(20) } }
        film.frame(160); film.frame(1400)
        ui.onNodeWithText(text(R.string.save)).performClick(); repeat(60) { if (pen.wrote == null) { ui.mainClock.advanceTimeBy(16); Thread.sleep(20) } }
        Thread.sleep(200); film.frame(260); film.frame(400); film.frame(200); film.frame(1500)
        film.save(name); ui.mainClock.autoAdvance = true
    }
    @Test fun others() {
        start { cards.create("דוד", "0545550199") }
        visible(R.string.to_favorites); Thread.sleep(200); ui.waitForIdle()
        val film = Film(false); film.frame(0)
        ui.onNodeWithText(text(R.string.to_favorites)).performScrollTo().performClick(); film.frame(0)
        ui.runOnIdle { cards.dial("0545550199") }; film.frame(0)
        ui.onNodeWithText(text(R.string.save_to)).performClick(); ui.waitForIdle(); film.frame(0)
        ui.runOnIdle { cards.open("y", Side.Edit) }; visible(R.string.contact_delete)
        ui.onNodeWithText(text(R.string.contact_delete)).performScrollTo().performClick(); ui.waitForIdle(); film.frame(0)
        film.save("contact-others")
    }
    private inner class Film(private val dark: Boolean) {
        private val frames = mutableListOf<Bitmap>()
        fun frame(after: Long) {
            if (after > 0) ui.mainClock.advanceTimeBy(after)
            val view = ShadowDialog.getLatestDialog().window!!.decorView
            frames += ui.runOnIdle { Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { val c = Canvas(it); c.drawColor(if (dark) 0xff0c0e0d.toInt() else 0xffbdbcb7.toInt()); view.draw(c) } }
        }
        fun save(name: String) {
            val w = 300; val h = frames[0].height * w / frames[0].width; val n = 6
            val out = Bitmap.createBitmap(n * w, (frames.size + n - 1) / n * h, Bitmap.Config.ARGB_8888); val canvas = Canvas(out); val soft = Paint(Paint.FILTER_BITMAP_FLAG)
            frames.forEachIndexed { i, b -> canvas.drawBitmap(b, null, Rect(i % n * w, i / n * h, i % n * w + w, i / n * h + h), soft) }
            java.io.File("build/screens/person").apply { mkdirs() }.resolve("$name.webp").outputStream().use { check(out.compress(Bitmap.CompressFormat.WEBP_LOSSY, 88, it)) }
        }
    }
    private fun open(dark: Boolean = false, message: Boolean = false) {
        runBlocking { book.library().add(listOf("y")) }
        start(dark) { cards.open("y", if (message) Side.Message else Side.Details) }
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
        // The field is locked while it is written, so its going away is not yet the end.
        ui.waitUntil(8000) { kept() == "אחזור עד הערב" }
        ui.waitUntil(8000) { ui.onAllNodes(hasText("ההודעה ליעל", substring = true) and hasClickAction()).fetchSemanticsNodes().size == 1 }
        row().assertTextContains("אחזור עד הערב").assertTextContains(text(R.string.reply_personal))
        // And back to what everyone hears.
        row().performScrollTo().performClick()
        ui.onNodeWithText(text(R.string.reply_reset)).performScrollTo().performClick()
        ui.waitUntil(8000) { kept() == null }
        ui.waitUntil(8000) { ui.onAllNodes(hasText("ההודעה ליעל", substring = true) and hasClickAction()).fetchSemanticsNodes().size == 1 }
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
