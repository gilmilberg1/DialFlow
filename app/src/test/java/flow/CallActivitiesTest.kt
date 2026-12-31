package flow

import android.widget.*
import androidx.core.view.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer

/** Both screens of a call have to open. The plain one is what is left after a crash, so nothing in it may fail. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35], qualifiers = "iw-rIL-w384dp-h832dp-mdpi")
class CallActivitiesTest {
    private val log = mutableListOf<String>()
    private val hand = object : Hand {
        override fun answer(id: String) { log += "answer $id" }
        override fun endAndAnswer(id: String) {}
        override fun decline(id: String, text: String?) { log += "decline $id" }
        override fun hangUp(id: String) { log += "hangUp $id" }
        override fun hold(id: String, on: Boolean) { log += "hold $on" }
        override fun swap() {}
        override fun merge() {}
        override fun mute(on: Boolean) {}
        override fun route(way: Way) { log += "route ${way.kind}" }
        override fun tone(key: Char) {}
        override fun toneOff() {}
        override fun digits(id: String, send: Boolean) {}
        override fun choose(id: String, sim: String?) {}
        override fun sims(id: String) = emptyList<Sim>()
    }
    private val app get() = RuntimeEnvironment.getApplication()
    private val rings = Board(listOf(Leg("1", LegState.Ringing, "054-555-0101", incoming = true)), Sound(listOf(Way("1", WayKind.Ear), Way("2", WayKind.Speaker)), "1"))
    // The waves of the full screen never come to rest. Pictures only come here when the clock is moved, or a test would wait forever.
    @Before fun start() { ShadowChoreographer.setPaused(true); Desk.hand = hand; Desk.board.value = rings }
    @After fun end() { ShadowChoreographer.setPaused(false); Desk.open.value = false; Desk.hand = null; Desk.board.value = Board() }

    @Test fun notificationTracksWindowVisibilityAndHome() {
        val service: android.app.Service = Robolectric.buildService(CallService::class.java).get()
        val notice = CallNotice(service)
        val bubble = Bubble()
        val owner = Any()
        fun checkPost(channel: String, window: Boolean) {
            notice.show(rings, bubble)
            val posted = shadowOf(service).lastForegroundNotification
            assertEquals(channel, posted.channelId)
            assertEquals(window, posted.fullScreenIntent != null)
            assertNotNull(posted.contentIntent)
            assertTrue(posted.actions.size >= 2)
        }
        try {
            bubble.rang(false, false)
            checkPost("ongoing", false)
            bubble.late()
            checkPost("incoming", true)
            Desk.stands(owner)
            checkPost("ongoing", false)
            bubble.opened()
            Desk.leaves(owner)
            bubble.left(true)
            checkPost("incoming", false)
            bubble.left(false)
            checkPost("ongoing", false)
        } finally {
            Desk.leaves(owner)
            notice.clear()
        }
    }

    @Test fun thePlainScreenAnswersAndHangsUp() {
        val screen = Robolectric.buildActivity(PlainCallActivity::class.java).setup().get()
        fun button(text: Int): Button = screen.window.decorView.let { it as android.view.ViewGroup }.descendants.filterIsInstance<Button>().first { it.isVisible && it.text == app.getString(text) }
        button(R.string.answer).performClick()
        Desk.board.value = rings.copy(legs = rings.legs.map { it.copy(state = LegState.Active, since = 1000) }); shadowOf(android.os.Looper.getMainLooper()).idle()
        button(R.string.speaker).performClick(); button(R.string.hang_up).performClick()
        assertEquals(listOf("answer 1", "route Speaker", "hangUp 1"), log)
        Desk.board.value = Board(); shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(screen.isFinishing)
    }

    @Test fun theNotificationsAnswerComesBeforeAnyDrawing() {
        for (screen in listOf(PlainCallActivity::class.java, CallActivity::class.java)) {
            log.clear(); Desk.board.value = rings
            val intent = android.content.Intent(app, screen).setAction(CallNotice.ANSWER).putExtra(CallNotice.ID, "1")
            Robolectric.buildActivity(screen, intent).create()
            assertEquals(screen.simpleName, listOf("answer 1"), log)
        }
    }

    @Test fun theFullScreenOpens() {
        val screen = Robolectric.buildActivity(CallActivity::class.java).setup().get()
        assertFalse(screen.isFinishing); assertTrue(Desk.open.value)
    }

    @Test fun aScreenThatClosesDoesNotHideTheNextOne() {
        val old = Any(); val new = Any()
        Desk.stands(old); Desk.stands(new); Desk.leaves(old)
        assertTrue("the old one goes after the new one has come", Desk.open.value)
        Desk.leaves(new); assertFalse(Desk.open.value)
    }

    @Test fun withoutACallNoScreenStays() {
        Desk.board.value = Board()
        assertTrue(Robolectric.buildActivity(PlainCallActivity::class.java).setup().get().isFinishing)
        assertTrue(Robolectric.buildActivity(CallActivity::class.java).setup().get().isFinishing)
    }
}
