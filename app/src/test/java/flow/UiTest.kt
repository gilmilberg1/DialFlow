package flow

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

class T9Test {
    @Test fun mapping() {
        assertEquals("25423", t9("Alice"))
        assertEquals("222334445556667778889", t9("אבגדהזחטיכלמנסעפצקרשת"))
        assertEquals("56677", t9("ךםןףץ"))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w411dp-h890dp")
@LooperMode(LooperMode.Mode.PAUSED)
class UiTest {
    /** The owner: "the dip moves with the choice, and the chosen one becomes the place with the dip". */
    @Test @Config(sdk = [35], qualifiers = "iw-rIL-w360dp-h780dp") fun chosenTabRisesIntoTheDip() {
        val arc = Arc(360f, 12f, true)
        val page = mutableStateOf(Page.Favorites)
        ui.setContent { FlowTheme(false) { BottomBar(page.value, arc, null) { page.value = it } } }
        val rtl = RuntimeEnvironment.getApplication().resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL
        for (chosen in listOf(Page.Favorites, Page.Contacts, Page.Settings, Page.Calls, Page.Keypad, Page.Favorites)) {
            page.value = chosen
            ui.waitForIdle()
            for (p in tabs) {
                val node = ui.onNodeWithTag("node-${p.name}", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                val dp = ui.density.density
                assertEquals("$p while $chosen is chosen", if (p == chosen) 60f else 43f, node.width / dp, 1.5f)
                val dip = arc.dip((if (rtl) tabs.lastIndex - p.ordinal else p.ordinal).toFloat())
                assertEquals(dip.x, node.center.x / dp, 1f)
                if (p == chosen) assertEquals(dip.y, node.center.y / dp, 1f) else assertTrue(node.center.y / dp > dip.y + 15f)
            }
        }
    }
    @Test fun dipStaysOnTheScreen() {
        for (width in listOf(320f, 360f, 384f, 411f, 780f)) Arc(width, 12f, true).run {
            for (step in 0..40) dip(step / 10f).let { assertTrue("$width at $step", it.x - Arc.NOTCH > 3f && it.x + Arc.NOTCH < width - 3f) }
            assertEquals(1f, dip(3f).depth, 0f)
            assertTrue(dip(2.5f).depth in .6f..<.7f)
        }
    }
    @Test fun remappedDragAndDisabledDirection() {
        show(true, Options(mapping = Options().mapping + mapOf(
            Motion.Up to Action.Sms, Motion.Right to Action.None
        )))
        visible("Test 1")
        val tile = ui.onNodeWithContentDescription("Test 1")
        val distance = with(ui.density) { 78.dp.toPx() }
        tile.performTouchInput { swipe(center, center + Offset(distance,0f), 240) }
        ui.waitForIdle()
        assertTrue(sent.isEmpty())
        tile.performTouchInput {
            down(center)
            moveTo(center - Offset(0f, distance / 2), 200)
            moveTo(center - Offset(0f, distance), 450)
        }
        ui.onNodeWithContentDescription("Release for a message").assertExists()
        assertTrue(sent.isEmpty())
        tile.performTouchInput { up() }
        ui.waitForIdle()
        assertEquals(listOf(Action.Sms), sent)
    }
    @get:Rule val ui = createComposeRule()
    private val people = (1..30).map { Person("id$it", "Test $it", null, listOf(Line("123$it","Home"))) }
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var book: Book
    private lateinit var model: Model
    private val sent = mutableListOf<Action>()

    @Before fun prepare() {
        book = Book.open(app, "ui.db")
        model = Model(app, object : Directory {
            override suspend fun load(id: Long?) = people
            override suspend fun resolve(key: String) = people.find { it.key == key }
        }, book.library())
        model.address.value = AddressState(people)
    }
    @After fun close() { book.close() }

    private fun show(full: Boolean = false, options: Options = Options()) {
        if (full) runBlocking {
            model.db.add(people.map { it.key })
            model.db.join(Member("id1",1))
        }
        ui.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl,
                LocalDensity provides Density(LocalDensity.current.density, 1.25f)) {
                Shell(true) { page ->
                    if (page == Page.Settings) PreferencesPanel(Options(),model.db)
                    else People(model,page,options) { action, _, _ -> sent.add(action) }
                }
            }
        }
    }
    private fun visible(text: String) {
        ui.waitUntil(10000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText(text).assertIsDisplayed()
    }
    @Test fun addRemoveAndSearch() {
        show()
        visible("Add favorites")
        ui.onNodeWithText("Add favorites").performClick()
        visible("Test 1")
        ui.onNode(hasSetTextAction()).performTextInput("Test 2")
        ui.mainClock.advanceTimeBy(300)
        ui.waitUntil(10000) { ui.onAllNodesWithText("Test 1").fetchSemanticsNodes().isEmpty() }
        ui.waitUntil(10000) { ui.onAllNodes(hasText("Test 2") and hasSetTextAction().not()).fetchSemanticsNodes().size == 1 }
        ui.onNode(hasText("Test 2") and hasSetTextAction().not()).performClick()
        ui.onNodeWithText("Done (1)").performClick()
        ui.waitUntil(10000) { ui.onAllNodesWithContentDescription("Test 2").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("Test 2").performSemanticsAction(SemanticsActions.OnClick)
        visible("Remove favorite")
        ui.onNodeWithText("Remove favorite").performClick()
        visible("Add favorites")
        assertTrue(sent.isEmpty())
    }
    @Test fun groupsAndSettings() {
        show(true)
        visible("Test 1")
        ui.onNodeWithText("Edit").performClick()
        visible("Family")
        ui.onNodeWithText("Family").performClick()
        ui.waitUntil(10000) { ui.onAllNodesWithText("Test 2").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithText("Done").performClick()
        ui.waitUntil(10000) { ui.onAllNodesWithText("Family").fetchSemanticsNodes().size == 1 }
        visible("Test 1")
        ui.onNodeWithText("Settings").performClick()
        visible("Columns")
        ui.onNodeWithText("5").performClick()
        assertTrue(sent.isEmpty())
    }
    @Test fun holdOpensTheRingAndLongerHoldRearranges() {
        show(true)
        visible("Test 1")
        val tile = ui.onNodeWithContentDescription("Test 1")
        fun order() = runBlocking { model.db.records().sortedBy { it.position }.map { it.key }.take(4) }
        tile.performTouchInput { down(center) }
        ui.mainClock.advanceTimeBy(900)
        tile.performTouchInput { up() }
        ui.waitForIdle()
        assertTrue(sent.isEmpty())
        assertEquals(listOf("id1", "id2", "id3", "id4"), order())
        // Third place of the first row: two columns to the left in a right to left page.
        val step = ui.onNodeWithContentDescription("Test 1").fetchSemanticsNode().boundsInRoot.center.x -
            ui.onNodeWithContentDescription("Test 3").fetchSemanticsNode().boundsInRoot.center.x
        tile.performTouchInput { down(center) }
        ui.mainClock.advanceTimeBy(3200)
        ui.onNodeWithContentDescription("Arrange favorites").assertExists()
        val shift = Offset(-step, 0f)
        repeat(4) { tile.performTouchInput { moveBy(shift / 4f, 60) }; ui.mainClock.advanceTimeBy(80) }
        tile.performTouchInput { up() }
        ui.waitUntil(10000) { order() == listOf("id2", "id3", "id1", "id4") }
        assertTrue(sent.isEmpty())
    }
    @Test fun recentCallsAskFirstThenCallTheSameLine() {
        val history = object : History {
            var open = false
            override fun allowed() = open
            override suspend fun load() = listOf(Recent("1232", null, Kind.Missed, System.currentTimeMillis()), Recent("0545550199", null, Kind.Out, System.currentTimeMillis()))
        }
        model = Model(app, model.directory, model.db, history)
        model.address.value = AddressState(people)
        val dialed = mutableListOf<Pair<String?, String?>>()
        var shown by mutableStateOf(0)
        ui.setContent { Shell(false) { page -> if (page == Page.Favorites) key(shown) { Recents(model) { _, p, n -> dialed += p?.key to n } } } }
        visible("Allow access to the call log")
        assertTrue(dialed.isEmpty())
        history.open = true
        shown++
        visible("Test 2")
        ui.onNodeWithText("Test 2").performClick()
        ui.onNodeWithText("0545550199", substring = true).performClick()
        assertEquals(listOf("id2" to "1232", null to "0545550199"), dialed)
    }
    @Test fun physicalGesturesAndScroll() {
        show(true)
        visible("Test 1")
        val tile = ui.onNodeWithContentDescription("Test 1")
        tile.assert(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
        val distance = with(ui.density) { 80.dp.toPx() }
        tile.performTouchInput {
            down(0, center)
            down(1, center - Offset(distance * 1.8f, 0f))
            up(1)
            up(0)
        }
        ui.waitForIdle()
        assertTrue(sent.isEmpty())
        tile.performTouchInput { swipe(center, center + Offset(distance,0f), 180) }
        ui.waitForIdle()
        tile.performTouchInput { swipe(center, center - Offset(0f,distance), 180) }
        ui.waitForIdle()
        ui.onNodeWithText("Test 4").performTouchInput { swipe(center, center - Offset(0f,distance), 200) }
        ui.waitForIdle()
        assertEquals(listOf(Action.Call,Action.Chat), sent)
    }
}
