package flow

import androidx.compose.ui.geometry.*
import org.junit.Assert.*
import org.junit.Test

class GestureTest {
    @Test fun slowPhysicalPreviewTracksDistanceWithoutDispatch() {
        val g = GestureReducer(8f)
        g.start()
        var previous = 0f
        for (dp in listOf(12,20,24,32,48,55,56)) {
            g.move(0f,-dp.toFloat(),dp*25L)
            val frame = requireNotNull(g.reveal)
            assertEquals(Motion.Up, frame.direction)
            assertTrue(frame.progress > previous)
            assertEquals(dp >= 56, frame.armed)
            previous = frame.progress
        }
        assertEquals(1f, previous, 0f)
        g.move(0f,-36f,1700)
        assertTrue(g.reveal!!.progress < previous)
        assertFalse(g.reveal!!.armed)
        assertNull(g.release(1850))
        assertNull(g.reveal)
    }

    @Test fun tentativePreviewCannotBecomeCall() {
        val g = track(18)
        assertEquals(Motion.Right, g.reveal?.direction)
        assertNull(g.motion)
        g.move(0f,0f,600)
        assertNull(g.reveal)
        assertNull(g.release(700))
    }
    private fun track(x: Int = 0, y: Int = 0) = GestureReducer(8f).apply {
        start()
        move(x.toFloat(), y.toFloat(), 50)
    }
    @Test fun defaults() {
        val map = Options().mapping
        assertEquals(Action.Call, map[track().release(70)])
        assertEquals(Action.Call, map[track(56).release(70)])
        assertEquals(Action.Sms, map[track(-56).release(70)])
        assertEquals(Action.Chat, map[track(0,-56).release(70)])
        assertEquals(Action.Menu, map[track(0,56).release(70)])
        assertEquals(Action.Details, map[track().release(500)])
    }
    @Test fun custom() {
        for (a in Action.entries) assertEquals(a, Options(Motion.entries.associateWith { a }).mapping[track(-80).release(100)])
    }
    @Test fun cancellation() {
        assertNull(track(55).release(60))
        assertNull(track(10).release(600))
        assertNull(track(70,64).release(60))
        assertNull(track(70).apply { cancel() }.release(60))
        assertNull(track(70).apply { move(80f,0f,80,2) }.release(90))
        assertNull(GestureReducer(8f).apply { start(true) }.release(40))
        assertNull(GestureReducer(8f,false).apply { start(); move(0f,70f,50) }.release(60))
    }
    @Test fun lockAndRetreat() {
        assertNull(track(70).apply { move(40f,0f,90) }.release(100))
        val g = track().apply { move(0f,0f,500) }
        assertEquals(Motion.Hold, g.release(550))
        assertNull(g.release(560))
        assertNull(track().apply { move(0f,0f,500); move(80f,0f,600) }.release(700))
    }
    @Test fun directionChangesBeforeRelease() {
        val g = track(70)
        assertEquals(Phase.Armed, g.phase)
        // Swinging through the diagonal keeps the old preview but disarms it.
        g.move(52f,-50f,120)
        assertEquals(Motion.Right, g.reveal?.direction)
        assertFalse(g.reveal!!.armed)
        // Still inside the hysteresis wedge around the diagonal.
        g.move(50f,-58f,140)
        assertEquals(Motion.Right, g.reveal?.direction)
        assertFalse(g.reveal!!.armed)
        g.move(20f,-70f,180)
        assertEquals(Reveal(Motion.Up, 1f, true), g.reveal)
        assertEquals(Motion.Up, g.release(200))
        assertNull(track(70).apply { move(56f,-56f,120) }.release(140))
        // Crossing to the opposite side never keeps a stale preview.
        assertEquals(Motion.Left, track(70).apply { move(-60f,0f,120) }.release(140))
    }
    @Test fun returnToOriginCancelsAndTremblingStaysArmed() {
        val g = track(0,-60)
        g.move(0f,-52f,100)
        assertTrue(g.reveal!!.armed)
        g.move(0f,-49f,120)
        assertFalse(g.reveal!!.armed)
        g.move(0f,-53f,140)
        assertFalse(g.reveal!!.armed)
        g.move(0f,0f,900)
        assertNull(g.reveal)
        assertNull(g.release(950))
        // The same finger may go out again after a return.
        assertEquals(Motion.Down, track(0,-60).apply { move(0f,0f,100); move(0f,60f,200) }.release(220))
    }
    @Test fun disabledVerticalNeverPreviews() {
        val g = GestureReducer(8f,false).apply { start(); move(60f,0f,40); move(0f,-70f,80) }
        assertNull(g.reveal)
        assertNull(g.release(100))
    }
    @Test fun pictureAndPillStayOnScreen() {
        val area = Rect(8f, 40f, 376f, 800f)
        // Free in the middle, stopped at the edges, never pulled towards the center.
        assertEquals(Offset(192f, 344f), keepInside(Offset(192f, 344f), 48f, area))
        assertEquals(Offset(328f, 230f), keepInside(Offset(367f, 230f), 48f, area))
        assertEquals(Offset(56f, 230f), keepInside(Offset(17f, 230f), 48f, area))
        val pill = Size(110f, 38f)
        assertEquals(Offset(137f, 248f), pillCorner(Offset(192f, 344f), 48f, pill, 0f, 10f, area))
        assertEquals(266f, pillCorner(Offset(328f, 230f), 48f, pill, 28f, 10f, area).x, 0f)
        assertEquals(8f, pillCorner(Offset(56f, 230f), 48f, pill, -28f, 10f, area).x, 0f)
        assertEquals(148f, pillCorner(Offset(192f, 90f), 48f, pill, 0f, 10f, area).y, 0f)
    }
    @Test fun letterRail() {
        val letters = railLetters(true)
        assertEquals(22, letters.size)
        assertEquals(mapOf('א' to 0, 'ב' to 2, '#' to 3), railTargets(listOf("אבא","אמא","בני","Zoe","7"), letters))
        assertEquals(mapOf('A' to 0, '#' to 1), railTargets(listOf("alex","נועם"), railLetters(false)))
    }
    @Test fun once() {
        val sent = mutableListOf<Request>()
        val resolver = ActionResolver { sent.add(it) }
        val p = Person("k","",null,listOf(Line("123","")))
        val g = track(80)
        val req = Request(Action.Call,"k","123")
        repeat(2) { g.release(80)?.let { resolver.dispatch(req,p,1000) } }
        assertFalse(resolver.dispatch(req,p,1050))
        assertFalse(resolver.dispatch(req,p.copy(lines = emptyList()),2000))
        assertFalse(resolver.dispatch(req,null,3000))
        assertEquals(listOf(req),sent)
    }
    @Test fun links() {
        assertEquals("https://wa.me/972545556789",chatLink("0545556789","IL"))
        assertNull(chatLink("12#","IL"))
    }
}
