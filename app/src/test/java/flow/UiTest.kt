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
    @Test fun remappedDragAndDisabledDirection() {
        show(true, Options(mapping = Options().mapping + mapOf(
            Motion.Up to Action.Sms, Motion.Right to Action.None
        )))
        visible("Test 1")
        val tile = ui.onNodeWithContentDescription("Test 1")
        val distance = with(ui.density) { 64.dp.toPx() }
        tile.performTouchInput { swipe(center, center + Offset(distance,0f), 240) }
        ui.waitForIdle()
        assertTrue(sent.isEmpty())
        tile.performTouchInput {
            down(center)
            moveTo(center - Offset(0f, distance / 2), 200)
            moveTo(center - Offset(0f, distance), 450)
        }
        ui.onNodeWithText("SMS").assertIsDisplayed()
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
        ui.onNodeWithText("Family").performClick()
        ui.waitUntil(10000) { ui.onAllNodesWithText("Test 2").fetchSemanticsNodes().isEmpty() }
        visible("Test 1")
        ui.onNodeWithContentDescription("Settings").performClick()
        visible("Columns")
        ui.onNodeWithText("5").performClick()
        assertTrue(sent.isEmpty())
    }
    @Test fun physicalGesturesAndScroll() {
        show(true)
        visible("Test 1")
        val tile = ui.onNodeWithContentDescription("Test 1")
        tile.assert(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
        val distance = with(ui.density) { 68.dp.toPx() }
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
