package flow

import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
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
    /**
     * Replays a finger on the glass: every column, every direction, starting on the inner, middle and outer part of the
     * picture, quickly and after a hold. The finger never leaves the screen. Exactly the right action comes out.
     */
    private fun everyWayInEveryColumn(width: Float) {
        val got = mutableListOf<Pair<Action, String>>()
        lateinit var stage: Stage
        ui.setContent {
            FlowTheme(false) {
                stage = rememberStage()
                CompositionLocalProvider(LocalStage provides stage) {
                    androidx.compose.foundation.layout.Box {
                        FavoritesGrid(people.take(9), Options(), false, androidx.compose.ui.Modifier, {}) { action, p -> got += action to p.key }
                        StageLayer(stage)
                    }
                }
            }
        }
        ui.waitForIdle()
        val dp = ui.density.density
        for (key in 4..6) {
            val tile = ui.onNodeWithContentDescription("Test $key")
            val box = tile.fetchSemanticsNode().boundsInRoot
            for (hold in listOf(false, true)) for (part in listOf(-.75f, 0f, .75f)) for ((way, action) in listOf(
                Offset(1f, 0f) to Action.Call, Offset(-1f, 0f) to Action.Sms, Offset(0f, -1f) to Action.Chat, Offset(0f, 1f) to Action.Menu)) {
                val from = box.center + Offset(part * box.width / 2, 0f)
                val room = when { way.x > 0 -> width * dp - from.x; way.x < 0 -> from.x; else -> 200 * dp }
                val far = minOf(80 * dp, room - 2 * dp)
                val case = "id$key at $part towards $way" + if (hold) " after a hold" else ""
                got.clear()
                tile.performTouchInput { down(from - box.topLeft) }
                if (hold) ui.mainClock.advanceTimeBy(700)
                for (step in 1..8) tile.performTouchInput { moveTo(from - box.topLeft + way * (far * step / 8), 16) }
                ui.mainClock.advanceTimeBy(400)
                // The scene stands where all four ways have room, and what will happen can be seen.
                assertEquals(case, width / 2, stage.session!!.origin.x / dp, 1f)
                assertTrue(case, stage.reveal!!.armed)
                assertTrue("$case: the target is on the screen", stage.face().x / dp in 40f..(width - 40f))
                tile.performTouchInput { up() }
                ui.waitForIdle()
                assertEquals(case, listOf(action to "id$key"), got)
                // The clock of the double tap guard and the way home.
                ui.mainClock.advanceTimeBy(1000)
                assertNull(case, stage.session)
                // A short tremble in the same direction does nothing.
                got.clear()
                tile.performTouchInput { down(from - box.topLeft); moveBy(way * (9 * dp), 60); moveBy(way * -(9 * dp), 60) }
                ui.mainClock.advanceTimeBy(500)
                tile.performTouchInput { up() }
                ui.waitForIdle()
                assertEquals("$case, only a tremble", emptyList<Any>(), got)
            }
        }
    }
    @Test @Config(sdk = [35], qualifiers = "iw-rIL-w360dp-h780dp") fun everyWayWorksAt360() = everyWayInEveryColumn(360f)
    @Test @Config(sdk = [35], qualifiers = "iw-rIL-w411dp-h890dp") fun everyWayWorksAt411() = everyWayInEveryColumn(411f)

    /** The owner: "the dip moves with the choice, and the chosen one becomes the place with the dip". */
    @Test @Config(sdk = [35], qualifiers = "iw-rIL-w360dp-h780dp") fun chosenTabRisesIntoTheDip() {
        val arc = Arc(360f, 12f, true)
        val page = mutableStateOf(Page.Favorites)
        ui.setContent { FlowTheme(false) { BottomBar(page.value, arc, null) { page.value = it } } }
        val rtl = RuntimeEnvironment.getApplication().resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL
        for (chosen in listOf(Page.Favorites, Page.Contacts, Page.Settings, Page.Calls, Page.Keypad, Page.Favorites)) {
            page.value = chosen
            ui.waitForIdle()
            fun place(p: Page) = if (rtl) tabs.lastIndex - p.ordinal else p.ordinal
            fun bounds(tag: String) = ui.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val dp = ui.density.density
            val dip = arc.dip(place(chosen).toFloat())
            assertEquals(60f, bounds("lens").width / dp, 1f)
            assertEquals("$chosen", dip.x, bounds("lens").center.x / dp, 1f)
            assertEquals("$chosen", dip.y, bounds("lens").center.y / dp, 1f)
            for (p in tabs) bounds("node-${p.name}").let { node ->
                assertEquals("$p while $chosen is chosen", if (p == chosen) 43f * .62f else 43f, node.width / dp, 1.5f)
                assertEquals(arc.nodes[place(p)], node.center.x / dp, 1f)
                assertTrue(node.center.y / dp > arc.edge(arc.nodes[place(p)]) + 15f)
            }
        }
    }
    @Test fun dipStaysOnTheScreen() {
        for (width in listOf(320f, 360f, 384f, 411f, 780f)) Arc(width, 12f, true).run {
            for (step in 0..40) dip(step / 10f).let { assertTrue("$width at $step", it.x - Arc.NOTCH > 3f && it.x + Arc.NOTCH < width - 3f) }
            assertEquals(1f, dip(3f).depth, 0f)
            assertTrue(dip(2.5f).depth in .8f..<.95f)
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
    private var shown by mutableStateOf(true)
    @After fun close() {
        // The page still reads its lists after a change. It leaves first, and what it started may finish, so that
        // nothing reads a closed database. The app itself never closes it.
        shown = false
        ui.mainClock.autoAdvance = true
        ui.waitForIdle()
        Thread.sleep(150)
        book.close()
    }

    private fun show(full: Boolean = false, options: Options = Options()) {
        if (full) runBlocking {
            model.db.add(people.map { it.key })
            model.db.join(Member("id1",1))
        }
        ui.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl,
                LocalDensity provides Density(LocalDensity.current.density, 1.25f)) {
                if (shown) Shell(true) { page ->
                    if (page == Page.Settings) PreferencesPanel(options,model)
                    else People(model,page,options) { action, _, _ -> sent.add(action) }
                }
            }
        }
    }
    /** Writing goes through the main thread, so waiting must not block it. */
    private fun reaches(wanted: (Options) -> Boolean) = ui.waitUntil(10000) { wanted(runBlocking { app.options.first() }) }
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
    @Test fun navigationPreferenceSurvivesReload() {
        show(true)
        visible("Test 1")
        ui.onNodeWithText("Settings").performClick()
        visible("Columns")
        ui.onNodeWithText("Liquid Glass").assertIsSelected()
        ui.onNodeWithText("Living Wave").performSemanticsAction(SemanticsActions.OnClick)
        reaches { it.wave }
        ui.onNodeWithText("Liquid Glass").performSemanticsAction(SemanticsActions.OnClick)
        reaches { !it.wave }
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
        ui.onNodeWithText("5").performSemanticsAction(SemanticsActions.OnClick)
        // By action and not by finger: scrolled into view may still mean under the bottom bar.
        // A pill opens the choice for its direction, with the present action marked.
        ui.onNodeWithContentDescription("Swipe up: WhatsApp").performSemanticsAction(SemanticsActions.OnClick)
        visible("Choose an action")
        ui.onNode(hasText("WhatsApp") and isSelectable()).assertIsSelected()
        ui.onNode(hasText("None") and isSelectable()).performScrollTo().performClick()
        ui.waitUntil(10000) { ui.onAllNodesWithText("Choose an action").fetchSemanticsNodes().isEmpty() }
        reaches { it.mapping[Motion.Up] == Action.None }
        assertTrue(sent.isEmpty())
    }
    @Test fun groupsAreEditedInTheirSheet() {
        show(true)
        visible("Test 1")
        ui.onNodeWithText("Settings").performClick()
        ui.onNodeWithContentDescription("Edit group Family").performSemanticsAction(SemanticsActions.OnClick)
        visible("Edit group")
        ui.onNodeWithContentDescription("Remove Test 1 from the group").performClick()
        ui.onNodeWithContentDescription("Add people to the group").performClick()
        ui.waitForIdle()
        ui.onNodeWithText("Test 2").performScrollTo().performClick()
        fun stored() = runBlocking { model.db.members().first().filter { it.groupId == 1L }.map { it.key } }
        assertEquals("nothing is written before the button", listOf("id1"), stored())
        ui.onNodeWithText("Save").performClick()
        ui.waitUntil(10000) { stored() == listOf("id2") }
        assertEquals("the name stays translatable", "@family", runBlocking { model.db.groups().first().first { it.id == 1L }.title })
        ui.waitUntil(10000) { ui.onAllNodesWithText("Edit group").fetchSemanticsNodes().isEmpty() }
        // Deleting asks first.
        ui.onNodeWithContentDescription("Delete group Family").performSemanticsAction(SemanticsActions.OnClick)
        visible("Delete the group Family?")
        assertEquals(3, runBlocking { model.db.groups().first().size })
        ui.onNodeWithText("Cancel").performClick()
        ui.waitUntil(10000) { ui.onAllNodesWithText("Cancel").fetchSemanticsNodes().isEmpty() }
        assertEquals(3, runBlocking { model.db.groups().first().size })
    }
    @Test fun dayDissolvesIntoNight() {
        val dark = mutableStateOf(false)
        var seen: Boolean? = null
        ui.setContent { Shell(dark.value) { seen = LocalLook.current.dark } }
        ui.waitForIdle()
        assertEquals(false, seen)
        dark.value = true
        ui.waitUntil(10000) { ui.waitForIdle(); seen == true }
        dark.value = false
        ui.waitUntil(10000) { ui.waitForIdle(); seen == false }
    }
    @Test fun numberIsAskedForInASheet() {
        val person = Person("k", "Synthetic", null, listOf(Line("054-555-0101", "Mobile"), Line("03-555-0101", "Home")))
        val got = mutableListOf<Line>()
        ui.setContent { FlowTheme(false) { NumberTray(person, person.lines, false, {}) { got.add(it) } } }
        visible("Choose a number")
        visible("Your choice is remembered. You can change it in the contact details.")
        ui.onNode(hasText("Home") and isSelectable()).performClick().performClick()
        ui.waitForIdle()
        assertEquals("one answer, once", listOf(person.lines[1]), got)
    }
    @Test fun stopsAndResetReachThePreferences() {
        show(true)
        visible("Test 1")
        ui.onNodeWithText("Settings").performClick()
        val size = ui.onNode(hasContentDescription("Photo size") and hasStateDescription("Medium"))
        size.performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }
        reaches { it.size == 2 }
        size.performTouchInput { swipe(center, centerLeft + Offset(12f, 0f), 200) }
        reaches { it.size == 0 }
        ui.onNodeWithContentDescription("Reset preferences").performClick()
        visible("Favorites will stay.")
        ui.onNodeWithText("Reset").performClick()
        reaches { it == Options() }
        assertEquals(30, runBlocking { model.db.stars().first().size })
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
        // Waiting for idle would run through the two seconds in which the line fills.
        ui.mainClock.autoAdvance = false
        tile.performTouchInput { down(center) }
        ui.mainClock.advanceTimeBy(800)
        ui.onNodeWithContentDescription("Keep holding to rearrange").assertDoesNotExist()
        ui.mainClock.advanceTimeBy(500)
        ui.onNodeWithContentDescription("Keep holding to rearrange").assertExists()
        ui.mainClock.advanceTimeBy(1900)
        ui.onNodeWithContentDescription("Keep holding to rearrange").assertDoesNotExist()
        ui.onNodeWithContentDescription("Arrange favorites").assertExists()
        ui.mainClock.autoAdvance = true
        val shift = Offset(-step, 0f)
        repeat(4) { tile.performTouchInput { moveBy(shift / 4f, 60) }; ui.mainClock.advanceTimeBy(80) }
        tile.performTouchInput { up() }
        ui.waitUntil(10000) { order() == listOf("id2", "id3", "id1", "id4") }
        assertTrue(sent.isEmpty())
    }
    @Test fun movingWhileTheHintShowsIsAnOrdinaryDrag() {
        show(true)
        visible("Test 1")
        val tile = ui.onNodeWithContentDescription("Test 1")
        val distance = with(ui.density) { 78.dp.toPx() }
        ui.mainClock.autoAdvance = false
        tile.performTouchInput { down(center) }
        ui.mainClock.advanceTimeBy(2000)
        ui.onNodeWithContentDescription("Keep holding to rearrange").assertExists()
        tile.performTouchInput { moveBy(Offset(0f, distance / 2), 100); moveBy(Offset(0f, distance / 2), 100) }
        ui.mainClock.advanceTimeBy(400)
        ui.onNodeWithContentDescription("Keep holding to rearrange").assertDoesNotExist()
        ui.onNodeWithContentDescription("Release for more actions").assertExists()
        ui.mainClock.autoAdvance = true
        // Long past the three seconds, a finger that moved never lifts the person.
        ui.mainClock.advanceTimeBy(3000)
        ui.onNodeWithContentDescription("Arrange favorites").assertDoesNotExist()
        tile.performTouchInput { moveBy(Offset(0f, -distance), 100); up() }
        ui.waitForIdle()
        assertTrue(sent.isEmpty())
        assertEquals(listOf("id1", "id2", "id3"), runBlocking { model.db.records().sortedBy { it.position }.map { it.key }.take(3) })
    }
    @Test fun carriedPersonTradesPlacesWithTheOneUnderIt() {
        show(true)
        visible("Test 1")
        fun order() = runBlocking { model.db.records().sortedBy { it.position }.map { it.key }.take(5) }
        fun at(name: String) = ui.onNodeWithContentDescription(name).fetchSemanticsNode().boundsInRoot.center
        val tile = ui.onNodeWithContentDescription("Test 1")
        val way = at("Test 5") - at("Test 1")
        tile.performTouchInput { down(center) }
        ui.mainClock.advanceTimeBy(3200)
        tile.performTouchInput { moveBy(way, 50) }
        ui.mainClock.advanceTimeBy(600)
        tile.performTouchInput { up() }
        // Only those two moved. Everyone between them stayed.
        ui.waitUntil(10000) { order() == listOf("id5", "id2", "id3", "id4", "id1") }
        assertTrue(sent.isEmpty())
    }
    @Test fun withoutWhatsAppTheUpwardDragDoesNothing() {
        model.address.value = AddressState(people.map { p -> if (p.key == "id1") p.copy(lines = p.lines.map { it.copy(chat = false) }) else p })
        show(true)
        visible("Test 1")
        val distance = with(ui.density) { 78.dp.toPx() }
        for ((name, expected) in listOf("Test 1" to emptyList(), "Test 2" to listOf(Action.Chat))) {
            val tile = ui.onNodeWithContentDescription(name)
            val labels = tile.fetchSemanticsNode().config[SemanticsActions.CustomActions].map { it.label }
            assertEquals(expected.isNotEmpty(), "WhatsApp" in labels)
            tile.performTouchInput { down(center); moveTo(center - Offset(0f, distance / 2), 200); moveTo(center - Offset(0f, distance), 450) }
            ui.mainClock.advanceTimeBy(300)
            tile.performTouchInput { up() }
            ui.waitForIdle()
            assertEquals(expected, sent)
        }
        ui.onNodeWithContentDescription("Test 1").performSemanticsAction(SemanticsActions.OnClick)
        visible("Remove favorite")
        ui.onNodeWithText("WhatsApp").assertDoesNotExist()
        ui.onNodeWithText("Call").assertExists()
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
    @Test fun newestCallsStandUnderTheFavorites() {
        val now = System.currentTimeMillis()
        val history = object : History {
            var open = false
            override fun allowed() = open
            override suspend fun load() = listOf(Recent("1232", null, Kind.Missed, now)) + (1..20).map { Recent("05455502${it + 10}", null, Kind.Out, now - it * 1000L) }
        }
        model = Model(app, model.directory, model.db, history)
        model.address.value = AddressState(people)
        runBlocking { model.db.add(people.take(4).map { it.key }) }
        val dialed = mutableListOf<Pair<String?, String?>>()
        val part = mutableStateOf(0)
        ui.setContent { Shell(false) { page -> if (shown) key(part.value) {
            if (page == Page.Calls) Text("the whole list") else People(model, page, Options()) { _, p, n -> dialed += p?.key to n }
        } } }
        visible("Test 1")
        // Without access there is one quiet line and no question by itself.
        visible("Show recent calls here")
        ui.onNodeWithText("All calls").assertDoesNotExist()
        history.open = true
        part.value++
        visible("Recent calls")
        ui.waitUntil(10000) { ui.onAllNodesWithText("Test 2").fetchSemanticsNodes().size == 2 }
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(4)
        // To the very end, with a finger that starts on a call.
        ui.onNode(hasScrollToIndexAction()).performTouchInput { swipe(Offset(60f, height * .6f), Offset(60f, 10f), 200) }
        ui.waitForIdle()
        ui.onAllNodesWithText("0545550", substring = true).assertCountEquals(NEWEST - 1)
        // The last row clears the bar, and a scroll calls nobody.
        val last = ui.onNodeWithText("0545550217", substring = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val node = ui.onNodeWithTag("node-Favorites", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val grid = ui.onNode(hasScrollToIndexAction()).fetchSemanticsNode()
        assertTrue("last $last, bar $node, grid ${grid.boundsInRoot}, ${grid.config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange].let { "${it.value()} of ${it.maxValue()}" }}",
            last.bottom < node.top)
        assertTrue(dialed.isEmpty())
        ui.onNodeWithText("0545550217", substring = true).performClick()
        assertEquals(listOf<Pair<String?, String?>>(null to "0545550217"), dialed)
        ui.onNodeWithText("All calls").performSemanticsAction(SemanticsActions.OnClick)
        visible("the whole list")
    }
    /** Found by the emulator walk of 0.4.3: a sheet was closed, and the next drag down opened nothing. */
    @Test fun aClosedSheetLeavesTheGesturesAlone() {
        runBlocking { model.db.add(people.take(12).map { it.key }) }
        val tray = mutableStateOf(false)
        ui.setContent { Shell(false) { page -> if (shown && page == Page.Favorites) {
            People(model, page, Options()) { action, _, _ -> sent.add(action); tray.value = true }
            if (tray.value) Tray("Question", { tray.value = false }) { leave -> Block("Cancel") { leave() } }
        } } }
        visible("Test 5")
        val tile = ui.onNodeWithContentDescription("Test 5")
        val distance = with(ui.density) { 90.dp.toPx() }
        tile.performTouchInput { swipe(center, center - Offset(0f, distance), 380) }
        visible("Question")
        assertEquals(listOf(Action.Chat), sent)
        ui.onNodeWithText("Cancel").performClick()
        ui.waitUntil(10000) { ui.onAllNodesWithText("Question").fetchSemanticsNodes().isEmpty() }
        tile.performTouchInput { swipe(center, center + Offset(0f, distance), 380) }
        visible("Remove favorite")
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
