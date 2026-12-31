package flow

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

/** The owner: "I want to drag the screens with drag gestures and not only through the bar". */
@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = [35], qualifiers = "iw-rIL-w384dp-h832dp-mdpi")
class StripTest {
    @get:Rule val ui = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private var here: Page? = null
    private val log = mutableListOf<String>()
    private val scroll = ScrollState(0)

    /** Every screen has a free top, a row with the pull of the lists, a face and a long scrolling part. */
    private fun show(wave: Boolean = false) = ui.setContent {
        Shell(false, wave = wave) { page ->
            val now = LocalHere.current
            SideEffect { if (now) here = page }
            Column(Modifier.fillMaxSize().then(if (page == Page.Favorites) Modifier.verticalScroll(scroll) else Modifier)) {
                Text("at ${page.name}", Modifier.height(120.dp))
                Box(Modifier.testTag("row").fillMaxWidth().height(60.dp).pulls(remember { Slide() }, swipe(true) { log += "row $it" }))
                Box(Modifier.testTag("face").size(80.dp).keeps(whole = true))
                Box(Modifier.testTag("key").size(80.dp).firm().clickable { log += "key" })
                Spacer(Modifier.height(2000.dp))
            }
        }
    }
    private fun lens() = ui.onNodeWithTag("lens", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center.x
    /** From the free part of the screen, in dp. Right is positive. */
    private fun pull(x: Float, y: Float = 0f, ms: Long = 40, from: Offset = Offset(190f, 90f), up: Boolean = true) = ui.onRoot().performTouchInput {
        down(from)
        for (i in 1..10) moveBy(Offset(x / 10, y / 10), ms)
        if (up) { advanceEventTime(120); moveBy(Offset.Zero); up() }
    }
    private fun settled(page: Page) { ui.waitForIdle(); assertEquals(page, here); ui.onNodeWithText("at ${page.name}").assertIsDisplayed() }

    @Test fun waveFollowsTheSameRtlPages() {
        show(wave = true)
        settled(Page.Favorites)
        val center = lens()
        pull(120f); settled(Page.Favorites)
        assertEquals(center, lens(), 1f)
        pull(-260f); settled(Page.Calls)
        assertTrue(lens() > center)
        ui.onNodeWithTag("node-Settings", useUnmergedTree = true).performTouchInput { click() }
        settled(Page.Settings)
    }
    @Test fun everyScreenGivesWayToItsNeighbours() {
        show()
        settled(Page.Favorites)
        // Hebrew: the finger goes right and the screen on the left comes in.
        for (page in listOf(Page.Keypad, Page.Settings, Page.Settings)) { pull(260f); settled(page) }
        for (page in listOf(Page.Keypad, Page.Favorites, Page.Calls, Page.Contacts, Page.Contacts)) { pull(-260f); settled(page) }
        for (page in listOf(Page.Calls, Page.Favorites)) { pull(260f); settled(page) }
        assertEquals(emptyList<String>(), log)
    }
    @Test fun shortOrTakenBackStaysAndAFlickGoesOn() {
        show()
        settled(Page.Favorites)
        pull(120f); settled(Page.Favorites)
        ui.onRoot().performTouchInput { down(Offset(190f, 90f)); repeat(10) { moveBy(Offset(25f, 0f)) }; repeat(10) { moveBy(Offset(-24f, 0f)) }; advanceEventTime(200); moveBy(Offset.Zero); up() }
        settled(Page.Favorites)
        ui.onRoot().performTouchInput { down(Offset(190f, 90f)); repeat(6) { moveBy(Offset(16f, 0f), 12) }; up() }
        settled(Page.Keypad)
    }
    /** A phone that draws slowly hands over a whole swipe in two or three pieces. None of them may be lost. */
    @Test fun aSwipeInFewPiecesCountsInFull() {
        show()
        settled(Page.Favorites)
        ui.onRoot().performTouchInput { down(Offset(100f, 90f)); moveBy(Offset(110f, 0f), 300); updatePointerBy(0, Offset(110f, 0f)); advanceEventTime(300); up() }
        settled(Page.Keypad)
    }
    @Test fun theDipTravelsWithTheFinger() {
        show()
        settled(Page.Favorites)
        val rest = lens()
        ui.onRoot().performTouchInput { down(Offset(100f, 90f)); moveBy(Offset(24f, 0f)) }
        ui.waitForIdle()
        val from = lens()
        var last = from
        repeat(4) {
            ui.onRoot().performTouchInput { moveBy(Offset(40f, 0f)) }
            ui.waitForIdle()
            assertTrue("${lens()} after $last", lens() < last - 4f)
            last = lens()
            assertEquals("chosen only when it lets go", Page.Favorites, here)
        }
        val slot = Arc(384f, 12f, true).run { nodes[1] - nodes[0] }
        assertEquals(slot * 160f / 384f, from - last, 1.5f)
        ui.onRoot().performTouchInput { cancel() }
        settled(Page.Favorites)
        assertEquals(rest, lens(), 1f)
    }
    @Test fun rowsFacesAndScrollingKeepTheScreen() {
        show()
        settled(Page.Favorites)
        ui.onNodeWithTag("row").performTouchInput { down(center); repeat(12) { moveBy(Offset(16f, 0f)) }; up() }
        settled(Page.Favorites)
        assertEquals(1, log.size); log.clear()
        ui.onNodeWithTag("face").performTouchInput { down(center); repeat(12) { moveBy(Offset(20f, 0f)) }; up() }
        settled(Page.Favorites)
        pull(60f, -400f, from = Offset(190f, 700f)); ui.waitForIdle()
        assertEquals(Page.Favorites, here)
        assertTrue("${scroll.value}", scroll.value > 200)
        assertEquals(emptyList<String>(), log)
    }
    /** Found by the emulator walk: a drag right under the title hit a face that had scrolled out of sight there, and called. */
    @Test fun whatHasScrolledUnderTheTitleIsNotHit() {
        ui.setContent {
            Shell(false) { page ->
                val now = LocalHere.current
                SideEffect { if (now) here = page }
                Column(Modifier.fillMaxSize()) {
                    Text("at ${page.name}", Modifier.height(120.dp))
                    Box(Modifier.fillMaxSize()) {
                        Column(Modifier.fillMaxSize().fadesUnder()) {
                            Box(Modifier.testTag("face-${page.name}").fillMaxWidth().height(90.dp).keeps(whole = true).clickable { log += "face" })
                            Box(Modifier.fillMaxWidth().height(60.dp).pulls(remember { Slide() }, swipe(true) { log += "row $it" }))
                        }
                        Veil()
                    }
                }
            }
        }
        settled(Page.Favorites)
        val top = ui.onNodeWithTag("face-Favorites").fetchSemanticsNode().boundsInRoot.top
        pull(260f, from = Offset(60f, top + 5f)); settled(Page.Keypad)
        pull(-260f, from = Offset(320f, top + 5f)); settled(Page.Favorites)
        assertEquals(emptyList<String>(), log)
        // Further down it is a face like any other and keeps the screen. This finger never leaves the wide box, so it taps it.
        pull(260f, from = Offset(60f, top + 40f)); settled(Page.Favorites)
        log.clear()
        ui.onRoot().performTouchInput { click(Offset(60f, top + 5f)) }; ui.waitForIdle()
        assertEquals(emptyList<String>(), log)
        ui.onRoot().performTouchInput { click(Offset(60f, top + 40f)) }; ui.waitForIdle()
        assertEquals(listOf("face"), log)
    }
    @Test fun twoFingersMoveAFullListWithoutChoosing() {
        show()
        settled(Page.Favorites)
        ui.onNodeWithTag("row").performTouchInput {
            down(0, center); down(1, center + Offset(60f, 0f))
            repeat(12) { updatePointerBy(0, Offset(20f, 0f)); updatePointerBy(1, Offset(20f, 0f)); move() }
            up(0); up(1)
        }
        settled(Page.Keypad)
        ui.onNodeWithTag("face").performTouchInput {
            down(0, center); down(1, center + Offset(20f, 0f))
            repeat(12) { updatePointerBy(0, Offset(20f, 0f)); updatePointerBy(1, Offset(20f, 0f)); move() }
            up(0); up(1)
        }
        settled(Page.Keypad)
        assertEquals(emptyList<String>(), log)
    }
    @Test fun aSlipOnAKeyStillCounts() {
        show()
        settled(Page.Favorites)
        ui.onNodeWithTag("key").performTouchInput { down(center); moveBy(Offset(22f, 0f)); up() }
        settled(Page.Favorites)
        assertEquals(listOf("key"), log)
    }
    @Test fun theDipCanBeTakenAlongTheBar() {
        show()
        settled(Page.Favorites)
        val arc = Arc(384f, 12f, true)
        val high = ui.onNodeWithTag("lens", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center.y
        ui.onRoot().performTouchInput { down(Offset(arc.nodes[2], high)); for (i in 1..20) moveTo(Offset(arc.nodes[2] + (arc.nodes[4] - arc.nodes[2]) * i / 20, high)); up() }
        settled(Page.Contacts)
        ui.onNodeWithTag("node-Settings", useUnmergedTree = true).performTouchInput { click() }
        settled(Page.Settings)
    }
    @Test fun backLeadsToTheFavorites() {
        show()
        pull(-260f); settled(Page.Calls)
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        settled(Page.Favorites)
    }
}
