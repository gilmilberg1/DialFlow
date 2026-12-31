package flow

import org.junit.Assert.*
import org.junit.Test

class CallStateTest {
    private fun leg(id: String, state: LegState, incoming: Boolean = true, since: Long = 0, can: Set<Can> = emptySet()) = Leg(id, state, "05455501$id", incoming = incoming, since = since, can = can)
    private fun board(vararg legs: Leg) = legs.fold(Board()) { b, l -> b.put(l) }

    @Test fun everyStateHasItsScene() {
        val wanted = mapOf(LegState.Choosing to Scene.Choosing, LegState.Dialing to Scene.Dialing, LegState.Ringing to Scene.Incoming, LegState.Active to Scene.Talking,
            LegState.Held to Scene.Holding, LegState.Ending to Scene.Ended, LegState.Ended to Scene.Ended)
        assertEquals(LegState.entries.toSet(), wanted.keys)
        wanted.forEach { (state, scene) -> assertEquals(state.name, scene, Board(listOf(leg("1", state))).scene) }
        assertEquals(Scene.Empty, Board().scene)
    }

    @Test fun whoeverRingsComesFirstWhateverElseGoesOn() {
        for (state in LegState.entries) for (order in 0..1) {
            val legs = listOf(leg("1", state), leg("2", LegState.Ringing)).let { if (order == 0) it else it.reversed() }
            val b = Board(legs)
            assertEquals("$state", Scene.Incoming, b.scene)
            assertTrue(b.rings)
            assertFalse("the screen may not go dark while someone calls", b.dark)
        }
    }

    @Test fun incomingAnsweredAndEnded() {
        var b = board(leg("1", LegState.Ringing))
        b = b.put(leg("1", LegState.Active, since = 1000))
        assertEquals(Scene.Talking, b.scene)
        assertTrue(b.dark)
        b = b.put(leg("1", LegState.Ending, since = 1000))
        assertEquals("hanging up shows at once", Scene.Ended, b.scene)
        b = b.drop("1", 63_000)
        assertEquals(62, b.front!!.seconds)
        assertFalse(b.live)
        assertEquals(b, b.drop("1", 90_000))
        assertEquals(Scene.Empty, b.clear().scene)
    }

    @Test fun missedAndDeclinedCallersLeaveAtOnce() {
        assertEquals(Scene.Empty, board(leg("1", LegState.Ringing)).drop("1", 5).scene)
        // Declined goes through Ending first.
        assertEquals(Scene.Empty, board(leg("1", LegState.Ringing), leg("1", LegState.Ending)).drop("1", 5).scene)
    }

    @Test fun anOutgoingCallThatFailedSaysSo() {
        val b = board(leg("1", LegState.Dialing, incoming = false)).put(leg("1", LegState.Ending, incoming = false).copy(finish = Finish.Busy)).drop("1", 5)
        assertEquals(Finish.Busy, b.front!!.finish)
        assertEquals(0, b.front!!.seconds)
        assertEquals("without a chosen SIM nothing was called", Scene.Empty, board(leg("1", LegState.Choosing, incoming = false)).drop("1", 5).scene)
    }

    @Test fun anEndedCallNeverReturnsAndGivesWayToANewOne() {
        val over = board(leg("1", LegState.Active, since = 1)).drop("1", 9000)
        assertEquals(LegState.Ended, over.put(leg("1", LegState.Active, since = 1)).front!!.state)
        val next = over.put(leg("2", LegState.Ringing))
        assertEquals(listOf("2"), next.legs.map { it.id })
    }

    @Test fun secondCallAnswered() {
        var b = board(leg("1", LegState.Active, since = 5), leg("2", LegState.Ringing))
        assertEquals("2", b.front!!.id); assertEquals("1", b.other!!.id)
        assertFalse(b.swaps)
        b = b.put(leg("1", LegState.Held, since = 5)).put(leg("2", LegState.Active, since = 9))
        assertEquals("2", b.front!!.id); assertEquals("1", b.other!!.id)
        assertTrue(b.swaps)
        b = b.put(leg("1", LegState.Active, since = 5)).put(leg("2", LegState.Held, since = 9))
        assertEquals("1", b.front!!.id); assertEquals("2", b.other!!.id)
        // The one that talks is hung up. The other one waits and no end is shown over it.
        b = b.drop("1", 99)
        assertEquals(Scene.Holding, b.scene)
        assertNull(b.other)
        assertEquals("2", b.ends!!.id)
    }

    @Test fun homeAllowsHeadsUpWithoutPullingBack() {
        val b = Bubble()
        b.rang(false, true); assertTrue(b.requestWindow)
        b.opened(); b.left(true); assertTrue(b.up); assertFalse(b.requestWindow)
        b.left(false); assertFalse(b.late()); assertFalse(b.up)
    }

    @Test fun theBubbleIsOnlyForACallerNobodyWouldSee() {
        fun bubble(open: Boolean = false, asleep: Boolean = false, then: Bubble.() -> Unit = {}) = Bubble().apply { rang(open, asleep); then() }.up
        assertFalse("the screen comes instead", bubble()); assertFalse("a second caller on the call screen", bubble(open = true))
        assertTrue("a sleeping phone has two ways to the screen", bubble(asleep = true)); assertFalse(bubble(asleep = true) { opened() })
        assertTrue("the screen was refused", bubble { late() }); assertFalse("it came in time", bubble { opened(); late() })
        assertFalse("it came after all", bubble { late(); opened() })
        assertTrue("left for another app", bubble { opened(); left(awake = true) }); assertFalse("the power button silences", bubble { opened(); left(awake = false) })
        assertFalse("and back", bubble { opened(); left(awake = true); opened() })
        assertTrue(Bubble().apply { rang(false, false) }.late()); assertFalse("nobody is pulled back who left", Bubble().apply { rang(false, false); opened(); left(true) }.late())
        assertFalse("the next caller starts anew", Bubble().apply { rang(false, false); late(); rang(false, false) }.up)
    }

    @Test fun decliningTheSecondLeavesTheFirstAlone() {
        val b = board(leg("1", LegState.Active, since = 5), leg("2", LegState.Ringing)).drop("2", 9)
        assertEquals(Scene.Talking, b.scene); assertEquals("1", b.front!!.id)
    }

    @Test fun theRedButtonNeverEndsTheOneThatRings() {
        assertEquals("1", board(leg("1", LegState.Active, since = 5), leg("2", LegState.Ringing)).ends!!.id)
        assertNull(board(leg("2", LegState.Ringing)).ends)
        assertEquals("the one that talks before the one that waits", "2", board(leg("1", LegState.Held, since = 1), leg("2", LegState.Active, since = 2)).ends!!.id)
    }

    @Test fun endAndAnswerWaitsForAFreeLine() {
        val both = board(leg("1", LegState.Active, since = 5), leg("2", LegState.Ringing))
        assertFalse(both.freeFor("2"))
        assertFalse(both.put(leg("1", LegState.Ending, since = 5)).freeFor("2"))
        assertTrue(both.drop("1", 9).freeFor("2"))
        assertTrue("someone on hold does not block the line", board(leg("1", LegState.Held, since = 5), leg("2", LegState.Ringing)).freeFor("2"))
    }

    @Test fun joiningNeedsTwoCallsAndTheNetwork() {
        val able = setOf(Can.Merge)
        assertTrue(board(leg("1", LegState.Active, can = able), leg("2", LegState.Held)).joins)
        assertFalse(board(leg("1", LegState.Active), leg("2", LegState.Held)).joins)
        assertFalse(board(leg("1", LegState.Active, can = able)).joins)
    }

    @Test fun aNameThatWasFoundStays() {
        var b = board(leg("1", LegState.Ringing)).known("1", Who("Dana"))
        b = b.put(leg("1", LegState.Active, since = 3))
        assertEquals("Dana", b.front!!.who!!.name)
        assertEquals("a late answer for a call that is gone changes nothing", Board(), Board().known("1", Who("Dana")))
    }

    @Test fun darkOnlyAtTheEar() {
        val ways = listOf(Way("e", WayKind.Ear), Way("s", WayKind.Speaker), Way("b", WayKind.Bluetooth))
        val talk = board(leg("1", LegState.Active, since = 1))
        assertTrue(talk.copy(sound = Sound(ways, "e")).dark)
        assertTrue("before the route is known the ear is assumed", talk.dark)
        for (way in listOf("s", "b")) assertFalse(talk.copy(sound = Sound(ways, way)).dark)
        assertFalse(board(leg("1", LegState.Active, since = 1)).drop("1", 2).dark)
    }

    @Test fun theQuietWayPrefersAPluggedHeadset() {
        assertEquals("w", Sound(listOf(Way("e", WayKind.Ear), Way("w", WayKind.Wired))).quiet!!.id)
        assertEquals("e", Sound(listOf(Way("s", WayKind.Speaker), Way("e", WayKind.Ear))).quiet!!.id)
    }

    @Test fun time() { assertEquals("00:00", clock(0)); assertEquals("01:42", clock(102)); assertEquals("1:00:05", clock(3605)) }

    // The pull of the picture.
    private fun pull(x: Float, y: Float, chats: Boolean = true, texts: Boolean = true, covered: Boolean = false, back: Boolean = false, pointers: Int = 1): Pull? {
        val finger = CallPull(8f, chats, texts, covered); finger.start()
        for (i in 1..20) finger.move(x * i / 20, y * i / 20, i * 12L, pointers)
        if (back) for (i in 19 downTo 0) finger.move(x * i / 20, y * i / 20, 300 + i * 12L)
        return finger.release(600)
    }
    @Test fun fourWays() {
        assertEquals(Pull.Answer, pull(90f, 0f)); assertEquals(Pull.Reply, pull(-90f, 0f)); assertEquals(Pull.Chat, pull(0f, -90f)); assertEquals(Pull.Decline, pull(0f, 110f))
    }
    @Test fun sloppyFingersDoNothing() {
        assertNull("too short", pull(80f, 0f)); assertNull("declining takes longer", pull(0f, 95f))
        assertNull("a tap", CallPull(8f, true, true).run { start(); release(80) })
        assertNull("a rest", CallPull(8f, true, true).run { start(); move(2f, 1f, 900); release(1500) })
        assertNull("taken back", pull(120f, 0f, back = true)); assertNull("two fingers", pull(120f, 0f, pointers = 2))
        assertNull("slanted", pull(100f, 100f))
        for (x in listOf(-90f, -70f, 70f, 90f)) assertNotEquals("a sagging thumb never declines", Pull.Decline, pull(x, 115f))
        assertEquals("a slightly sagging one still answers", Pull.Answer, pull(110f, 45f))
    }
    @Test fun waysThatDoNotExistDoNothing() {
        assertNull(pull(0f, -200f, chats = false)); assertNull(pull(-200f, 0f, texts = false))
        assertEquals(Pull.Answer, pull(110f, 0f, chats = false, texts = false))
    }
    @Test fun aCoveredPhoneCanStillBeAnsweredByPulling() {
        assertNull(pull(90f, 0f, covered = true)); assertEquals(Pull.Answer, pull(110f, 0f, covered = true))
        assertNull(pull(0f, 110f, covered = true))
    }
    @Test fun pocketGuard() {
        val guard = PocketGuard(1000)
        assertFalse("the finger was already on its way", guard.takes(1800)); assertTrue(guard.takes(1900))
        guard.covered = true; assertFalse(guard.takes(5000))
        guard.covered = false; assertTrue(guard.takes(5000))
    }
}
