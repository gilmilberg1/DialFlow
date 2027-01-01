package flow

import androidx.compose.ui.graphics.asImageBitmap
import android.Manifest
import android.content.*
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.PhoneLookup
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.*
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = [35], qualifiers = "iw-rIL-w384dp-h832dp-mdpi")
class CallScreenTest {
    private fun dragButton(id: Int, x: Float, y: Float, retreat: Boolean = false, abort: Boolean = false) {
        ui.onNode(hasContentDescription(text(id)) and hasClickAction()).performTouchInput {
            down(center)
            for (i in 1..10) moveTo(center + Offset(x, y) * (i / 10f), delayMillis = 20)
            if (retreat) moveTo(center, delayMillis = 40)
            if (abort) cancel() else up()
        }
        ui.waitForIdle()
    }

    @Test fun draggableIncomingControls() {
        show(Board(listOf(leg("1", LegState.Ringing)), sound))
        dragButton(R.string.answer, 0f, -35f)
        dragButton(R.string.answer, -90f, 0f)
        dragButton(R.string.decline, 0f, 100f)
        dragButton(R.string.decline, -80f, 0f, retreat = true)
        dragButton(R.string.decline, 80f, 0f)
        dragButton(R.string.answer, 0f, -100f, abort = true)
        assertTrue(log.isEmpty())
        dragButton(R.string.answer, 65f, 0f)
        dragButton(R.string.decline, -65f, 0f)
        dragButton(R.string.answer, 0f, -90f)
        dragButton(R.string.decline, 0f, -90f)
        assertEquals(listOf("answer 1", "decline 1", "answer 1", "decline 1"), log)
    }

    @Test fun dragUpToHangUpNeverRedials() {
        show(Board(listOf(leg("1", LegState.Active)), sound))
        dragButton(R.string.hang_up, 90f, 0f)
        dragButton(R.string.hang_up, 0f, -90f)
        board = board.drop("1", 207_000)
        ui.waitForIdle()
        android.os.SystemClock.sleep(1000)
        dragButton(R.string.redial, 0f, -90f)
        assertEquals(listOf("hangUp 1"), log)
    }

    @After fun resetSwipeSetting() { runBlocking { app.setAutoSms(false) } }
    @Test fun automaticSmsPreviewsAndSendsOnlyOnRelease() {
        val body = "אחזור בערב"
        runBlocking { app.saveReply(person.key, body); app.setAutoSms(true) }
        show(Board(listOf(leg("1", LegState.Ringing)), sound))
        val face = ui.onNodeWithContentDescription(text(R.string.pull_hint))
        fun drag() = face.performTouchInput {
            down(center)
            for (i in 1..10) moveTo(center + Offset(-11f * i, 0f), delayMillis = 20)
        }
        drag()
        ui.onNodeWithText(body).assertIsDisplayed()
        assertTrue(log.isEmpty())
        face.performTouchInput { cancel() }
        ui.waitForIdle()
        assertTrue(log.isEmpty())
        face.performTouchInput { down(center); moveTo(center + Offset(-20f, 0f), delayMillis = 150); up() }
        ui.waitForIdle()
        assertTrue(log.isEmpty())
        drag()
        face.performTouchInput { up() }
        assertEquals(listOf("reply 1"), log)
        assertEquals(body, lastReply)
        locked = true
        drag()
        ui.onNodeWithText(body).assertDoesNotExist()
        face.performTouchInput { up() }
        assertEquals(listOf("reply 1"), log)
        runBlocking { app.setAutoSms(false); app.saveReply(person.key, "") }
    }

    @Test fun personalReplyNeedsAnExplicitSelection() {
        runBlocking { app.saveReply(person.key, "אחזור בערב") }
        show(Board(listOf(leg("1", LegState.Ringing)), sound))
        ui.onNodeWithContentDescription(text(R.string.pull_hint)).performTouchInput {
            down(center)
            for (i in 1..10) moveTo(center + Offset(-11f * i, 0f), delayMillis = 20)
            up()
        }
        ui.waitUntil(8000) { ui.onAllNodesWithText("אחזור בערב").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(log.isEmpty())
        ui.onNodeWithText("אחזור בערב").performClick()
        assertEquals(listOf("reply 1"), log)
        runBlocking { app.saveReply(person.key, "") }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun glassOrbit() = renderOrbit(false)

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "en-rUS-w360dp-h640dp-mdpi")
    fun compactDarkOrbit() = renderOrbit(true)

    private fun renderOrbit(dark: Boolean) {
        val face = android.graphics.BitmapFactory.decodeFile("src/test/resources/portraits/mock0.jpg").asImageBitmap()
        val caller = leg("1", LegState.Active).copy(who = Who(if (dark) "Mom" else "אמא", if (dark) "Mobile" else "נייד", face))
        val audio = sound.copy(ways = sound.ways.filter { it.kind != WayKind.Bluetooth })
        board = Board(listOf(caller), audio)
        lateinit var view: android.view.View
        ui.mainClock.autoAdvance = false
        ui.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            CompositionLocalProvider(LocalStill provides false) {
                FlowTheme(dark) { CallScreen(board, hand, beside, now = { 103_000 }) }
            }
        }
        ui.mainClock.advanceTimeBy(1200)
        val folder = java.io.File("build/screens/" + if (dark) "compact" else "orbit").apply { mkdirs() }
        fun frame(n: Int) {
            ui.mainClock.advanceTimeBy(32)
            ui.waitForIdle()
            val bitmap = ui.runOnIdle {
                android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888).also {
                    view.draw(android.graphics.Canvas(it))
                }
            }
            folder.resolve("$n.png").outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
        }
        frame(0)
        board = board.copy(sound = audio.copy(now = "2", muted = true))
        for (i in 1..23) if (dark && i < 23) ui.mainClock.advanceTimeBy(32) else frame(i)
        ui.onNodeWithText(text(R.string.cannot_hear)).assertIsDisplayed()
        ui.onNodeWithText(text(R.string.bluetooth)).assertIsNotEnabled()
        val speaker = ui.onNodeWithText(text(R.string.speaker_on))
        val bounds = speaker.fetchSemanticsNode().boundsInRoot
        for (i in 0..5) {
            ui.mainClock.advanceTimeBy(384)
            frame(200 + i)
            assertEquals(bounds, speaker.fetchSemanticsNode().boundsInRoot)
        }
        board = board.copy(sound = audio)
        for (i in 24..46) if (dark && i < 46) ui.mainClock.advanceTimeBy(32) else frame(i)
        ui.onNodeWithText(text(R.string.cannot_hear)).assertDoesNotExist()
        assertTrue(log.isEmpty())
        if (!dark) {
            board = Board(listOf(caller.copy(state = LegState.Ringing, since = 0)), audio)
            ui.mainClock.advanceTimeBy(1400)
            android.os.SystemClock.sleep(1000)
            val answer = ui.onNode(hasContentDescription(text(R.string.answer)) and hasClickAction())
            answer.performTouchInput { down(center) }
            for (i in 1..16) {
                answer.performTouchInput { moveBy(Offset(2f, -5f), delayMillis = 32) }
                frame(46 + i)
            }
            assertTrue(log.isEmpty())
            answer.performTouchInput { cancel() }
            for (i in 63..76) frame(i)
            val decline = ui.onNode(hasContentDescription(text(R.string.decline)) and hasClickAction())
            decline.performTouchInput { down(center) }
            for (i in 1..16) {
                decline.performTouchInput { moveBy(Offset(-2f, -5f), delayMillis = 32) }
                frame(76 + i)
            }
            decline.performTouchInput { cancel() }
            for (i in 93..106) frame(i)
            assertTrue(log.isEmpty())
        }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "iw-rIL-w384dp-h832dp-xhdpi")
    fun bridgeFlows() = renderBridge(false)

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "iw-rIL-w384dp-h832dp-xhdpi")
    fun darkBridgeFlows() = renderBridge(true)

    /** The bridge at rest, through a pull of each circle and back, as one sheet in build/screens/bridge. */
    private fun renderBridge(dark: Boolean) {
        board = Board(listOf(leg("1", LegState.Ringing)), sound)
        lateinit var view: android.view.View
        ui.mainClock.autoAdvance = false
        ui.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            CompositionLocalProvider(LocalStill provides false) { FlowTheme(dark) { CallScreen(board, hand, beside, now = { 103_000 }) } }
        }
        ui.mainClock.advanceTimeBy(1400)
        android.os.SystemClock.sleep(1000)
        val frames = mutableListOf<android.graphics.Bitmap>()
        fun frame(after: Long): android.graphics.Bitmap {
            ui.mainClock.advanceTimeBy(after)
            ui.waitForIdle()
            val strip = ui.runOnIdle {
                val top = view.height * 74 / 100
                android.graphics.Bitmap.createBitmap(view.width, view.height * 26 / 100, android.graphics.Bitmap.Config.ARGB_8888).also {
                    view.draw(android.graphics.Canvas(it).apply { translate(0f, -top.toFloat()) })
                }
            }
            frames += strip
            return strip
        }
        val rest = List(8) { frame(320) }
        // Between the circles, where nothing but the bridge is drawn.
        fun changed(a: android.graphics.Bitmap, b: android.graphics.Bitmap): Int {
            var n = 0
            for (x in a.width * 35 / 100 until a.width * 63 / 100) for (y in 0 until a.height) if (a.getPixel(x, y) != b.getPixel(x, y)) n++
            return n
        }
        for ((a, b) in rest.zipWithNext()) assertTrue("the bridge stands still", changed(a, b) > 1500)
        fun pull(id: Int, by: Offset) {
            val circle = ui.onNode(hasContentDescription(text(id)) and hasClickAction())
            circle.performTouchInput { down(center) }
            for (i in 1..12) { circle.performTouchInput { moveBy(by * density / 12f, delayMillis = 16) }; if (i % 4 == 0) frame(32) else ui.mainClock.advanceTimeBy(32) }
            frame(300)
            circle.performTouchInput { cancel() }
            repeat(8) { frame(32) }
            repeat(4) { frame(96) }
        }
        pull(R.string.answer, Offset(70f, -8f))
        pull(R.string.answer, Offset(0f, -88f))
        pull(R.string.decline, Offset(-60f, 0f))
        pull(R.string.decline, Offset(-30f, -80f))
        assertTrue(log.isEmpty())
        val w = 384; val h = frames[0].height * w / frames[0].width
        val sheet = android.graphics.Bitmap.createBitmap(4 * w, (frames.size + 3) / 4 * h, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(sheet); val soft = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        frames.forEachIndexed { i, b -> canvas.drawBitmap(b, null, android.graphics.Rect(i % 4 * w, i / 4 * h, i % 4 * w + w, i / 4 * h + h), soft) }
        val folder = java.io.File("build/screens/bridge").apply { mkdirs() }
        folder.resolve(if (dark) "dark.webp" else "light.webp").outputStream().use { check(sheet.compress(android.graphics.Bitmap.CompressFormat.WEBP_LOSSY, 80, it)) }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "iw-rIL-w384dp-h832dp-xhdpi")
    fun hangUpIsLiquid() = renderHang(false)

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "iw-rIL-w384dp-h832dp-xhdpi")
    fun darkHangUpIsLiquid() = renderHang(true)

    /** The button that ends a call: at rest, pulled and let go, pulled all the way, and the end of the call. */
    private fun renderHang(dark: Boolean) {
        board = Board(listOf(leg("1", LegState.Active)), sound)
        lateinit var view: android.view.View
        ui.mainClock.autoAdvance = false
        ui.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            CompositionLocalProvider(LocalStill provides false) { FlowTheme(dark) { CallScreen(board, hand, beside, now = { 103_000 }) } }
        }
        ui.mainClock.advanceTimeBy(1400)
        android.os.SystemClock.sleep(1000)
        val frames = mutableListOf<android.graphics.Bitmap>()
        fun frame(after: Long): android.graphics.Bitmap {
            ui.mainClock.advanceTimeBy(after); ui.waitForIdle()
            return ui.runOnIdle {
                val side = view.width * 56 / 100
                android.graphics.Bitmap.createBitmap(side, view.height * 30 / 100, android.graphics.Bitmap.Config.ARGB_8888).also {
                    view.draw(android.graphics.Canvas(it).apply { translate(-(view.width - side) / 2f, -view.height * .7f) })
                }
            }.also { frames += it }
        }
        val rest = List(4) { frame(420) }
        for ((a, b) in rest.zipWithNext()) assertFalse("the liquid stands still", a.sameAs(b))
        fun pull(by: Offset, leave: androidx.compose.ui.test.TouchInjectionScope.() -> Unit) {
            val circle = ui.onNode(hasContentDescription(text(R.string.hang_up)) and hasClickAction())
            circle.performTouchInput { down(center) }
            for (i in 1..12) { circle.performTouchInput { moveBy(by * density / 12f, delayMillis = 16) }; if (i % 4 == 0) frame(32) else ui.mainClock.advanceTimeBy(32) }
            if (by.getDistance() > 72f) { frame(220); ui.onNodeWithText(text(R.string.release_to_hang_up), useUnmergedTree = true).assertExists() }
            else ui.onNodeWithText(text(R.string.release_to_hang_up), useUnmergedTree = true).assertDoesNotExist()
            circle.performTouchInput(leave)
        }
        pull(Offset(12f, -52f)) { up() }
        repeat(5) { frame(64) }
        assertTrue("half a pull ends nothing", log.isEmpty())
        frame(600)
        pull(Offset(-16f, -86f)) { up() }
        assertEquals(listOf("hangUp 1"), log)
        board = board.drop("1", 207_000)
        repeat(9) { frame(if (it < 6) 112 else 160) }
        ui.mainClock.advanceTimeBy(900)
        assertEquals("the page of an ended call leaves by itself", 1, closed)
        val w = 320; val h = frames[0].height * w / frames[0].width
        val sheet = android.graphics.Bitmap.createBitmap(6 * w, (frames.size + 5) / 6 * h, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(sheet); val soft = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        frames.forEachIndexed { i, b -> canvas.drawBitmap(b, null, android.graphics.Rect(i % 6 * w, i / 6 * h, i % 6 * w + w, i / 6 * h + h), soft) }
        val folder = java.io.File("build/screens/hang").apply { mkdirs() }
        folder.resolve(if (dark) "hang-dark.webp" else "hang.webp").outputStream().use { check(sheet.compress(android.graphics.Bitmap.CompressFormat.WEBP_LOSSY, 82, it)) }
    }

    /** A touch on the page of an ended call keeps it open for what somebody is about to do there. */
    @Test fun touchKeepsAnEndedCall() {
        ui.mainClock.autoAdvance = false
        board = Board(listOf(leg("1", LegState.Active)), sound)
        ui.setContent { CompositionLocalProvider(LocalStill provides true) { FlowTheme(false) { CallScreen(board, hand, beside, now = { 103_000 }) } } }
        ui.mainClock.advanceTimeBy(500)
        board = board.drop("1", 207_000)
        ui.mainClock.advanceTimeBy(700); android.os.SystemClock.sleep(700)
        ui.onRoot().performTouchInput { click(Offset(width / 2f, height * .3f)) }
        ui.mainClock.advanceTimeBy(2500)
        assertEquals("it left under the finger", 0, closed)
        ui.mainClock.advanceTimeBy(2500)
        assertEquals("it stays for good", 1, closed)
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun bridgeRestsWithoutAnimations() {
        show(Board(listOf(leg("1", LegState.Ringing)), sound))
        lateinit var root: android.view.View
        ui.runOnIdle { root = (ui.onRoot().fetchSemanticsNode().root as androidx.compose.ui.platform.ViewRootForTest).view }
        fun look() = ui.runOnIdle { android.graphics.Bitmap.createBitmap(root.width, root.height, android.graphics.Bitmap.Config.ARGB_8888).also { root.draw(android.graphics.Canvas(it)) } }
        val before = look()
        ui.mainClock.advanceTimeBy(1500)
        assertTrue(before.sameAs(look()))
    }


    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "iw-rIL-w384dp-h832dp-xhdpi")
    fun largeNames() = renderNames(false, "tall")

    /** The lowest screen that the drawing knows, where the blocks stand closest. */
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "iw-rIL-w360dp-h640dp-xhdpi")
    fun largeNamesOnALowScreen() = renderNames(true, "low")

    /** Names of every length in every state: on one line, inside the screen and clear of what stands around them. */
    private fun renderNames(dark: Boolean, file: String) {
        val names = listOf("אמא", "יעל מהעבודה החדשה", "אלכסנדרה בן-ישראל קופמן מהמשרד בתל אביב")
        fun one(state: LegState, name: String, id: String = "1") = leg(id, state, name).copy(since = if (state == LegState.Ringing || state == LegState.Dialing) 0 else 1000)
        val states = listOf<Pair<String, (String) -> Board>>(
            "ringing" to { Board(listOf(one(LegState.Ringing, it)), sound) },
            "ringing in a call" to { Board(listOf(one(LegState.Active, "דניאל", "2"), one(LegState.Ringing, it)), sound) },
            "talking" to { Board(listOf(one(LegState.Active, it)), sound) },
            "muted" to { Board(listOf(one(LegState.Active, it)), sound.copy(muted = true)) },
            "held" to { Board(listOf(one(LegState.Held, it)), sound) },
            "two" to { Board(listOf(one(LegState.Held, "דניאל", "2"), one(LegState.Active, it)), sound) },
            "dialing" to { Board(listOf(one(LegState.Dialing, it)), sound) },
            "ended" to { Board(listOf(one(LegState.Active, it)), sound).drop("1", 103_000) })
        lateinit var view: android.view.View
        board = states[0].second(names[0])
        ui.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            CompositionLocalProvider(LocalStill provides true) { FlowTheme(dark) { CallScreen(board, hand, beside, now = { 103_000 }) } }
        }
        val frames = mutableListOf<android.graphics.Bitmap>()
        fun frame() { frames += ui.runOnIdle { android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888).also { view.draw(android.graphics.Canvas(it)) } } }
        fun box(words: String) = ui.onAllNodesWithText(words, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot
        for ((state, of) in states) for (name in names) {
            board = of(name); ui.waitForIdle(); frame()
            val it = box(name)!!
            assertTrue("$state: $name leaves the screen", it.left >= 0f && it.right <= view.width)
            val lines = listOf("\u206601:42\u2069", "01:42", "נייד", "נייד \u2022 \u2066054-555-0101\u2069", text(R.string.cannot_hear), text(R.string.held_line), text(R.string.lasted, "\u206601:42\u2069"),
                text(R.string.call_incoming), text(R.string.call_active), text(R.string.call_dialing), text(R.string.call_held), text(R.string.call_ended), text(R.string.hold), text(R.string.speaker),
                text(R.string.answer_holds, "דניאל"), text(R.string.end_and_answer, "דניאל"), text(R.string.call_keys))
            val around = lines.mapNotNull { words -> box(words)?.let { words to it } }
            assertTrue("$state: nothing to compare with", around.size > 1)
            for ((words, other) in around) assertFalse("$state: $name $it touches $words $other", it.overlaps(other))
            for (i in around.indices) for (j in 0 until i) assertFalse("$state, $name: ${around[i]} touches ${around[j]}", around[i].second.overlaps(around[j].second))
        }
        // Up to the keypad and back.
        for (name in names) {
            board = states[2].second(name); ui.waitForIdle()
            ui.onNodeWithText(text(R.string.call_keys)).performClick(); ui.waitForIdle(); frame()
            ui.onNodeWithText(text(R.string.hide_keys)).performClick(); ui.waitForIdle()
        }
        val w = 270; val h = frames[0].height * w / frames[0].width
        val sheet = android.graphics.Bitmap.createBitmap(9 * w, 3 * h, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(sheet); val soft = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        frames.forEachIndexed { i, b -> val x = i / 3 * w; val y = i % 3 * h; canvas.drawBitmap(b, null, android.graphics.Rect(x, y, x + w, y + h), soft) }
        val folder = java.io.File("build/screens/names").apply { mkdirs() }
        folder.resolve("$file.webp").outputStream().use { check(sheet.compress(android.graphics.Bitmap.CompressFormat.WEBP_LOSSY, 82, it)) }
    }

    @get:Rule val ui = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private val log = mutableListOf<String>()
    private var lastReply: String? = null
    private val hand = object : Hand {
        override fun answer(id: String) { log += "answer $id" }
        override fun endAndAnswer(id: String) { log += "endAndAnswer $id" }
        override fun decline(id: String, text: String?) { lastReply = text; log += if (text == null) "decline $id" else "reply $id" }
        override fun hangUp(id: String) { log += "hangUp $id" }
        override fun hold(id: String, on: Boolean) { log += "hold $id $on" }
        override fun swap() { log += "swap" }
        override fun merge() { log += "merge" }
        override fun mute(on: Boolean) { log += "mute $on" }
        override fun route(way: Way) { log += "route ${way.kind}" }
        override fun tone(key: Char) { log += "tone $key" }
        override fun toneOff() { log += "off" }
        override fun digits(id: String, send: Boolean) { log += "digits $send" }
        override fun choose(id: String, sim: String?) { log += "choose $sim" }
        override fun sims(id: String) = listOf(Sim("a", "Partner"), Sim("b", "Cellcom"))
    }
    private var locked = false
    private var closed = 0
    private val beside = object : Turn {
        override fun canPreviewSms() = !locked
        override fun showReplies(show: () -> Unit) { if (!locked) show() }
        override fun chat(leg: Leg) { log += "chat ${leg.id}" }
        override fun message(leg: Leg) { log += "message ${leg.id}" }
        override fun favorites() { log += "favorites" }
        override fun close() { closed++ }
        override fun redial(leg: Leg) { log += "redial ${leg.id}" }
    }
    private val everything = setOf(Can.Hold, Can.Mute, Can.Message, Can.Merge)
    private val person = Person("k", "דנה", null, listOf(Line("0545550101", "נייד")))
    private fun leg(id: String, state: LegState, name: String? = "דנה") = Leg(id, state, "054-555-0101", who = name?.let { Who(it, "נייד", person = person) }, incoming = true, since = if (state == LegState.Ringing) 0 else 1000, sim = "SIM 1", can = everything)
    private val sound = Sound(listOf(Way("1", WayKind.Ear), Way("2", WayKind.Speaker), Way("3", WayKind.Bluetooth, "Car")), "1")
    private var board by mutableStateOf(Board())
    private var covered by mutableStateOf(false)
    private fun text(id: Int, vararg a: Any) = app.getString(id, *a)
    private fun show(first: Board) {
        board = first
        ui.setContent { CompositionLocalProvider(LocalStill provides true) { FlowTheme(false) { CallScreen(board, hand, beside, covered, now = { 103_000 }) } } }
        ui.waitForIdle()
        // A finger that was already on its way when the screen came up is not taken.
        android.os.SystemClock.sleep(1000)
    }
    private fun press(id: Int) = ui.onNode(hasContentDescription(text(id)) and hasClickAction()).performTouchInput { click() }

    @Test fun incomingButtons() {
        show(Board(listOf(leg("1", LegState.Ringing)), sound))
        ui.onNodeWithText("דנה").assertIsDisplayed()
        press(R.string.answer); press(R.string.decline)
        assertEquals(listOf("answer 1", "decline 1"), log)
    }

    @Test fun aNumberWithoutAnyLookupStillHasEverything() {
        show(Board(listOf(Leg("1", LegState.Ringing, "054-555-0199", incoming = true))))
        ui.onNodeWithText("\u2066054-555-0199\u2069").assertIsDisplayed()
        press(R.string.answer)
        assertEquals(listOf("answer 1"), log)
        board = Board(listOf(Leg("2", LegState.Ringing, shown = Shown.Hidden, incoming = true)))
        ui.waitForIdle()
        ui.onNodeWithText(text(R.string.hidden_number)).assertIsDisplayed()
    }

    @Test fun pullingThePicture() {
        show(Board(listOf(leg("1", LegState.Ringing)), sound))
        val face = ui.onNodeWithContentDescription(text(R.string.pull_hint))
        fun pull(x: Float, y: Float) { face.performTouchInput { down(center); for (i in 1..10) moveTo(center + Offset(x, y) * (i / 10f), delayMillis = 20); up() }; ui.waitForIdle() }
        pull(60f, 0f); pull(80f, 80f)
        assertTrue(log.isEmpty())
        pull(100f, 0f); pull(0f, 120f); pull(0f, -100f)
        assertEquals(listOf("answer 1", "decline 1", "chat 1"), log)
    }

    @Test fun theLastBitOfAPullCountsWhenThePhoneWasTooBusyToReportIt() {
        show(Board(listOf(leg("1", LegState.Ringing)), sound))
        ui.onNodeWithContentDescription(text(R.string.pull_hint)).performTouchInput { down(center); moveTo(center + Offset(0f, 70f), delayMillis = 200); updatePointerTo(0, center + Offset(2f, 125f)); up() }
        assertEquals(listOf("decline 1"), log)
    }

    @Test fun aFingerAlreadyInMotionNeitherAnswersNorDeclines() {
        show(Board(listOf(leg("1", LegState.Active)), sound))
        // The caller appears under somebody who scrolls and types.
        board = Board(listOf(leg("1", LegState.Active), leg("2", LegState.Ringing, "דניאל")), sound); ui.waitForIdle()
        fun pull(y: Float) = ui.onNodeWithContentDescription(text(R.string.pull_hint)).performTouchInput { down(center); for (i in 1..6) moveTo(center + Offset(0f, y * i / 6), delayMillis = 16); up() }
        pull(200f); pull(-200f); press(R.string.answer); press(R.string.decline)
        assertEquals(emptyList<String>(), log)
        android.os.SystemClock.sleep(1000); pull(200f)
        assertEquals(listOf("decline 2"), log)
    }

    @Test fun coveredButtonsDoNothingAndPullingStillAnswers() {
        covered = true
        show(Board(listOf(leg("1", LegState.Ringing)), sound))
        press(R.string.answer); press(R.string.decline)
        dragButton(R.string.answer, 0f, -100f)
        dragButton(R.string.decline, -65f, 0f)
        assertTrue(log.isEmpty())
        ui.onNodeWithText(text(R.string.covered)).assertExists()
        ui.onNodeWithContentDescription(text(R.string.pull_hint)).performTouchInput { down(center); for (i in 1..12) moveTo(center + Offset(10f * i, 0f), delayMillis = 20); up() }
        assertEquals(listOf("answer 1"), log)
    }

    @Test fun runningCall() {
        show(Board(listOf(leg("1", LegState.Active)), sound))
        ui.onNodeWithText("01:42").assertExists()
        for (id in listOf(R.string.speaker, R.string.mute, R.string.hold, R.string.bluetooth.takeIf { false } ?: R.string.add_call)) ui.onNodeWithText(text(id)).performClick()
        press(R.string.hang_up)
        assertEquals(listOf("route Speaker", "mute true", "hold 1 true", "favorites", "hangUp 1"), log)
        log.clear()
        board = board.copy(sound = sound.copy(now = "2", muted = true)); ui.waitForIdle()
        ui.onNodeWithText(text(R.string.speaker_on)).performClick(); ui.onNodeWithText(text(R.string.muted)).performClick()
        assertEquals(listOf("route Ear", "mute false"), log)
        log.clear()
        board = Board(listOf(leg("1", LegState.Held)), sound); ui.waitForIdle()
        ui.onNodeWithText(text(R.string.resume)).performClick()
        assertEquals(listOf("hold 1 false"), log)
    }

    @Test fun keysSendTones() {
        show(Board(listOf(leg("1", LegState.Active)), sound))
        ui.onNodeWithText(text(R.string.call_keys)).performClick(); ui.waitForIdle()
        ui.onNodeWithText("5").performTouchInput { click() }; ui.onNodeWithText("#").performTouchInput { click() }
        assertEquals(listOf("tone 5", "off", "tone #", "off"), log)
        ui.onNodeWithText(text(R.string.hide_keys)).performClick(); ui.waitForIdle()
        ui.onNodeWithText(text(R.string.speaker)).assertExists()
    }

    @Test fun secondCaller() {
        show(Board(listOf(leg("1", LegState.Active), leg("2", LegState.Ringing, "דניאל")), sound))
        ui.onNodeWithText("דניאל").assertExists(); ui.onNodeWithText(text(R.string.answer_holds, "דנה")).assertExists()
        ui.onNodeWithText(text(R.string.end_and_answer, "דנה")).performClick()
        press(R.string.answer); press(R.string.decline)
        assertEquals(listOf("endAndAnswer 2", "answer 2", "decline 2"), log)
        log.clear()
        board = Board(listOf(leg("1", LegState.Held), leg("2", LegState.Active, "דניאל")), sound); ui.waitForIdle(); android.os.SystemClock.sleep(1000)
        ui.onNodeWithText(text(R.string.swap)).performClick(); ui.onNodeWithText(text(R.string.merge)).performClick(); press(R.string.hang_up)
        assertEquals(listOf("swap", "merge", "hangUp 2"), log)
    }

    @Test fun endOfACall() {
        show(Board(listOf(leg("1", LegState.Active)), sound).drop("1", 207_000))
        ui.onNodeWithText(text(R.string.lasted, "\u206603:26\u2069")).assertExists()
        press(R.string.redial)
        assertEquals(listOf("redial 1"), log)
    }

    @Test fun aSecondTapOnHangUpNeitherCallsAgainNorEndsTheOtherCall() {
        show(Board(listOf(leg("1", LegState.Active), leg("2", LegState.Held, "דניאל")), sound))
        press(R.string.hang_up)
        board = board.drop("1", 207_000); ui.waitForIdle(); press(R.string.hang_up)
        assertEquals("the other one stays", listOf("hangUp 1"), log)
        android.os.SystemClock.sleep(1000); press(R.string.hang_up)
        board = board.drop("2", 208_000); ui.waitForIdle(); press(R.string.redial)
        assertEquals("nobody is called again", listOf("hangUp 1", "hangUp 2"), log)
        android.os.SystemClock.sleep(1000); press(R.string.redial)
        assertEquals("redial 2", log.last())
    }

    @Test fun twoSimsAndNoChoice() {
        show(Board(listOf(leg("1", LegState.Choosing).copy(incoming = false))))
        ui.onNodeWithText("Cellcom").performClick()
        assertEquals("choose b", log.first())
    }

    // The lookup.
    private class Contacts(private val answer: (Uri) -> Cursor?) : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?) = answer(uri)
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<out String>?) = 0
    }
    private fun find(directory: Directory, answer: (Uri) -> Cursor?): List<Who> {
        ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, Contacts(answer))
        return mutableListOf<Who>().also { out -> runBlocking { CallerLookup(app, directory).find("0545550101") { out += it } } }
    }
    private fun dana() = MatrixCursor(arrayOf(PhoneLookup.CONTACT_ID, PhoneLookup.DISPLAY_NAME, PhoneLookup.TYPE, PhoneLookup.LABEL, PhoneLookup.PHOTO_URI)).apply { addRow(arrayOf(7L, "Dana", 2, null, "content://com.android.contacts/photo/7")) }
    private fun directory(work: () -> List<Person>) = object : Directory { override suspend fun load(id: Long?) = work(); override suspend fun resolve(key: String): Person? = null }

    @Test fun lookupFailures() {
        shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS)
        assertTrue(find(directory { listOf(person) }) { dana() }.isEmpty())
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
        assertTrue("a broken provider", find(directory { listOf(person) }) { throw IllegalStateException("broken") }.isEmpty())
        assertTrue("no provider answer", find(directory { listOf(person) }) { null }.isEmpty())
        assertTrue("a stranger", find(directory { listOf(person) }) { MatrixCursor(arrayOf("a")) }.isEmpty())
        val named = find(directory { throw SecurityException("revoked") }) { dana() }
        assertEquals("the name stands without picture and without the whole contact", listOf("Dana"), named.map { it.name })
        assertNull(named.single().person)
        val whole = find(directory { listOf(person) }) { dana() }
        assertEquals(person, whole.last().person); assertNull(whole.first().person)
    }

    @Test fun aHugePictureIsReadSmall() { assertEquals(1, CallerLookup.sample(500)); assertEquals(8, CallerLookup.sample(4000)); assertEquals(1, CallerLookup.sample(0)) }

    @Test fun theDoorIsClosedUntilTheSwitchIsTurnedOn() {
        val dial = Intent(Intent.ACTION_DIAL).setPackage(app.packageName)
        assertTrue(app.packageManager.queryIntentActivities(dial, 0).isEmpty())
        assertFalse(PhoneRole(app).ours())
        assertNull(app.ownDialer())
    }

    @Test fun afterANoTheStepsWaitForTheWayBack() {
        val back = mutableStateOf(false)
        ui.setContent { FlowTheme(false) { androidx.compose.foundation.layout.Column { Barred(back.value, { log += "page" }, { log += "again" }, { log += "leave" }) } } }
        listOf(R.string.full_barred_1, R.string.full_barred_2, R.string.full_barred_3, R.string.full_barred_4).forEach { ui.onNodeWithText(text(it)).assertIsDisplayed() }
        ui.onNodeWithText(text(R.string.full_again)).assertDoesNotExist()
        ui.onNodeWithText(text(R.string.full_refused_open)).performClick()
        ui.onNodeWithText(text(R.string.full_leave)).performClick()
        back.value = true
        ui.waitForIdle()
        ui.onNodeWithText(text(R.string.full_leave)).assertDoesNotExist()
        ui.onNodeWithText(text(R.string.full_refused_open)).performClick()
        ui.onNodeWithText(text(R.string.full_again)).performClick()
        assertEquals(listOf("page", "leave", "page", "again"), log)
    }

    @Test fun handedNumbers() { assertEquals("+97254*#", Handed.digitsOf("+972-54*#;ext=a")) }
}
