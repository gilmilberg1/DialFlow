package flow

import org.junit.Assert.*
import org.junit.Test

class GestureTest {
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
        assertNull(track(25).apply { move(0f,70f,90) }.release(100))
        assertNull(track(70).apply { move(40f,0f,90) }.release(100))
        val g = track().apply { move(0f,0f,500) }
        assertEquals(Motion.Hold, g.release(550))
        assertNull(g.release(560))
        assertNull(track().apply { move(0f,0f,500); move(80f,0f,600) }.release(700))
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
