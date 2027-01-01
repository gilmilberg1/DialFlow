package flow

import android.app.*
import android.content.*
import android.graphics.Bitmap
import android.telecom.TelecomManager
import android.view.*
import android.widget.*
import androidx.compose.ui.graphics.asImageBitmap
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.*

/** The note about missed calls. Sheets of it go to build/screens/missed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "iw-rIL-w384dp-h832dp-xhdpi")
class MissedTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val manager get() = app.getSystemService(NotificationManager::class.java)
    private fun missed(number: String, time: Long, name: String? = null, fresh: Boolean = true) = Recent(number, name, Kind.Missed, time, fresh = fresh)

    @Test fun whoIsStillWaiting() {
        val calls = listOf(missed("0545550101", 90, "נועה"), missed("+972545550101", 80), missed("0545550102", 70), missed("0545550103", 60, fresh = false), missed("0545550101", 40, fresh = false))
        assertEquals(listOf(Caller("0545550101", "נועה", 90, 2), Caller("0545550102", null, 70, 1)), unanswered(calls))
        assertEquals("called back since", listOf("0545550101"), unanswered(calls + Recent("0545550102", null, Kind.Out, 95)).map { it.number })
        assertEquals("only what came after the last talk counts", 1, unanswered(listOf(missed("0545550101", 90), Recent("0545550101", null, Kind.In, 85), missed("0545550101", 80))).single().count)
        assertEquals("hidden callers stand together", 2, unanswered(listOf(missed("", 90), missed("", 80))).single().count)
        assertEquals("what was seen does not come back with the next call", listOf(Caller("0545550102", null, 95, 1)), unanswered(calls + missed("0545550102", 95), 90))
        assertTrue(unanswered(emptyList()).isEmpty())
    }

    private fun who(name: String, number: String, chat: Boolean, face: String? = null) = Who(name, null,
        face?.let { javaClass.classLoader!!.getResourceAsStream("portraits/$it")!!.use { s -> android.graphics.BitmapFactory.decodeStream(s) }.asImageBitmap() },
        Person(name, name, null, listOf(Line(number, "נייד", chat = chat))))
    private val noa = Caller("0545550101", null, System.currentTimeMillis(), 2)
    private fun RemoteViews.open(width: Int): View {
        val d = app.resources.displayMetrics.density
        val frame = FrameLayout(app)
        return apply(app, frame).also { it.measure(View.MeasureSpec.makeMeasureSpec((width * d).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)); it.layout(0, 0, it.measuredWidth, it.measuredHeight) }
    }

    @Test fun buttonsFollowWhatTheCallerHas() {
        fun shown(people: List<Caller>, who: List<Who?>) = Missed.build(app, people, who, "IL", true).bigContentView.open(320).let { page ->
            listOf(R.id.missed_acts, R.id.missed_call, R.id.missed_chat, R.id.missed_text).map { page.findViewById<View>(it).visibility == View.VISIBLE }
        }
        assertEquals(listOf(true, true, true, true), shown(listOf(noa), listOf(who("נועה לוי", "0545550101", true))))
        assertEquals("no WhatsApp for whoever has none", listOf(true, true, false, true), shown(listOf(noa), listOf(who("נועה לוי", "0545550101", false))))
        assertEquals("nobody knows about a stranger", listOf(true, true, false, true), shown(listOf(noa), listOf(null)))
        assertFalse("a hidden number cannot be called", shown(listOf(noa.copy(number = "")), listOf(null))[0])
        assertFalse("several people have no common button", shown(listOf(noa, noa.copy(number = "0545550102")), listOf(null, null))[0])
    }

    @Test fun countAndWords() {
        val one = Missed.build(app, listOf(noa.copy(count = 1)), listOf(who("נועה לוי", "0545550101", true)), "IL", true)
        assertEquals("נועה לוי", one.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals("שיחה שלא נענתה", one.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertEquals(1, one.number)
        val names = listOf("נועה", "דני", "אמא", "יעל")
        val people = names.mapIndexed { i, n -> Caller("054555010$i", n, 100L - i, 1) }
        fun title(n: Int) = Missed.build(app, people.take(n), List(min3(n)) { null }, "IL", false).extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        assertEquals("נועה ודני", title(2)); assertEquals("נועה, דני ואמא", title(3)); assertEquals("נועה, דני ועוד 2", title(4))
        val all = Missed.build(app, people, listOf(null, null, null), "IL", true)
        assertEquals("the number on the icon is the number of calls", 4, all.number)
        assertTrue(manager.getNotificationChannel(all.channelId).canShowBadge())
        assertNull("a locked phone names nobody", all.publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT))
        assertEquals("old calls do not pop up", Notification.GROUP_ALERT_SUMMARY, all.groupAlertBehavior)
        assertEquals("a new one does", Notification.GROUP_ALERT_ALL, one.groupAlertBehavior)
        assertEquals("the plain note has Android's own buttons", 2, Missed.build(app, listOf(noa), listOf(null), "IL", false).actions.size)
    }
    private fun min3(n: Int) = if (n > 3) 3 else n

    @Test fun androidsWordShowsAndTakesAway() {
        kotlinx.coroutines.runBlocking { Missed.tell(app, 1, "0545550101") }
        val note = shadowOf(manager).allNotifications.single()
        assertTrue(note.extras.getCharSequence(Notification.EXTRA_TITLE).toString().contains("0545550101"))
        kotlinx.coroutines.runBlocking { Missed.tell(app, 0, null) }
        assertEquals(0, shadowOf(manager).size())
        MissedReceiver().onReceive(app, Intent("something.else")); assertEquals(0, shadowOf(manager).size())
    }

    @Test fun buttonsLeadOut() {
        fun sent(action: String, data: String): Intent {
            Robolectric.buildActivity(BackActivity::class.java, Intent(action).setData(android.net.Uri.parse(data))).create().get().also { assertTrue(it.isFinishing) }
            return shadowOf(app).nextStartedActivity
        }
        sent(BackActivity.CALL, "tel:0545550101").let { assertEquals(Intent.ACTION_CALL, it.action); assertEquals("tel:0545550101", it.dataString) }
        sent(BackActivity.TEXT, "smsto:0545550101").let { assertEquals(Intent.ACTION_SENDTO, it.action) }
        sent(BackActivity.CHAT, "https://wa.me/972545550101").let { assertEquals("com.whatsapp", it.`package`) }
    }

    /** Without our note allowed, the phone must go on showing its own. */
    @Test fun mutedMeansThePhoneShowsIt() {
        val receiver = ComponentName(app, MissedReceiver::class.java)
        shadowOf(manager).setNotificationsEnabled(false); Missed.door(app)
        assertEquals(android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, app.packageManager.getComponentEnabledSetting(receiver))
        shadowOf(manager).setNotificationsEnabled(true); Missed.door(app)
        assertEquals(android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, app.packageManager.getComponentEnabledSetting(receiver))
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun looks() = sheet("missed")
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "iw-rIL-w384dp-h832dp-night-xhdpi") fun darkLooks() = sheet("missed-dark")
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun largeLetters() { RuntimeEnvironment.setFontScale(1.5f); sheet("missed-large") }

    private fun sheet(name: String) {
        val night = app.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val levi = who("נועה לוי", "0545550101", true, "cast0.jpg")
        val three = listOf(noa, Caller("0545550102", "דני", 2, 1), Caller("0545550103", "אמא", 1, 1))
        val notes = listOf(
            Missed.build(app, listOf(noa.copy(count = 1)), listOf(levi), "IL", true), Missed.build(app, listOf(noa), listOf(levi.copy(face = null)), "IL", true),
            Missed.build(app, listOf(noa), listOf(null), "IL", true),
            Missed.build(app, three, listOf(levi.copy(name = "נועה"), null, who("אמא", "0545550103", true, "cast1.jpg")), "IL", true),
            Missed.build(app, listOf(noa), listOf(who("אלכסנדרה בן-ישראל קופמן מהמשרד", "0545550101", false, "cast2.jpg")), "IL", true))
        val d = app.resources.displayMetrics.density
        val pages = notes.flatMap { n -> listOf(n.contentView.open(300), n.bigContentView.open(300)) }
        for ((i, page) in pages.withIndex()) {
            val high = page.measuredHeight / d
            assertTrue("page $i is $high high", high <= if (i % 2 == 0) 48f else 190f)
            for (id in listOf(R.id.missed_name, R.id.missed_line)) page.findViewById<TextView>(id).let { assertTrue("letters are cut", it.height >= it.layout.height) }
        }
        val gap = (14 * d).toInt(); val w = pages[0].measuredWidth
        val tall = pages.chunked(2).sumOf { it[1].measuredHeight + 2 * gap }
        val out = Bitmap.createBitmap(2 * w + 4 * gap, tall, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(out); canvas.drawColor(if (night) 0xff1b1f1e.toInt() else 0xfffcfcfa.toInt())
        var y = gap
        for (pair in pages.chunked(2)) {
            pair.forEachIndexed { i, page -> canvas.save(); canvas.translate((gap + i * (w + 2 * gap)).toFloat(), y.toFloat()); page.draw(canvas); canvas.restore() }
            y += pair[1].measuredHeight + 2 * gap
        }
        java.io.File("build/screens/missed").apply { mkdirs() }.resolve("$name.webp").outputStream().use { check(out.compress(Bitmap.CompressFormat.WEBP_LOSSY, 88, it)) }
    }
}
