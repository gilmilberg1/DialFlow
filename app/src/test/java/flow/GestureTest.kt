package flow

import androidx.compose.ui.geometry.*
import org.junit.Assert.*
import org.junit.Test

class GestureTest {
    @Test fun slowPhysicalPreviewTracksDistanceWithoutDispatch() {
        val g = GestureReducer(8f)
        g.start()
        var previous = 0f
        for (dp in listOf(12,20,24,32,48,71,72)) {
            g.move(0f,-dp.toFloat(),dp*25L)
            val frame = requireNotNull(g.reveal)
            assertEquals(Motion.Up, frame.direction)
            assertTrue(frame.progress > previous)
            assertEquals(dp >= 72, frame.armed)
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
        assertEquals(Action.Call, map[track(72).release(70)])
        assertEquals(Action.Sms, map[track(-72).release(70)])
        assertEquals(Action.Chat, map[track(0,-72).release(70)])
        assertEquals(Action.Menu, map[track(0,72).release(70)])
        // A rest opens the ring. Letting go of it without a direction does nothing.
        assertNull(track().release(500))
    }
    @Test fun custom() {
        for (a in Action.entries) assertEquals(a, Options(Motion.entries.associateWith { a }).mapping[track(-80).release(100)])
    }
    @Test fun cancellation() {
        assertNull(track(71).release(60))
        assertNull(track(10).release(600))
        assertNull(track(80,74).release(60))
        assertNull(track(80).apply { cancel() }.release(60))
        assertNull(track(80).apply { move(90f,0f,80,2) }.release(90))
        assertNull(GestureReducer(8f).apply { start(true) }.release(40))
        assertNull(GestureReducer(8f,false).apply { start(); move(0f,80f,50) }.release(60))
    }
    @Test fun lockAndRetreat() {
        assertNull(track(80).apply { move(40f,0f,90) }.release(100))
        val g = track().apply { move(0f,0f,500) }
        assertEquals(Phase.Held, g.phase)
        // The same finger goes on from the open ring to an action.
        assertEquals(Motion.Right, g.apply { move(80f,0f,900) }.release(950))
        assertNull(g.release(960))
    }
    @Test fun threeStillSecondsLiftAndNothingRuns() {
        val g = track().apply { move(3f,2f,2990) }
        assertEquals(Phase.Held, g.phase)
        g.move(3f,2f,3000)
        assertEquals(Phase.Lifted, g.phase)
        g.move(0f,-200f,3400)
        assertEquals(Phase.Lifted, g.phase)
        assertNull(g.reveal)
        assertNull(g.release(3500))
        // Any deliberate movement before that is an ordinary drag, however long it lasts.
        val h = track().apply { move(0f,0f,1500); move(0f,-20f,1600); move(0f,0f,1700); move(0f,0f,5000) }
        assertEquals(Phase.Tracking, h.phase)
        assertNull(h.release(5100))
    }
    @Test fun shorterWayAtTheEdge() {
        // The middle column has room for the full pull, wherever the finger is on the picture.
        assertEquals(ARM_DP, reach(192f, 155f), 0f)
        // An outer column asks for a short one, and for less where the finger starts nearer to the glass.
        assertEquals(30f, reach(64f, 64f), 0f)
        assertEquals(19f, reach(64f, 25f), 0f)
        assertEquals(14f, reach(48f, 12f), 0f)
        for (full in listOf(14f, 19f, 30f)) GestureReducer(8f) { full }.run {
            start(); move(full - 1f, 0f, 60); assertFalse("before $full", reveal?.armed == true)
            move(full, 0f, 70); assertTrue("at $full", reveal!!.armed)
            move(full - 3f, 0f, 80); assertTrue("a trembling finger", reveal!!.armed)
            move(full - 5f, 0f, 90); assertFalse("taken back", reveal?.armed == true)
            assertNull(release(100))
        }
        val g = GestureReducer(8f) { if (it == Motion.Right) 40f else ARM_DP }.apply { start(); move(41f,0f,50) }
        assertTrue(g.reveal!!.armed)
        assertEquals(1f, g.reveal!!.progress, 0f)
        g.move(-41f,0f,90)
        assertFalse(g.reveal!!.armed)
    }
    @Test fun directionChangesBeforeRelease() {
        val g = track(80)
        assertEquals(Phase.Armed, g.phase)
        // Swinging through the diagonal keeps the old preview but disarms it.
        g.move(72f,-70f,120)
        assertEquals(Motion.Right, g.reveal?.direction)
        assertFalse(g.reveal!!.armed)
        // Still inside the hysteresis wedge around the diagonal.
        g.move(70f,-78f,140)
        assertEquals(Motion.Right, g.reveal?.direction)
        assertFalse(g.reveal!!.armed)
        g.move(20f,-90f,180)
        assertEquals(Reveal(Motion.Up, 1f, true), g.reveal)
        assertEquals(Motion.Up, g.release(200))
        assertNull(track(80).apply { move(76f,-76f,120) }.release(140))
        // Crossing to the opposite side never keeps a stale preview.
        assertEquals(Motion.Left, track(80).apply { move(-76f,0f,120) }.release(140))
    }
    @Test fun returnToOriginCancelsAndTremblingStaysArmed() {
        val g = track(0,-76)
        g.move(0f,-65f,100)
        assertTrue(g.reveal!!.armed)
        g.move(0f,-63f,120)
        assertFalse(g.reveal!!.armed)
        g.move(0f,-68f,140)
        assertFalse(g.reveal!!.armed)
        g.move(0f,0f,900)
        assertNull(g.reveal)
        assertNull(g.release(950))
        // The same finger may go out again after a return.
        assertEquals(Motion.Down, track(0,-76).apply { move(0f,0f,100); move(0f,76f,200) }.release(220))
    }
    @Test fun disabledVerticalNeverPreviews() {
        val g = GestureReducer(8f,false).apply { start(); move(60f,0f,40); move(0f,-70f,80) }
        assertNull(g.reveal)
        assertNull(g.release(100))
    }
    @Test fun ringKeepsItsShapeAndMovesOnlyWhatDoesNotFit() {
        val area = Rect(6f, 40f, 378f, 800f)
        val face = 39f
        // Middle of the page: everything where the concept has it.
        val middle = Offset(192f, 360f)
        assertEquals(Offset(192f, 262f), aim(Motion.Up, middle, face, area).pill)
        assertEquals(Offset(299f, 360f), aim(Motion.Right, middle, face, area).pill)
        assertEquals(Offset(85f, 360f), aim(Motion.Left, middle, face, area).pill)
        assertEquals(Offset(192f, 225f), aim(Motion.Up, middle, face, area).spot)
        for (x in listOf(64f, 192f, 320f)) for (y in listOf(200f, 336f, 470f, 610f)) {
            val origin = Offset(x, y)
            for (way in ways) {
                val a = aim(way, origin, face, area)
                val half = if (a.compact) 19f else if (way == Motion.Left || way == Motion.Right) 42f else 34f
                assertTrue("$way $origin $a", a.pill.x - half >= area.left && a.pill.x + half <= area.right && a.pill.y - 19f >= area.top && a.pill.y + 19f <= area.bottom)
                assertTrue("$way $origin $a", a.spot.x - face >= area.left && a.spot.x + face <= area.right)
                assertTrue("$way $origin $a", a.target.x - a.size >= area.left && a.target.x + a.size <= area.right)
                // No button and no target lies on the held picture.
                assertTrue("$way $origin $a", (a.pill - origin).getDistance() >= face + 19f)
                assertTrue("$way $origin $a", (a.target - origin).getDistance() >= face + 20f)
                // The picture never lands in another column on the far side.
                assertTrue((a.spot - origin).x * (if (way == Motion.Right) 1 else -1) >= 0f || way == Motion.Up || way == Motion.Down)
            }
        }
        assertTrue(aim(Motion.Right, Offset(320f, 336f), face, area).compact)
        assertFalse(aim(Motion.Left, Offset(320f, 336f), face, area).compact)
    }
    @Test fun bridgeIsWideWhenShortAndNeverAPipe() {
        // Concept image 2, measured on the outline of the tube: 44 dp across at the waist, for circles of 90 and 82 dp.
        assertEquals(22f, neck(134f, 45f, 41f), .6f)
        assertTrue(neck(98f, 45f, 41f) > neck(134f, 45f, 41f) + 5f)
        assertTrue(neck(400f, 45f, 41f) >= 20f)
    }
    @Test fun glassIsBrightOnItsWallAndClearInside() {
        assertEquals(1f, shine(0f), 0f)
        assertEquals(0f, shine(25f), 0f)
        // Stacking the strokes gives the same light again, with no visible step.
        val light = (0..40).map { half -> 1f - sheen.filter { it.first > half / 2f }.fold(1f) { clear, (_, a) -> clear * (1f - a) } }
        light.forEachIndexed { half, value -> assertEquals("at ${half / 2f} dp", shine(half / 2f), value, .06f) }
        assertTrue(light.zipWithNext().all { (near, far) -> far <= near })
        assertTrue(sheen.all { it.second in 0f..1f })
    }
    @Test fun labelStaysOnScreenAndAwayFromTheFinger() {
        val area = Rect(8f, 40f, 376f, 800f)
        assertEquals(Offset(56f, 230f), keepInside(Offset(17f, 230f), 48f, area))
        val size = Size(136f, 52f)
        assertEquals(Offset(124f, 227f), tipCorner(Offset(192f, 344f), 48f, size, 17f, area))
        assertEquals(240f, tipCorner(Offset(328f, 344f), 48f, size, 17f, area).x, 0f)
        assertEquals(8f, tipCorner(Offset(56f, 344f), 48f, size, 17f, area).x, 0f)
        // Only at the very top there is no room above the picture.
        assertEquals(155f, tipCorner(Offset(192f, 90f), 48f, size, 17f, area).y, 0f)
    }
    @Test fun whatsAppIsOfferedOnlyWhereItIs() {
        val lines = listOf(Line("054-555-0101", "Mobile"), Line("03-555-0101", "Home"))
        fun Chats.of(contact: Long) = mark(contact, lines).map { it.chat }
        val rows = mapOf(1L to setOf("545550101"), 2L to setOf("999999999"))
        assertEquals(listOf(true, false), Chats(true, rows).of(1))
        // Has it, but under a number that matches none of the lines: every line stays possible.
        assertEquals(listOf(true, true), Chats(true, rows).of(2))
        assertEquals(listOf(false, false), Chats(true, rows).of(3))
        assertEquals("nothing is known", listOf(true, true), Chats(true, emptyMap()).of(1))
        assertEquals("not installed", listOf(false, false), Chats(false, rows).of(1))
        val person = Person("k", "", null, Chats(true, rows).mark(1, lines))
        assertTrue(person.chats)
        // The preferred number for calls has no WhatsApp, so the chat goes to the one that has.
        assertEquals("054-555-0101", person.line(Action.Chat, "03-555-0101")?.raw)
        assertEquals("03-555-0101", person.line(Action.Call, "03-555-0101")?.raw)
        assertNull(person.line(Action.Call, null))
        val none = Person("n", "", null, Chats(true, rows).mark(3, lines))
        assertFalse(none.chats)
        assertNull(none.line(Action.Chat, null))
        assertEquals(Action.None, Options().mappingFor(none)[Motion.Up])
        assertEquals(Options().mapping, Options().mappingFor(person))
        assertEquals("545550101", tail("972545550101"))
    }
    @Test fun recentCallsFold() {
        val t = 1_800_000_000_000L
        fun call(n: String, kind: Kind, minutes: Int) = Recent(n, null, kind, t - minutes * 60_000L)
        val rows = fold(listOf(call("+972545550101", Kind.Missed, 0), call("0545550101", Kind.Out, 2), call("0545550102", Kind.In, 3),
            call("0545550101", Kind.In, 4), call("", Kind.In, 5), call("", Kind.In, 6)))
        assertEquals(listOf(2, 1, 1, 1, 1), rows.map { it.count })
        assertEquals(Kind.Missed, rows[0].kind)
        val book = directoryOf(listOf(Person("a", "אמא", null, listOf(Line("054-555-0101", "")))))
        assertEquals("a", book[tail("+972545550101")]?.first?.key)
        assertNull(book[tail("100")])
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
