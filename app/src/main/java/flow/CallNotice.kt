package flow

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.*
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Log
import androidx.compose.ui.graphics.asAndroidBitmap

/**
 * The notification of a call. It is the first thing a caller gets, before any screen, and it can answer and end a call
 * without one. Android draws it, so it works when our own drawing does not.
 */
class CallNotice(private val service: Service) {
    private val manager = service.getSystemService(NotificationManager::class.java)
    private var shown = false
    private var last: List<Any?>? = null

    init {
        try {
            // Android itself rings and vibrates for a call. A sound here would be a second one.
            manager.createNotificationChannels(listOf(
                NotificationChannel(RINGING, service.getString(R.string.channel_incoming), NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(TALKING, service.getString(R.string.channel_ongoing), NotificationManager.IMPORTANCE_LOW)
            ).onEach { it.setSound(null, null); it.enableVibration(false); it.setShowBadge(false); it.lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
        } catch (e: RuntimeException) { Log.w("DialFlowCall", "channels failed", e) }
    }

    /** Whether a caller can really show at the top of the screen. */
    fun heard() = manager.areNotificationsEnabled() && (manager.getNotificationChannel(RINGING)?.importance ?: 0) >= NotificationManager.IMPORTANCE_HIGH

    /** With [bubble] a caller stands at the top of the screen, otherwise the notification only waits in the list. */
    fun show(board: Board, bubble: Bubble) {
        val leg = board.front
        if (leg == null || !leg.state.live) return clear()
        val ringing = leg.state == LegState.Ringing
        // A change of sound or of a button is no news here.
        val loud = ringing && bubble.up && !Desk.open.value
        val window = loud && bubble.requestWindow
        val news = listOf(loud, window, leg.id, leg.state, leg.since, service.nameOf(leg), leg.who?.face, board.other?.id, board.other?.state)
        if (news == last) return
        // Our own drawing of the notification may be refused. A plain one with the same buttons follows then.
        for (rich in listOf(true, false)) {
            try { post(if (loud) INCOMING else ONGOING, build(board, leg, ringing, loud, window, rich)); last = news; return }
            catch (e: RuntimeException) { Log.w("DialFlowCall", "notification failed, rich $rich", e) }
        }
    }

    private fun post(id: Int, notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= 29) service.startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL) else service.startForeground(id, notification)
        } catch (e: RuntimeException) {
            Log.w("DialFlowCall", "foreground refused", e)
            manager.notify(id, notification)
        }
        // Only one of the two stands at a time. Each has its own number, so the bubble comes as a new one and leaves as a whole.
        manager.cancel(if (id == INCOMING) ONGOING else INCOMING)
        shown = true
    }

    private fun build(board: Board, leg: Leg, ringing: Boolean, loud: Boolean, window: Boolean, rich: Boolean): Notification {
        val name = service.nameOf(leg)
        val screen = PendingIntent.getActivity(service, 1, screen(service), FLAGS)
        val answer = PendingIntent.getActivity(service, 2, screen(service).setAction(ANSWER).putExtra(ID, leg.id), FLAGS)
        val end = PendingIntent.getBroadcast(service, 3, Intent(service, CallReceiver::class.java).setAction(if (ringing) DECLINE else END).putExtra(ID, leg.id), FLAGS)
        val look = Icon.createWithResource(service, R.drawable.call_mark)
        val since = leg.since.takeIf { it > 0 && leg.state == LegState.Active }
        val out = Notification.Builder(service, if (loud) RINGING else TALKING)
            .setSmallIcon(look).setContentTitle(name).setContentText(service.lineOf(board, leg)).setContentIntent(screen)
            .setCategory(Notification.CATEGORY_CALL).setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PUBLIC)
            .setColor(0xff219f50.toInt()).setShowWhen(since != null).setUsesChronometer(since != null)
        since?.let { out.setWhen(it) }
        if (Build.VERSION.SDK_INT >= 31) out.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        // Lights the screen of a locked phone. On a phone in use Android shows the notification at the top instead.
        if (window) out.setFullScreenIntent(screen, true)
        val face = if (rich) leg.who?.face?.asAndroidBitmap()?.let { round(it) } else null
        if (rich && Build.VERSION.SDK_INT >= 31) {
            val person = android.app.Person.Builder().setName(name).setImportant(true).apply { if (face != null) setIcon(Icon.createWithBitmap(face)) }.build()
            out.setStyle(if (ringing) Notification.CallStyle.forIncomingCall(person, end, answer) else Notification.CallStyle.forOngoingCall(person, end))
        } else {
            if (face != null) out.setLargeIcon(face)
            fun act(icon: Int, text: Int, intent: PendingIntent) = out.addAction(Notification.Action.Builder(Icon.createWithResource(service, icon), service.getString(text), intent).build())
            if (ringing) act(R.drawable.call_mark, R.string.answer, answer)
            act(R.drawable.call_end, if (ringing) R.string.decline else R.string.hang_up, end)
        }
        return out.build()
    }

    fun clear() {
        last = null
        if (!shown) return
        shown = false
        service.stopForeground(Service.STOP_FOREGROUND_REMOVE)
        manager.cancel(INCOMING)
        manager.cancel(ONGOING)
    }

    private fun round(source: Bitmap): Bitmap? = try {
        val side = minOf(source.width, source.height)
        val out = Bitmap.createBitmap(ICON, ICON, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val canvas = Canvas(out)
        canvas.drawCircle(ICON / 2f, ICON / 2f, ICON / 2f, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        val soft = if (Build.VERSION.SDK_INT >= 26 && source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source
        canvas.drawBitmap(soft, Rect((source.width - side) / 2, (source.height - side) / 2, (source.width + side) / 2, (source.height + side) / 2), Rect(0, 0, ICON, ICON), paint)
        out
    } catch (_: RuntimeException) { null } catch (_: OutOfMemoryError) { null }

    companion object {
        const val ANSWER = "app.dialflow.ANSWER"
        const val DECLINE = "app.dialflow.DECLINE"
        const val END = "app.dialflow.END"
        const val ID = "call"
        private const val RINGING = "incoming"
        private const val TALKING = "ongoing"
        private const val INCOMING = 71
        private const val ONGOING = 72
        private const val ICON = 192
        private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        fun screen(context: Context): Intent = Intent(context, if (Crash.recent(context)) PlainCallActivity::class.java else CallActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
    }
}

/** The two buttons of the notification that need no screen. */
class CallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == MISSED_SEEN) return Missed.clear(context)
        val id = intent.getStringExtra(CallNotice.ID) ?: return
        when (intent.action) {
            CallNotice.DECLINE -> Desk.hand?.decline(id)
            CallNotice.END -> Desk.hand?.hangUp(id)
        }
    }
    companion object { /** The note about missed calls was swiped away. */ const val MISSED_SEEN = "app.dialflow.MISSED_SEEN" }
}

private fun Context.lineOf(board: Board, leg: Leg): String {
    val state = getString(when (leg.state) {
        LegState.Ringing -> R.string.call_incoming
        LegState.Held -> R.string.call_held
        LegState.Active -> R.string.call_active
        else -> R.string.call_dialing
    })
    return listOfNotNull(state, board.other?.let { nameOf(it) }).joinToString(" \u2022 ")
}
