package flow

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

class RowPullTest {
    private fun pull(vararg path: Pair<Float, Float>) = RowPull(8f).apply { path.forEach { (x, y) -> move(x, y) } }

    @Test fun rightAndLeftArmPastTheSameDistance() {
        assertNull(pull(40f to 2f, 80f to 4f).armed)
        assertEquals(Motion.Right, pull(40f to 2f, 85f to 4f).armed)
        assertEquals(Motion.Left, pull(-40f to 2f, -85f to 4f).armed)
        assertEquals(Action.Call, swipe(true) {}.at(Motion.Right))
        assertEquals(Action.Chat, swipe(true) {}.at(Motion.Left))
        assertEquals(Action.Sms, swipe(false) {}.at(Motion.Left))
    }
    @Test fun comingBackLetsGoWithoutFlicker() {
        val pull = pull(40f to 0f, 90f to 0f)
        pull.move(78f, 0f); assertEquals(Motion.Right, pull.armed)
        pull.move(66f, 0f); assertNull(pull.armed)
        pull.move(78f, 0f); assertNull(pull.armed)
        pull.move(-90f, 0f); assertEquals(Motion.Left, pull.armed)
    }
    @Test fun aScrollNeverBecomesAPull() {
        for (first in listOf(2f to 10f, 9f to 8f, -10f to -9f)) {
            val pull = pull(first, 120f to 0f, -120f to 0f)
            assertTrue(pull.lost)
            assertNull(pull.armed)
            assertEquals(0f, pull.shift)
        }
        // Begun sideways, ended slanted: nobody is called.
        assertNull(pull(12f to 1f, 90f to 95f).armed)
    }
    @Test fun theColorRunsAheadAndFillsTheWholeRow() {
        var last = 0f
        for (step in 0..20) spread(step / 20f, 0f).let { assertTrue(it >= last); last = it }
        assertEquals(0f, spread(0f, 0f))
        assertTrue("half way it covers more than the finger went", spread(.5f, 0f) > .3f)
        assertTrue("the end belongs to the armed point", spread(1f, 0f) in .8f..<.9f)
        for (step in 0..20) assertEquals(1f, spread(step / 20f, 1f))
        // Towards the face the content only gives a little, so picture and name stay in sight. The other way it makes room.
        val slide = Slide().apply { shift = 200f }
        assertTrue(slide.content(true, 10f) in 5f..10f)
        assertEquals(200f, slide.content(false, 10f))
        slide.shift = -200f
        assertEquals(-200f, slide.content(true, 10f))
        assertTrue(slide.content(false, 10f) in -10f..-5f)
    }
    @Test fun theRowFollowsAndThenResists() {
        assertEquals(0f, pull(6f to 0f).shift)
        assertEquals(32f, pull(40f to 0f).shift)
        assertEquals(-32f, pull(-40f to 0f).shift)
        assertEquals(ROW_ARM_DP - 8f + 15f, pull(ROW_ARM_DP + 50f to 0f).shift, .01f)
    }
}

/** Every list, through the pages themselves: which action comes out, for whom and with which number. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "iw-rIL-w384dp-h832dp")
@LooperMode(LooperMode.Mode.PAUSED)
class SwipeTest {
    @get:Rule val ui = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var book: Book
    private lateinit var model: Model
    private var shown by mutableStateOf(true)
    private var sims: Sims? = null
    private val got = mutableListOf<Triple<Action, String?, String?>>()
    private val cast = listOf(
        Person("a", "Alma", null, listOf(Line("0545550101", "mobile"), Line("035550101", "home", chat = false))),
        Person("b", "Ben", null, listOf(Line("0545550102", "mobile", chat = false))))
    private val now = System.currentTimeMillis()

    @Before fun prepare() {
        book = Book.open(app, "swipe.db")
        model = Model(app, object : Directory {
            override suspend fun load(id: Long?) = cast
            override suspend fun resolve(key: String) = cast.find { it.key == key }
        }, book.library())
    }
    @After fun close() {
        shown = false
        ui.waitForIdle()
        Thread.sleep(150)
        book.close()
    }
    private fun visible(text: String) = ui.waitUntil(10000) { ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun show(start: Page) {
        val history = object : History {
            override fun allowed() = true
            override suspend fun load() = listOf(
                Recent("0545550101", null, Kind.In, now, seconds = 65), Recent("035550101", null, Kind.Missed, now - 1000), Recent("0545550102", null, Kind.Out, now - 2000),
                Recent("0545550177", null, Kind.In, now - 3000), Recent("", null, Kind.In, now - 4000))
        }
        model = Model(app, model.directory, model.db, history, sims ?: DeviceSims(app))
        model.address.value = AddressState(cast)
        ui.setContent { Shell(false) { page -> if (shown && page == Page.Favorites) {
            if (start == Page.Calls) Recents(model) { a, p, n -> got += Triple(a, p?.key, n) }
            else People(model, start, Options()) { a, p, n -> got += Triple(a, p?.key, n) }
        } } }
    }
    private fun drag(node: SemanticsNodeInteraction, x: Float, y: Float = 0f, back: Boolean = false) {
        val dp = ui.density.density
        node.performTouchInput {
            down(center)
            for (i in 1..10) moveBy(Offset(x * dp / 10, y * dp / 10), 16)
            if (back) for (i in 1..10) moveBy(Offset(-x * dp / 10, -y * dp / 10), 16)
            up()
        }
        ui.waitForIdle()
    }
    private fun take() = got.toList().also { got.clear() }

    @Test fun contactsAndSearch() {
        show(Page.Contacts)
        visible("Alma")
        val alma = ui.onNodeWithText("Alma")
        drag(alma, 110f); assertEquals(listOf(Triple(Action.Call, "a", null)), take())
        drag(alma, -110f); assertEquals(listOf(Triple(Action.Chat, "a", null)), take())
        drag(ui.onNodeWithText("Ben"), -110f); assertEquals(listOf(Triple(Action.Sms, "b", null)), take())
        // Too short, taken back, and up or down: nothing.
        drag(alma, 60f); drag(alma, -60f); drag(alma, 130f, back = true); drag(alma, 20f, -200f); drag(alma, 70f, 75f)
        assertEquals(emptyList<Any>(), take())
        // The row stands in its place again and a tap still opens the person.
        ui.onNode(hasSetTextAction()).performTextInput("Be")
        ui.waitUntil(10000) { ui.onAllNodesWithText("Alma").fetchSemanticsNodes().isEmpty() }
        drag(ui.onNodeWithText("Ben"), 110f); assertEquals(listOf(Triple(Action.Call, "b", null)), take())
    }
    @Test fun recentCalls() {
        show(Page.Calls)
        visible("0545550177")
        val rows = ui.onAllNodesWithText("Alma")
        drag(rows[0], 110f); assertEquals(listOf(Triple(Action.Call, "a", "0545550101")), take())
        drag(rows[0], -110f); assertEquals(listOf(Triple(Action.Chat, "a", "0545550101")), take())
        // The call was with the landline. The chat goes to the number that has WhatsApp.
        drag(rows[1], -110f); assertEquals(listOf(Triple(Action.Chat, "a", null)), take())
        drag(rows[1], 110f); assertEquals(listOf(Triple(Action.Call, "a", "035550101")), take())
        drag(ui.onNodeWithText("Ben"), -110f); assertEquals(listOf(Triple(Action.Sms, "b", "0545550102")), take())
        val stranger = ui.onNodeWithText("0545550177", substring = true)
        drag(stranger, -110f); assertEquals(listOf(Triple(Action.Sms, null, "0545550177")), take())
        drag(stranger, 110f); assertEquals(listOf(Triple(Action.Call, null, "0545550177")), take())
        val labels = stranger.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf(app.getString(R.string.call), app.getString(R.string.sms)), labels.map { it.label })
        ui.runOnUiThread { labels[1].action() }
        assertEquals(listOf(Triple(Action.Sms, null, "0545550177")), take())
        // Nobody can call a hidden number back.
        drag(ui.onNodeWithText(app.getString(R.string.private_number)), 110f)
        assertEquals(emptyList<Any>(), take())
    }
    @Test fun callsUnderTheFavorites() {
        runBlocking { model.db.add(listOf("b")) }
        show(Page.Favorites)
        visible("0545550177")
        val row = ui.onAllNodesWithText("Alma")[0]
        drag(row, -110f); assertEquals(listOf(Triple(Action.Chat, "a", "0545550101")), take())
        drag(row, 110f); assertEquals(listOf(Triple(Action.Call, "a", "0545550101")), take())
        drag(row, 15f, -120f); assertEquals(emptyList<Any>(), take())
    }
    @Test fun keypadResults() {
        show(Page.Keypad)
        ui.onNodeWithText("2").performClick()
        visible("Alma")
        val alma = ui.onNodeWithText("Alma")
        drag(alma, 110f); assertEquals(listOf(Triple(Action.Call, "a", null)), take())
        drag(alma, -110f); assertEquals(listOf(Triple(Action.Chat, "a", null)), take())
    }
    @Test fun numbersOfAPerson() {
        show(Page.Contacts)
        visible("Alma")
        ui.onNodeWithText("Alma").performClick()
        visible("035550101")
        val home = ui.onNodeWithText("035550101", substring = true)
        drag(home, -110f); assertEquals(listOf(Triple(Action.Sms, "a", "035550101")), take())
        drag(home, 110f); assertEquals(listOf(Triple(Action.Call, "a", "035550101")), take())
        home.performClick(); assertEquals(listOf(Triple(Action.Call, "a", "035550101")), take())
        drag(ui.onNodeWithText("0545550101", substring = true), -110f); assertEquals(listOf(Triple(Action.Chat, "a", "0545550101")), take())
    }
    @Test fun theKeypadBringsTheLastNumberBackAndErasesAll() {
        show(Page.Keypad)
        val call = app.getString(R.string.call)
        // The only outgoing call in the log. The first press fills it in, the second one calls.
        ui.onNodeWithContentDescription(call).performClick()
        visible("0545550102")
        assertEquals(emptyList<Any>(), take())
        ui.onNode(hasContentDescription(call) and hasClickAction()).performClick()
        assertEquals(listOf(Triple(Action.Call, null, "0545550102")), take())
        ui.onNodeWithContentDescription(app.getString(R.string.erase)).performTouchInput { longClick() }
        ui.waitUntil(10000) { ui.onAllNodesWithText("0545550102", substring = true).fetchSemanticsNodes().isEmpty() }
    }
    private fun text(id: Int) = app.getString(id)
    private fun started() = Shadows.shadowOf(app).nextStartedActivity

    @Test fun aPictureInTheCallsOpensItsCard() {
        show(Page.Calls)
        visible("0545550177")
        ui.onAllNodesWithContentDescription(text(R.string.details) + " Alma")[0].performClick()
        visible(text(R.string.preferred))
        assertEquals("looking at someone calls nobody", emptyList<Any>(), take())
        ui.onNodeWithContentDescription(text(R.string.close)).performClick()
        ui.waitUntil(10000) { ui.onAllNodesWithText(text(R.string.preferred)).fetchSemanticsNodes().isEmpty() }
        // Nobody's number can be saved with the phone's own editor, or copied.
        val stranger = ui.onNode(hasContentDescription("0545550177", substring = true))
        stranger.performClick()
        ui.onNodeWithText(text(R.string.save_new)).performClick()
        started().run {
            assertEquals(android.content.Intent.ACTION_INSERT, action)
            assertEquals("0545550177", getStringExtra(android.provider.ContactsContract.Intents.Insert.PHONE))
        }
        stranger.performClick()
        ui.onNodeWithText(text(R.string.save_to)).performClick()
        assertEquals(android.content.Intent.ACTION_INSERT_OR_EDIT, started().action)
        stranger.performClick()
        ui.onNodeWithText(text(R.string.copy)).performClick()
        val clip = app.getSystemService(android.content.ClipboardManager::class.java).primaryClip!!
        assertEquals("0545550177", clip.getItemAt(0).text.toString())
        assertEquals(emptyList<Any>(), take())
    }
    @Test fun newContactsAreWrittenByThePhonesEditor() {
        show(Page.Contacts)
        visible("Alma")
        ui.onNodeWithText(text(R.string.contact_new)).performClick()
        assertEquals(android.content.Intent.ACTION_INSERT, started().action)
        ui.onNode(hasSetTextAction()).performTextInput("Zoe")
        visible(text(R.string.empty))
        ui.onAllNodesWithText(text(R.string.contact_new)).onLast().performClick()
        assertEquals("Zoe", started().getStringExtra(android.provider.ContactsContract.Intents.Insert.NAME))
    }
    @Test fun theKeypadOffersToSaveANumberNobodyHas() {
        show(Page.Keypad)
        "054555019".forEach { ui.onNodeWithText(it.toString()).performClick() }
        visible(text(R.string.save_number))
        ui.onNodeWithText(text(R.string.save_number)).performClick()
        visible(text(R.string.save_to))
    }
    @Test fun missedCallsAloneAndTheHistoryWithOnePerson() {
        show(Page.Calls)
        visible("0545550177")
        ui.onNodeWithText(text(R.string.missed_many)).performClick()
        ui.waitUntil(10000) { ui.onAllNodesWithText("0545550177", substring = true).fetchSemanticsNodes().isEmpty() }
        ui.onAllNodesWithText("Alma").assertCountEquals(1)
        ui.onNodeWithText(text(R.string.all)).performClick()
        visible("0545550177")
        // Both numbers of a person belong to one history, and a call has its length.
        ui.onAllNodesWithContentDescription(text(R.string.details) + " Alma")[0].performClick()
        visible(text(R.string.past))
        ui.onNodeWithText("01:05", substring = true).assertExists()
        ui.onNodeWithText(text(R.string.past_more)).assertDoesNotExist()
    }
    @Test fun aPersonKeepsTheChosenCard() {
        val two = listOf(Sim("a/.B|1", "Red"), Sim("a/.B|2", "Blue"))
        sims = object : Sims { override fun two() = true; override fun allowed() = true; override fun list() = two }
        show(Page.Contacts)
        visible("Alma")
        ui.onNodeWithText("Alma").performClick()
        visible(text(R.string.sim))
        ui.onNodeWithText(text(R.string.sim_same)).performClick()
        ui.onNode(hasText("Blue") and isSelectable()).performClick()
        ui.waitUntil(10000) { ui.waitForIdle(); runBlocking { app.simOf("a") } == "a/.B|2" }
        assertEquals("2", sims!!.handle("a/.B|2")!!.id)
        assertNull("a card that is gone is not used", sims!!.handle("a/.B|3"))
        assertNull(runBlocking { app.simOf("b") })
        // The contact got a new key, the choice goes along.
        runBlocking { app.followSims(setOf("new", "b")) { if (it == "a") "new" else null } }
        assertEquals("a/.B|2" to null, runBlocking { app.simOf("new") to app.simOf("a") })
    }
    @Test fun oneCardIsNeverMentioned() {
        show(Page.Contacts)
        visible("Alma")
        ui.onNodeWithText("Alma").performClick()
        visible("035550101")
        ui.onNodeWithText(text(R.string.sim)).assertDoesNotExist()
    }
    @Test fun holdingOneCallsTheVoicemail() {
        show(Page.Keypad)
        ui.onNodeWithText("1").performTouchInput { longClick() }
        assertEquals(listOf(Triple(Action.Call, null, VOICEMAIL)), take())
        val shadow = Shadows.shadowOf(app)
        Shadows.shadowOf(app.packageManager).setSystemFeature(android.content.pm.PackageManager.FEATURE_TELEPHONY, true)
        val offers = mutableListOf<Route>()
        // As in the app, from an activity. From elsewhere Android refuses to start another one.
        val here = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val request = Request(Action.Call, null, VOICEMAIL)
        assertTrue(AndroidDispatcher(here, Route.Start, "IL") { offers += it }.send(request))
        assertEquals("the phone asks first", listOf(Route.Permission), offers)
        assertNull(shadow.nextStartedActivity)
        shadow.grantPermissions(android.Manifest.permission.CALL_PHONE)
        assertTrue(AndroidDispatcher(here, Route.Start, "IL") { offers += it }.send(request))
        assertEquals("voicemail", shadow.nextStartedActivity.data!!.scheme)
    }
}

class WaitingTest {
    private fun missed(number: String, time: Long, fresh: Boolean = true) = Recent(number, null, Kind.Missed, time, fresh = fresh)

    @Test fun onlyWhatNobodySawIsWaiting() {
        val calls = listOf(missed("0545550101", 90), missed("+972545550101", 80), missed("0545550102", 70), missed("0545550103", 60, fresh = false), missed("0545550104", 40))
        assertEquals("one caller counts once, seen and old calls do not", 2, waiting(calls, 50))
        assertEquals(0, waiting(calls, 90))
        // Called back since.
        assertEquals(1, waiting(calls + Recent("0545550102", null, Kind.Out, 95), 50))
        assertEquals("two hidden callers are two", 2, waiting(listOf(missed("", 90), missed("", 80)), 50))
    }
}
