package flow

import androidx.compose.foundation.layout.fillMaxWidth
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
    @Test fun theRowIsStuckToTheFinger() {
        for (way in listOf(1f, -1f)) {
            val pull = RowPull(8f)
            pull.move(way * 6, 0f); assertEquals(0f, pull.shift)
            // One to one from the first step to far beyond the armed point, and also through the middle and back.
            for (x in listOf(9f, 30f, 60f, 83f, 84f, 85f, 140f, 260f, 40f, 0f, -50f)) {
                pull.move(way * x, 0f)
                assertEquals(way * (x - 8), pull.shift, .001f)
            }
        }
    }
    @Test fun colorAndShapeGrowWithoutAStep() {
        for (way in listOf(1, -1)) {
            var color = 0f
            var shape = 0f
            for (step in 0..240) {
                val at = way * step / 2f
                tint(at).let { assertTrue("color at $at", it >= color && it - color < .02f); color = it }
                swell(at).let { assertTrue("shape at $at", it >= shape && it - shape < .02f); shape = it }
            }
            assertEquals("the whole bubble, long before the armed point", 1f, swell(way * 44f))
            assertTrue(tint(way * (ROW_ARM_DP - 8)) > 1f)
        }
        assertEquals("a capsule at rest", 0f, swell(0f))
        assertEquals(0f, tint(0f))
    }
    @Test fun theDropOfTheCallsBarStretchesAndArrives() {
        assertEquals(0f to 0f, drop(0f))
        assertEquals(1f to 1f, drop(1f))
        var longest = 0f
        var last = drop(0f)
        for (step in 1..100) drop(step / 100f).let { (tail, head) ->
            assertTrue(head >= tail && tail >= last.first && head >= last.second)
            assertTrue("no jump", head - last.second < .04f && tail - last.first < .04f)
            longest = maxOf(longest, head - tail); last = tail to head
        }
        assertTrue("$longest", longest > .4f)
        // One soft line through both heights, and exactly the higher one where they are far apart.
        assertEquals(20f, melt(20f, 5f, 10f))
        assertTrue(melt(10f, 10f, 10f) in 10.1f..13f)
    }
    @Test fun aFlickIsEnoughAndABackwardOneTakesItBack() {
        fun after(vararg path: Pair<Float, Float>, speed: Float) = pull(*path).release(speed)
        assertEquals(Motion.Right, after(20f to 1f, 40f to 2f, speed = 1500f))
        assertEquals(Motion.Left, after(-20f to 1f, -40f to 2f, speed = -1500f))
        assertNull("slow and short", after(40f to 2f, speed = 500f))
        assertNull("hardly any way", after(20f to 0f, speed = 3000f))
        assertNull("slanted", after(20f to 10f, 40f to 26f, speed = 3000f))
        assertNull("a scroll", after(4f to 12f, 90f to 30f, speed = 3000f))
        assertNull("other way", after(40f to 0f, speed = -1500f))
        assertEquals(Motion.Right, after(100f to 0f, speed = 0f))
        assertNull("far enough, but thrown back", after(100f to 0f, speed = -900f))
    }
    @Test fun aRowCaughtOnItsWayHomeGoesOnFromThere() {
        val pull = RowPull(8f, 50f)
        assertEquals(50f, pull.shift)
        pull.move(9f, 0f); assertEquals(51f, pull.shift)
        pull.move(40f, 0f); assertEquals(Motion.Right, pull.armed)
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

    private fun show(start: Page, calls: List<Recent>? = null) {
        val history = object : History {
            override fun allowed() = true
            override suspend fun load() = calls ?: listOf(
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
    @Test fun theRowOnTheGlassFollowsEveryStep() {
        show(Page.Contacts)
        visible("Alma")
        val dp = ui.density.density
        val alma = ui.onNodeWithText("Alma")
        fun name() = ui.onNodeWithText("Alma", useUnmergedTree = true).fetchSemanticsNode().positionInRoot.x
        val home = name()
        for (way in listOf(1, -1)) {
            alma.performTouchInput { down(center) }
            var slop = 0f
            for (step in 1..30) {
                alma.performTouchInput { moveBy(Offset(way * 3 * dp, 0f), 16) }
                ui.waitForIdle()
                val gone = name() - home
                if (gone == 0f) continue
                if (slop == 0f) slop = way * 3 * dp * step - gone
                assertEquals("step $step", way * 3 * dp * step - slop, gone, 1f)
            }
            assertTrue("$slop", kotlin.math.abs(slop) < 20 * dp)
            // Taken back slowly, so nothing is chosen.
            for (step in 1..30) alma.performTouchInput { moveBy(Offset(way * -3 * dp, 0f), 16) }
            alma.performTouchInput { up() }
            ui.waitForIdle()
            assertEquals(home, name(), .5f)
        }
        assertEquals(emptyList<Any>(), take())
        // Short and quick.
        alma.performTouchInput { down(center); repeat(5) { moveBy(Offset(10 * dp, 0f), 6) }; up() }
        ui.waitForIdle()
        assertEquals(listOf(Triple(Action.Call, "a", null)), take())
        assertEquals("the row came back", home, name(), .5f)
    }
    @Test fun aPullComposesNothing() {
        var made = 0
        ui.setContent { FlowTheme(false) {
            val pull = remember { swipe(true) { got += Triple(it, null, null) } }
            Pulled(pull) { travel ->
            SideEffect { made++ }
            androidx.compose.material3.Text("Row", travel.moves.then(travel.body).then(travel.text).fillMaxWidth())
        } } }
        ui.waitForIdle()
        val before = made
        drag(ui.onNodeWithText("Row"), 110f)
        drag(ui.onNodeWithText("Row"), -110f)
        assertEquals(listOf(Action.Call, Action.Chat), take().map { it.first })
        assertEquals(before, made)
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
        // Nobody's number can be saved in DialFlow itself, or copied.
        val stranger = ui.onNode(hasContentDescription("0545550177", substring = true))
        stranger.performClick()
        ui.onNodeWithText(text(R.string.save_new)).performClick()
        ui.onNode(hasSetTextAction() and hasText("0545550177")).assertExists()
        // The number is a change already, so leaving asks.
        repeat(2) { ui.onNodeWithContentDescription(text(R.string.close)).performClick() }
        ui.onNodeWithText(text(R.string.save_to)).performClick()
        visible(text(R.string.add_to_whom))
        ui.onNodeWithContentDescription(text(R.string.close)).performClick()
        assertNull("nothing leaves the app", started())
        ui.onNodeWithText(text(R.string.copy)).performClick()
        val clip = app.getSystemService(android.content.ClipboardManager::class.java).primaryClip!!
        assertEquals("0545550177", clip.getItemAt(0).text.toString())
        assertEquals(emptyList<Any>(), take())
    }
    @Test fun newContactsAreWrittenHere() {
        show(Page.Contacts)
        visible("Alma")
        ui.onNodeWithText(text(R.string.contact_new)).performClick()
        ui.waitUntil(10000) { ui.onAllNodesWithContentDescription(text(R.string.field_given)).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription(text(R.string.close)).performClick()
        ui.onNode(hasSetTextAction()).performTextInput("Zoe")
        visible(text(R.string.empty))
        ui.onAllNodesWithText(text(R.string.contact_new)).onLast().performClick()
        ui.onNode(hasSetTextAction() and hasContentDescription(text(R.string.field_given)) and hasText("Zoe")).assertExists()
        assertNull("nothing leaves the app", started())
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
    @Test fun theDropFollowsAFingerAndTheListWithIt() {
        show(Page.Calls)
        visible("0545550177")
        val dp = ui.density.density
        val lost = ui.onNodeWithText(text(R.string.missed_many))
        val every = ui.onNodeWithText(text(R.string.all))
        every.assertIsSelected()
        // The page reads from the right, so missed lies on the left.
        every.performTouchInput { down(center); repeat(12) { moveBy(Offset(-10 * dp, 0f), 30) }; advanceEventTime(200); up() }
        ui.waitUntil(10000) { ui.onAllNodesWithText("0545550177", substring = true).fetchSemanticsNodes().isEmpty() }
        lost.assertIsSelected()
        // Less than half way back it returns to where it was.
        lost.performTouchInput { down(center); repeat(5) { moveBy(Offset(10 * dp, 0f), 60) }; advanceEventTime(200); up() }
        ui.waitForIdle()
        lost.assertIsSelected()
        lost.performTouchInput { down(center); repeat(12) { moveBy(Offset(10 * dp, 0f), 30) }; advanceEventTime(200); up() }
        visible("0545550177")
        every.assertIsSelected()
        assertEquals("no row was pulled", emptyList<Any>(), take())
    }
    @Test fun nobodyMissedIsAPageOfItsOwn() {
        show(Page.Calls, listOf(Recent("0545550101", null, Kind.In, now, seconds = 65)))
        visible("Alma")
        ui.onNodeWithText(text(R.string.missed_many)).performClick()
        visible(text(R.string.all_answered))
        ui.onNodeWithText("Alma").assertDoesNotExist()
        ui.onNodeWithText(text(R.string.all)).performClick()
        visible("Alma")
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
