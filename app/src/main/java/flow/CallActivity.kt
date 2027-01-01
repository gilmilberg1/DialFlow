package flow

import android.app.KeyguardManager
import android.content.*
import android.hardware.*
import android.net.Uri
import android.os.*
import android.view.WindowManager
import androidx.activity.*
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** What both call screens share: they stand over the lock screen, and an answer that started them comes before any drawing. */
internal fun ComponentActivity.standOver() {
    if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
    else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
}
/** A closing screen does not stand in the way of the next caller. */
internal fun ComponentActivity.leave() { Desk.leaves(this); finishAndRemoveTask() }
/** The answer button of the notification opens the screen, and the screen answers first of all. */
internal fun answerFrom(intent: Intent?) {
    if (intent?.action != CallNotice.ANSWER) return
    val id = intent.getStringExtra(CallNotice.ID) ?: return
    intent.action = null
    if (Desk.board.value.find(id)?.state == LegState.Ringing) Desk.hand?.answer(id)
}

/** Shows [Desk.board] and nothing else. It can be closed, turned or killed without any effect on the call. */
class CallActivity : ComponentActivity(), SensorEventListener, Turn {
    private var covered by mutableStateOf(false)
    private var still by mutableStateOf(false)
    private val sensors by lazy { getSystemService(SensorManager::class.java) }
    private var listening = false

    override fun onCreate(savedInstanceState: Bundle?) {
        answerFrom(intent)
        super.onCreate(savedInstanceState)
        if (Desk.board.value.legs.isEmpty()) return leave()
        standOver()
        volumeControlStream = android.media.AudioManager.STREAM_VOICE_CALL
        enableEdgeToEdge()
        onBackPressedDispatcher.addCallback(this) { if (Desk.board.value.live) moveTaskToBack(true) else close() }
        lifecycleScope.launch { Desk.board.collect { board ->
            if (board.rings) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            listen(board.rings)
            // A missed or declined caller leaves at once. One with an end to show closes through the screen itself.
            if (board.legs.isEmpty()) { delay(260); if (Desk.board.value.legs.isEmpty()) leave() }
        } }
        // For the emulator walk: how long a caller waited for the screen.
        window.decorView.post { android.util.Log.d("DialFlowCall", "screen after ${SystemClock.uptimeMillis() - Desk.added} ms") }
        val prefs = if (unlocked) options.catch { emit(Options()) } else flowOf(Options())
        setContent {
            val options by remember { prefs }.collectAsStateWithLifecycle(Desk.options ?: Options())
            val board by Desk.board.collectAsStateWithLifecycle()
            val dark = when (options.theme) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
            // For the emulator walk: what has really reached the screen, and when.
            LaunchedEffect(board.scene) { withFrameNanos {}; withFrameNanos { android.util.Log.d("DialFlowCall", "drawn=${board.scene} after ${SystemClock.uptimeMillis() - Desk.added} ms") } }
            val view = LocalView.current
            SideEffect { WindowCompat.getInsetsController(window, view).run { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark } }
            CompositionLocalProvider(LocalStill provides still) {
                // A new page when animations were turned on or off since the last caller. What moves and what stands are not the same states.
                FlowTheme(dark) { key(still) { CallScreen(board, Desk.hand, this, covered, options.vibrate) } }
            }
        }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        answerFrom(intent)
    }
    override fun onStart() {
        super.onStart()
        // Asked every time: a screen whose call ended behind another app is still there for the next caller.
        still = android.provider.Settings.Global.getFloat(contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        Desk.stands(this)
    }
    override fun onStop() {
        super.onStop()
        Desk.leaves(this)
        // The end of a call is not worth coming back to.
        if (!Desk.board.value.live) close()
    }
    override fun onDestroy() { listen(false); super.onDestroy() }

    /** Only while someone calls. During a call the service lets Android darken the screen by itself. */
    private fun listen(on: Boolean) {
        if (on == listening) return
        listening = on
        if (!on) { sensors?.unregisterListener(this); covered = false; return }
        sensors?.getDefaultSensor(Sensor.TYPE_PROXIMITY)?.let { sensors?.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
    }
    override fun onSensorChanged(event: SensorEvent) { covered = event.values.firstOrNull()?.let { it < minOf(event.sensor.maximumRange, 5f) } == true }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    /** Runs [work] on an open phone. Someone who changes their mind at the lock leaves everything as it was. */
    private fun opened(work: () -> Unit) {
        val guard = getSystemService(KeyguardManager::class.java)
        if (!guard.isKeyguardLocked) return work()
        guard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() { override fun onDismissSucceeded() = work() })
    }
    private fun leaveFor(intent: Intent): Boolean = launchSafe(intent)

    override fun canPreviewSms() = !getSystemService(KeyguardManager::class.java).isKeyguardLocked
    override fun showReplies(show: () -> Unit) = opened(show)

    override fun chat(leg: Leg) = opened {
        lifecycleScope.launch {
            val incoming = leg.state == LegState.Ringing
            val region = quietly { options.first().region } ?: "IL"
            val saved = if (incoming) replies.first() else null
            val current = if (incoming) Desk.board.value.find(leg.id)?.takeIf { it.state == LegState.Ringing } ?: return@launch else leg
            val person = current.who?.person
            val text = saved?.replyFor(person?.key, getString(R.string.reply_1))
            val line = person?.able(Action.Chat)?.let { able ->
                able.find { tail(it.raw) == tail(current.number) } ?: able.firstOrNull()
            }?.raw ?: current.number
            val link = chatLink(line, region)?.let { chatDraft(it, text) }
            if (incoming) Desk.hand?.decline(current.id)
            val openedChat = link != null && listOf("com.whatsapp", "com.whatsapp.w4b").any {
                leaveFor(Intent(Intent.ACTION_VIEW, link).setPackage(it))
            }
            if (!openedChat) leaveFor(smsDraft(current.number, text))
        }
    }
    override fun message(leg: Leg) = opened {
        if (leg.state == LegState.Ringing) {
            if (Desk.board.value.find(leg.id)?.state != LegState.Ringing) return@opened
            Desk.hand?.decline(leg.id)
        }
        leaveFor(smsDraft(leg.number, null))
    }
    override fun favorites() = opened {
        leaveFor(Intent(this, Home::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        if (!Desk.board.value.live) close()
    }
    override fun redial(leg: Leg) {
        Desk.board.update { it.clear() }
        val line = Uri.fromParts("tel", android.telephony.PhoneNumberUtils.stripSeparators(leg.number), null)
        // Without the right to call, the number at least stands ready on the keypad.
        if (!leaveFor(Intent(Intent.ACTION_CALL, line))) leaveFor(Intent(Intent.ACTION_DIAL, line))
    }
    override fun close() {
        Desk.board.update { it.clear() }
        if (!Desk.board.value.live) leave()
    }
}

/**
 * The call screen without any drawing of our own: a name, and buttons that Android draws. It is used for a day after
 * the other screen has crashed during a call, so that the next call can surely be answered and ended.
 */
class PlainCallActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        answerFrom(intent)
        super.onCreate(savedInstanceState)
        if (!Desk.board.value.live) return leave()
        standOver()
        val space = (24 * resources.displayMetrics.density).toInt()
        val page = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL; gravity = android.view.Gravity.CENTER; setPadding(space, space, space, space); fitsSystemWindows = true }
        fun text(size: Float) = android.widget.TextView(this).apply { textSize = size; gravity = android.view.Gravity.CENTER; setPadding(0, space / 3, 0, space / 3) }.also { page.addView(it) }
        fun button(color: Int?) = android.widget.Button(this).apply {
            textSize = 22f; minHeight = space * 3; isAllCaps = false
            if (color != null) { backgroundTintList = android.content.res.ColorStateList.valueOf(color); setTextColor(android.graphics.Color.WHITE) }
            layoutParams = android.widget.LinearLayout.LayoutParams(-1, -2).apply { topMargin = space / 2 }
        }.also { page.addView(it) }
        val dark = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        page.setBackgroundColor(if (dark) 0xff121514.toInt() else 0xfff5f4ef.toInt())
        val state = text(18f); val name = text(34f)
        listOf(state, name).forEach { it.setTextColor(if (dark) 0xfff2f5f3.toInt() else 0xff0f1214.toInt()) }
        val answer = button(0xff219f50.toInt()); val end = button(0xffd32f2f.toInt()); val speaker = button(null)
        answer.setText(R.string.answer)
        setContentView(page)
        // Only looks, and only once the content is there: Android has nothing to color before that and throws.
        try { WindowCompat.getInsetsController(window, page).run { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark } } catch (_: RuntimeException) {}
        onBackPressedDispatcher.addCallback(this) { moveTaskToBack(true) }
        lifecycleScope.launch { Desk.board.collect { board ->
            val leg = board.front?.takeIf { it.state.live } ?: return@collect leave()
            val rings = leg.state == LegState.Ringing
            name.text = nameOf(leg)
            state.setText(when (leg.state) { LegState.Ringing -> R.string.call_incoming; LegState.Active -> R.string.call_active; LegState.Held -> R.string.call_held; else -> R.string.call_dialing })
            answer.visibility = if (rings || leg.state == LegState.Held) android.view.View.VISIBLE else android.view.View.GONE
            answer.setText(if (rings) R.string.answer else R.string.resume)
            answer.setOnClickListener { if (rings) Desk.hand?.answer(leg.id) else Desk.hand?.hold(leg.id, false) }
            end.setText(if (rings) R.string.decline else R.string.hang_up)
            end.setOnClickListener { if (rings) Desk.hand?.decline(leg.id) else Desk.hand?.hangUp(leg.id) }
            val loud = board.sound.current?.kind == WayKind.Speaker
            speaker.visibility = if (rings) android.view.View.GONE else android.view.View.VISIBLE
            speaker.setText(if (loud) R.string.speaker_on else R.string.speaker)
            speaker.setOnClickListener { (if (loud) board.sound.quiet else board.sound.of(WayKind.Speaker).firstOrNull())?.let { Desk.hand?.route(it) } }
        } }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); answerFrom(intent) }
    override fun onStart() { super.onStart(); Desk.stands(this) }
    override fun onStop() { super.onStop(); Desk.leaves(this) }
}
