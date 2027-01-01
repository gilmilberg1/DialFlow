package flow

import android.annotation.SuppressLint
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.*
import android.telecom.TelecomManager
import android.telephony.PhoneNumberUtils
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.PathParser
import androidx.datastore.preferences.core.edit
import kotlin.math.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.*

/** Somebody who could not reach the owner: the newest call and how many there were. */
data class Caller(val number: String, val name: String?, val time: Long, val count: Int)

/** Who is still waiting for an answer, the newest first. Whoever was called back or has got through since is not, and nobody up to [since]. */
fun unanswered(calls: List<Recent>, since: Long = 0L): List<Caller> = calls.sortedByDescending { it.time }
    .groupBy { if (it.number.isEmpty()) "" else tail(it.number).ifEmpty { it.number } }.values
    .mapNotNull { all ->
        val fresh = all.takeWhile { it.fresh && it.time > since }
        fresh.firstOrNull()?.let { Caller(it.number, fresh.firstNotNullOfOrNull { c -> c.name }, it.time, fresh.size) }
    }

/**
 * The note about missed calls, and with it the number on the app's icon. The picture is docs/design/calls/missed.html,
 * approved by the owner on 2027-01-01. Android hands the note to the phone app through [MissedReceiver]. While DialFlow
 * is not the phone app, or may not show notifications, the phone goes on showing its own.
 */
object Missed {
    private const val ID = 73
    private const val CHANNEL = "missed"
    private const val TAG = "DialFlowMissed"
    /** Only a call that has just come in may pop up. After a restart Android repeats the old ones. */
    private const val NEW_MS = 180_000L
    private val turn = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> Log.w(TAG, "failed", e) })
    private var told = 0L

    /** Shows what Android counted. [number] is the caller when there is only one. */
    suspend fun tell(context: Context, count: Int, number: String?) = turn.withLock {
        if (count == 0) return@withLock cancel(context)
        val people = people(context) ?: listOf(Caller(number.orEmpty(), null, System.currentTimeMillis(), max(1, count)))
        // Android goes on counting calls that were seen here long ago, see [clear].
        if (people.isEmpty()) cancel(context) else post(context, people)
    }

    /** After a call: whoever was on the line is no longer waiting. Only when the note stands. */
    fun renew(context: Context) {
        val app = context.applicationContext
        if (!stands(app)) return
        scope.launch {
            // Android writes the call down a moment after it has ended.
            delay(1500)
            turn.withLock { if (stands(app)) { val left = people(app) ?: return@withLock; if (left.isEmpty()) clear(app) else post(app, left) } }
        }
    }

    /**
     * Takes the note away. Android leaves it to the phone app to mark the calls as seen in its book. This app only reads
     * that book, so it remembers by itself up to which call everything was seen.
     */
    @SuppressLint("MissingPermission") // Android allows it to the phone app. For everybody else it is refused, which is caught.
    fun clear(context: Context) {
        cancel(context)
        try { if (PhoneRole(context).ours()) context.getSystemService(TelecomManager::class.java)?.cancelMissedCallsNotification() } catch (_: RuntimeException) {}
        val app = context.applicationContext
        if (app.unlocked) scope.launch {
            // The time of the newest call in the book and not of now: one that is ringing at this moment has not been seen.
            val history = DeviceHistory(app)
            val last = quietly { if (history.allowed()) history.load().maxOfOrNull { it.time } else null } ?: return@launch
            quietly { app.store.edit { if (last > (it[NOTE_SEEN] ?: 0L)) it[NOTE_SEEN] = last } }
        }
    }

    /** Without the right to show notifications the phone has to do it, or nobody would. */
    fun door(context: Context) {
        try {
            val manager = context.getSystemService(NotificationManager::class.java)
            val mute = !manager.areNotificationsEnabled() || manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE
            val state = if (mute) PackageManager.COMPONENT_ENABLED_STATE_DISABLED else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            val receiver = ComponentName(context, MissedReceiver::class.java)
            if (context.packageManager.getComponentEnabledSetting(receiver) != state) context.packageManager.setComponentEnabledSetting(receiver, state, PackageManager.DONT_KILL_APP)
        } catch (e: RuntimeException) { Log.w(TAG, "door failed", e) }
    }

    private fun stands(context: Context) = try { context.getSystemService(NotificationManager::class.java).activeNotifications.any { it.id == ID } } catch (_: RuntimeException) { false }
    private fun cancel(context: Context) { try { context.getSystemService(NotificationManager::class.java).cancel(ID) } catch (_: RuntimeException) {} }
    /** Nobody is an empty list, and null when the book can't be read. */
    private suspend fun people(context: Context): List<Caller>? {
        if (!context.unlocked) return null
        val history = DeviceHistory(context)
        return withTimeoutOrNull(3000) { quietly { if (history.allowed()) context.store.data.first().let { unanswered(history.load(), it[NOTE_SEEN] ?: it[SEEN] ?: 0L) } else null } }
    }

    private suspend fun post(context: Context, people: List<Caller>) {
        // Faces and names come as far as they come. The note does not wait for them.
        val who = people.take(3).map { caller ->
            var found: Who? = null
            withTimeoutOrNull(2500) { quietly { CallerLookup(context).find(caller.number) { found = it } } }
            found
        }
        val region = withTimeoutOrNull(1000) { quietly { if (context.unlocked) context.options.first().region else null } } ?: "IL"
        val manager = context.getSystemService(NotificationManager::class.java)
        // A phone that refuses our drawing still gets the words and the buttons.
        for (rich in listOf(true, false)) {
            try { manager.notify(ID, build(context, people, who, region, rich)); told = max(told, people[0].time); return }
            catch (e: RuntimeException) { Log.w(TAG, "notification failed, rich $rich", e) }
        }
    }

    internal fun build(context: Context, people: List<Caller>, who: List<Who?>, region: String, rich: Boolean): Notification {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.channel_missed), NotificationManager.IMPORTANCE_HIGH).apply {
            // The phone has just rung for a long while. One more sound would be too much.
            setSound(null, null); enableVibration(false); setShowBadge(true)
        })
        val count = people.sumOf { it.count }
        val first = people[0]
        val names = people.zip(who + List(max(0, people.size - who.size)) { null }).map { (caller, who) -> who?.name?.takeIf { it.isNotBlank() } ?: nameOf(context, caller) }
        val title = when (names.size) {
            1 -> names[0]
            2 -> context.getString(R.string.missed_two, names[0], names[1])
            3 -> context.getString(R.string.missed_three, names[0], names[1], names[2])
            else -> context.getString(R.string.missed_more, names[0], names[1], names.size - 2)
        }
        val line = if (count == 1) context.getString(R.string.missed_one) else context.resources.getQuantityString(R.plurals.missed_calls, count, count)
        // Opening the calls is what a touch on the note means. The phone's book is then marked as read there.
        val open = PendingIntent.getActivity(context, 30, Intent(context, Home::class.java).setAction(Intent.ACTION_VIEW)
            .setType(android.provider.CallLog.Calls.CONTENT_TYPE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), FLAGS)
        val gone = PendingIntent.getBroadcast(context, 31, Intent(context, CallReceiver::class.java).setAction(CallReceiver.MISSED_SEEN), FLAGS)
        val out = Notification.Builder(context, CHANNEL).setSmallIcon(Icon.createWithResource(context, R.drawable.missed_mark)).setContentTitle(title).setContentText(line)
            .setContentIntent(open).setDeleteIntent(gone).setAutoCancel(true).setCategory(CATEGORY).setColor(RED).setNumber(count)
            .setWhen(first.time).setShowWhen(true).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(Notification.Builder(context, CHANNEL).setSmallIcon(Icon.createWithResource(context, R.drawable.missed_mark)).setContentTitle(line)
                .setContentIntent(open).setColor(RED).setNumber(count).setWhen(first.time).setShowWhen(true).build())
        if (Desk.board.value.live || first.time <= told || System.currentTimeMillis() - first.time > NEW_MS) out.setGroup("quiet").setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY)
        val acts = if (people.size == 1) acts(context, first, who.firstOrNull(), region) else emptyList()
        val faces = if (rich) picture(context, names.take(3), who.take(3).map { it?.face?.asAndroidBitmap() }) else null
        if (faces == null) {
            for (act in acts) out.addAction(Notification.Action.Builder(Icon.createWithResource(context, act.icon), context.getString(act.label), act.go).build())
            return out.build()
        }
        fun page(layout: Int, tall: Boolean) = RemoteViews(context.packageName, layout).apply {
            setImageViewBitmap(R.id.missed_faces, faces)
            setTextViewText(R.id.missed_name, title); setTextViewText(R.id.missed_line, line)
            // The closed note has one fixed height in Android, so very large letters may only grow there as far as they fit.
            val scale = if (tall) min(context.resources.configuration.fontScale, 1.4f) else min(context.resources.configuration.fontScale, 1.06f)
            val name = if (people.size > 1) 17f else if (tall) 23f else 19f
            setTextViewTextSize(R.id.missed_name, TypedValue.COMPLEX_UNIT_DIP, name * scale)
            setTextViewTextSize(R.id.missed_line, TypedValue.COMPLEX_UNIT_DIP, (if (tall) 14.5f else 13f) * scale)
        }
        val large = page(R.layout.missed_large, true).apply {
            if (acts.isEmpty()) setViewVisibility(R.id.missed_acts, View.GONE)
            for (slot in Slot.entries) {
                val act = acts.find { it.slot == slot }
                if (act == null) setViewVisibility(slot.view, View.GONE)
                // The words come from here, because the phone would read them in its own language and not in that of the app.
                else { setOnClickPendingIntent(slot.view, act.go); setTextViewText(slot.word, context.getString(act.label)) }
            }
        }
        return out.setStyle(Notification.DecoratedCustomViewStyle()).setCustomContentView(page(R.layout.missed_small, false))
            .setCustomHeadsUpContentView(page(R.layout.missed_small, false)).setCustomBigContentView(large).build()
    }

    internal enum class Slot(val view: Int, val word: Int) { Call(R.id.missed_call, R.id.missed_call_word), Chat(R.id.missed_chat, R.id.missed_chat_word), Text(R.id.missed_text, R.id.missed_text_word) }
    private class Act(val slot: Slot, val icon: Int, val label: Int, val go: PendingIntent)

    private fun acts(context: Context, caller: Caller, who: Who?, region: String): List<Act> {
        val number = PhoneNumberUtils.stripSeparators(caller.number)
        if (number.none(Char::isDigit)) return emptyList()
        fun go(code: Int, action: String, data: Uri) = PendingIntent.getActivity(context, code, Intent(context, BackActivity::class.java).setAction(action).setData(data).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), FLAGS)
        // WhatsApp shows only for somebody who surely has it, as everywhere.
        val chat = if (who?.chats != true) null else who.person?.able(Action.Chat)?.let { able -> able.find { tail(it.raw) == tail(number) } ?: able.firstOrNull() }?.let { chatLink(it.raw, region) }
        return listOfNotNull(
            Act(Slot.Call, R.drawable.missed_back, R.string.missed_back, go(32, BackActivity.CALL, Uri.fromParts("tel", number, null))),
            chat?.let { Act(Slot.Chat, R.drawable.missed_chat, R.string.missed_chat, go(33, BackActivity.CHAT, Uri.parse(it))) },
            Act(Slot.Text, R.drawable.missed_text, R.string.missed_text, go(34, BackActivity.TEXT, Uri.fromParts("smsto", number, null))))
    }

    private fun nameOf(context: Context, caller: Caller) = caller.name ?: if (caller.number.isBlank()) context.getString(R.string.hidden_number) else "\u2066${caller.number}\u2069"

    /** Up to three round faces in a green ring, one over the other, and the sign of a missed call on the last one. */
    internal fun picture(context: Context, names: List<String>, faces: List<Bitmap?>): Bitmap? = try {
        val dark = context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val rtl = context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val look = if (dark) Night else Day
        val side = 168f; val step = side * .63f; val rim = 7f
        val out = Bitmap.createBitmap((side + step * (names.size - 1)).roundToInt(), side.toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out); val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun middle(i: Int) = side / 2 + step * if (rtl) names.lastIndex - i else i
        val c = side / 2; val r = c - rim
        names.forEachIndexed { i, name ->
            val x = middle(i)
            paint.color = look.ring; canvas.drawCircle(x, c, c, paint)
            val (ground, ink) = look.ground(name)
            paint.color = ground.toArgb(); canvas.drawCircle(x, c, r, paint)
            val face = faces.getOrNull(i)?.let { if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it }
            if (face != null) {
                val cut = min(face.width, face.height)
                paint.color = Color.BLACK
                paint.shader = BitmapShader(face, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                    setLocalMatrix(Matrix().apply { postTranslate(-face.width / 2f, -face.height / 2f); postScale(2 * r / cut, 2 * r / cut); postTranslate(x, c) })
                }
                canvas.drawCircle(x, c, r, paint); paint.shader = null
            } else {
                // A number has no initials.
                val initials = name.split(' ').filter { it.isNotEmpty() && it[0].isLetter() }.take(2).joinToString("") { it.take(1) }.uppercase()
                paint.color = ink.toArgb(); paint.textAlign = Paint.Align.CENTER; paint.textSize = side * .36f
                if (initials.isNotEmpty()) canvas.drawText(initials, x, c - (paint.ascent() + paint.descent()) / 2, paint) else handset(canvas, x, c, side * .42f, ink.toArgb(), false)
            }
        }
        // On the lower corner that looks away from the other faces.
        val b = side * .2f; val x = middle(names.lastIndex) + (if (rtl) -1 else 1) * (c - b); val y = side - b
        paint.color = if (dark) 0xff232927.toInt() else Color.WHITE; canvas.drawCircle(x, y, b, paint)
        paint.color = RED; canvas.drawCircle(x, y, b - 5f, paint)
        handset(canvas, x, y, b * 1.02f, Color.WHITE, true)
        out
    } catch (_: RuntimeException) { null } catch (_: OutOfMemoryError) { null }

    private fun handset(canvas: Canvas, x: Float, y: Float, size: Float, color: Int, struck: Boolean) {
        val k = size / 24f
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.STROKE; strokeWidth = 2.4f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        canvas.save(); canvas.translate(x - 12 * k, y - 12 * k); canvas.scale(k, k)
        PathParser.createPathFromPathData(HANDSET)?.let { canvas.drawPath(it, line) }
        if (struck) canvas.drawLine(22.4f, 1.6f, 1.6f, 22.4f, line)
        canvas.restore()
    }
    private val Look.ring get() = if (dark) 0xff3f8f68.toInt() else 0xffa9dfc8.toInt()
    private const val RED = 0xffbc3a33.toInt()
    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    private val CATEGORY = if (Build.VERSION.SDK_INT >= 31) Notification.CATEGORY_MISSED_CALL else Notification.CATEGORY_EVENT
    private const val HANDSET = "M22 16.920v3a2 2 0 0 1-2.180 2 19.790 19.790 0 0 1-8.630-3.070 19.500 19.500 0 0 1-6-6 19.790 19.790 0 0 1-3.070-8.670A2 2 0 0 1 4.110 2h3a2 2 0 0 1 2 1.720 12.840 12.840 0 0 0 .7 2.810 2 2 0 0 1-.45 2.110L8.090 9.910a16 16 0 0 0 6 6l1.270-1.270a2 2 0 0 1 2.110-.45 12.840 12.840 0 0 0 2.810.7A2 2 0 0 1 22 16.920z"
}

/** Android tells the phone app how many calls were missed. It then shows nothing of its own, see [Missed]. */
class MissedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelecomManager.ACTION_SHOW_MISSED_CALLS_NOTIFICATION) return
        val count = intent.getIntExtra(TelecomManager.EXTRA_NOTIFICATION_COUNT, 1)
        val number = intent.getStringExtra(TelecomManager.EXTRA_NOTIFICATION_PHONE_NUMBER)
        val wait = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try { Missed.tell(context.applicationContext, count, number) }
            catch (e: Exception) { Log.w("DialFlowMissed", "note failed", e) }
            finally { wait.finish() }
        }
    }
}

/**
 * The buttons of the note. It shows nothing itself. It is an activity, so that Android asks for the lock of the phone
 * before anybody is called, and so that the next app may open from it.
 */
class BackActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val data = intent.data
        if (savedInstanceState == null && data != null) {
            Missed.clear(this)
            when (intent.action) {
                CALL -> if (!launchSafe(Intent(Intent.ACTION_CALL, data))) launchSafe(Intent(this, Home::class.java).setAction(Intent.ACTION_DIAL).setData(data))
                CHAT -> listOf("com.whatsapp", "com.whatsapp.w4b").any { launchSafe(Intent(Intent.ACTION_VIEW, data).setPackage(it)) } || launchSafe(Intent(Intent.ACTION_VIEW, data))
                TEXT -> launchSafe(Intent(Intent.ACTION_SENDTO, data))
            }
        }
        finish()
    }
    companion object { const val CALL = "app.dialflow.BACK_CALL"; const val CHAT = "app.dialflow.BACK_CHAT"; const val TEXT = "app.dialflow.BACK_TEXT" }
}
