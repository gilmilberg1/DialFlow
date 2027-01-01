package flow

import android.annotation.SuppressLint
import android.content.*
import android.net.Uri
import android.os.*
import android.telecom.*
import android.util.Log
import androidx.annotation.RequiresApi
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.math.max

/** The one place where the calls of this moment are kept. The service writes, screens and notifications read. */
object Desk {
    val board = MutableStateFlow(Board())
    /** Present while Android has the service bound. Without it a button has nobody to ask and does nothing. */
    @Volatile var hand: Hand? = null
    /** When the newest call came. */
    @Volatile var added = 0L
    /** The call screen is in front. */
    val open = MutableStateFlow(false)
    /** The owner's choices, read when the first call comes, so that the first picture of the screen has the right theme. */
    @Volatile var options: Options? = null
    private var screen: Any? = null
    /** Two screens can overlap for a moment, one that closes and the one of the next call. Only the newest one counts. */
    fun stands(who: Any) { screen = who; open.value = true }
    fun leaves(who: Any) { if (screen === who) { screen = null; open.value = false } }
}

private const val TAG = "DialFlowCall"

/**
 * The full dialer. Android binds this service only while DialFlow is the phone's default phone app.
 *
 * Rules that keep a call from being lost:
 * - Android rings and vibrates by itself, this service never takes that over.
 * - Every step stands alone ([step]). A failing notification does not stop the screen, a failing lookup stops nothing.
 * - Nothing is awaited before the caller is shown.
 * - If this process dies in the middle of a call, Android goes on with the phone's own dialer, and [Crash] makes the
 *   next call use a screen without any drawing until the cause is gone.
 */
class CallService : InCallService(), Hand {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, e -> Log.w(TAG, "side work failed", e) })
    private val calls = linkedMapOf<String, Call>()
    private val lookups = mutableMapOf<String, Job>()
    private var last = 0
    private var next: String? = null
    private lateinit var notice: CallNotice
    private val bubble = Bubble()
    private var float: FloatWindow? = null
    private var floating: Job? = null
    /** Callers who have begun to ring. Android may announce a call before it does. */
    private val rung = mutableSetOf<String>()
    private var dark: PowerManager.WakeLock? = null
    private var region = "IL"
    @SuppressLint("NewApi") private var ends: List<CallEndpoint> = emptyList()

    private inline fun step(name: String, work: () -> Unit) { try { work() } catch (e: Exception) { Log.w(TAG, "$name failed", e) } }
    private val board get() = Desk.board.value

    override fun onCreate() {
        super.onCreate()
        step("crash guard") { Crash.watch(this) }
        notice = CallNotice(this)
        step("sensor") {
            val power = getSystemService(PowerManager::class.java)
            if (power.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK))
                dark = power.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "DialFlow:call").apply { setReferenceCounted(false) }
        }
        scope.launch { Desk.open.drop(1).collect { open -> step("bubble") {
            if (open) bubble.opened() else if (board.rings) bubble.left(getSystemService(PowerManager::class.java).isInteractive)
            if (board.live) { Log.d(TAG, "open=$open bubble=${bubble.up}"); notice.show(board, bubble) }
            float()
        } } }
        scope.launch { quietly { if (unlocked) options.first().let { region = it.region; Desk.options = it } } }
    }

    // The binder is Android's own. It must never be null, so this only listens.
    override fun onBind(intent: Intent?): IBinder? = super.onBind(intent).also { Desk.hand = this }

    override fun onUnbind(intent: Intent?): Boolean {
        close()
        return super.onUnbind(intent)
    }
    override fun onDestroy() {
        close()
        scope.cancel()
        super.onDestroy()
    }
    private fun close() {
        if (Desk.hand === this) Desk.hand = null
        step("release") { dim(false) }
        step("float") { floating?.cancel(); float?.close() }
        calls.clear()
        // Calls that are gone without a word leave no screen behind. One that has just ended may still show its end.
        Desk.board.update { b -> b.copy(legs = b.legs.filter { !it.state.live }) }
        step("notice") { notice.clear() }
    }

    private val events = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) = read(call)
        override fun onDetailsChanged(call: Call, details: Call.Details) = read(call)
        override fun onParentChanged(call: Call, parent: Call?) = all()
        override fun onChildrenChanged(call: Call, children: MutableList<Call>?) = all()
        override fun onConferenceableCallsChanged(call: Call, others: MutableList<Call>?) = read(call)
        override fun onPostDialWait(call: Call, remaining: String?) {
            idOf(call)?.let { id -> board.find(id)?.let { show(board.put(it.copy(digits = remaining?.takeIf(String::isNotEmpty)))) } }
        }
        override fun onCallDestroyed(call: Call) = gone(call)
    }

    private fun idOf(call: Call) = calls.entries.find { it.value == call }?.key

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        Desk.hand = this
        Desk.added = SystemClock.uptimeMillis()
        val id = "call${++last}-${SystemClock.elapsedRealtime()}"
        calls[id] = call
        step("listen") { call.registerCallback(events) }
        read(call)
        // Before the screen, so that name and picture are there when it draws itself for the first time. Nothing waits for it.
        look(id, call)
        step("screen") { bring() }
        step("missed") { Missed.door(this) }
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        gone(call)
    }

    private fun gone(call: Call) {
        val id = idOf(call) ?: return
        step("listen") { call.unregisterCallback(events) }
        // The last word about why it ended comes with the details.
        step("end") { Desk.board.update { it.put(leg(id, call)) } }
        calls -= id
        rung -= id
        lookups.remove(id)?.cancel()
        step("missed") { Missed.renew(this) }
        show(board.drop(id, System.currentTimeMillis()))
        if (next == id) next = null
    }

    private fun all() = calls.values.toList().forEach(::read)

    /** One call changed. If its details cannot be read, it is still shown with its state. */
    private fun read(call: Call) {
        val id = idOf(call) ?: return
        val leg = try { leg(id, call) } catch (e: Exception) {
            Log.w(TAG, "details failed", e)
            (board.find(id) ?: Leg(id, LegState.Ringing, shown = Shown.Unknown, incoming = true)).copy(state = stateOf(call))
        }
        if (leg.state == LegState.Ringing && rung.add(id)) {
            step("bubble") { bubble.rang(Desk.open.value, asleep()) }
            scope.launch { delay(Bubble.WAIT_MS); step("bubble") { missing(id) } }
        }
        // Someone who joined a conference is a name in it and no longer a call of their own.
        if (runCatching { call.parent }.getOrNull() != null) show(board.copy(legs = board.legs.filter { it.id != id }))
        else show(board.put(leg))
    }

    @Suppress("DEPRECATION")
    private fun stateOf(call: Call) = when (call.state) {
        Call.STATE_RINGING, Call.STATE_SIMULATED_RINGING -> LegState.Ringing
        Call.STATE_SELECT_PHONE_ACCOUNT -> LegState.Choosing
        Call.STATE_ACTIVE, Call.STATE_AUDIO_PROCESSING -> LegState.Active
        Call.STATE_HOLDING -> LegState.Held
        Call.STATE_DISCONNECTING -> LegState.Ending
        // Telecom still announces the removal. Until then the call is on its way out.
        Call.STATE_DISCONNECTED -> LegState.Ending
        else -> LegState.Dialing
    }

    private fun leg(id: String, call: Call): Leg {
        val d = call.details
        val old = board.find(id)
        val state = stateOf(call)
        val handle: Uri? = d?.handle
        val number = handle?.takeIf { it.scheme == "tel" || it.scheme == "sip" }?.schemeSpecificPart.orEmpty()
        val shown = when {
            handle?.scheme == "voicemail" -> Shown.Voicemail
            d?.handlePresentation == TelecomManager.PRESENTATION_RESTRICTED -> Shown.Hidden
            d?.handlePresentation == TelecomManager.PRESENTATION_PAYPHONE -> Shown.Payphone
            number.isEmpty() -> Shown.Unknown
            else -> Shown.Number
        }
        val can = buildSet {
            if (d != null) {
                if (d.can(Call.Details.CAPABILITY_HOLD)) add(Can.Hold)
                if (d.can(Call.Details.CAPABILITY_MUTE)) add(Can.Mute)
                if (d.can(Call.Details.CAPABILITY_RESPOND_VIA_TEXT)) add(Can.Message)
                if (d.can(Call.Details.CAPABILITY_MERGE_CONFERENCE) || call.conferenceableCalls.isNotEmpty()) add(Can.Merge)
                if (d.extras?.getBoolean(Connection.EXTRA_ANSWERING_DROPS_FG_CALL) == true) add(Can.Drop)
            }
        }
        val cause = d?.disconnectCause
        val finish = when (cause?.code) {
            DisconnectCause.BUSY -> Finish.Busy
            DisconnectCause.ERROR, DisconnectCause.RESTRICTED, DisconnectCause.CONNECTION_MANAGER_NOT_SUPPORTED -> Finish.Failed
            DisconnectCause.MISSED -> Finish.Missed
            DisconnectCause.REJECTED -> Finish.Declined
            else -> Finish.Normal
        }
        return Leg(id, state, dressed(number), shown, old?.who ?: named(d), old?.incoming ?: (state == LegState.Ringing),
            since = d?.connectTimeMillis?.takeIf { it > 0 && state != LegState.Ringing } ?: 0, sim = old?.sim ?: simOf(d?.accountHandle), can = can, finish = finish,
            note = cause?.label?.toString()?.takeIf { it.isNotBlank() && finish == Finish.Failed },
            members = call.children.map { child -> memberName(child) }, digits = old?.digits)
    }

    private val names = java.util.WeakHashMap<Call, String>()
    private fun memberName(call: Call) = names[call] ?: named(call.details)?.name ?: call.details?.handle?.schemeSpecificPart?.let(::dressed).orEmpty()

    /** What the network or Android itself sent along. It stands until our own lookup knows better, or for good if that fails. */
    private fun named(d: Call.Details?): Who? {
        if (d == null) return null
        val contact = if (Build.VERSION.SDK_INT >= 30) d.contactDisplayName else null
        val network = d.callerDisplayName?.takeIf { d.callerDisplayNamePresentation == TelecomManager.PRESENTATION_ALLOWED }
        return listOf(contact, network).firstOrNull { !it.isNullOrBlank() }?.let { Who(it) }
    }

    private fun dressed(number: String) = if (number.isEmpty()) "" else
        runCatching { android.telephony.PhoneNumberUtils.formatNumber(number, region) }.getOrNull() ?: number

    /** "SIM 1", counted in the order in which the phone lists its cards. */
    private fun simOf(handle: PhoneAccountHandle?): String? {
        val id = handle?.let { it.componentName.flattenToString() + "|" + it.id } ?: return null
        val at = DeviceSims(this).list().indexOfFirst { it.id == id }
        return if (at < 0) null else "SIM ${at + 1}"
    }

    private fun look(id: String, call: Call) {
        val number = runCatching { call.details?.handle?.takeIf { it.scheme == "tel" }?.schemeSpecificPart }.getOrNull() ?: return
        lookups[id] = scope.launch {
            CallerLookup(this@CallService).find(number) { who ->
                names[call] = who.name
                show(board.known(id, who))
                if (board.find(id) == null) all()
            }
        }
    }

    /** Everything that follows from a change, in the order of its importance. */
    private fun show(now: Board) {
        Desk.board.value = now
        // States only, never a name or a number.
        if (Log.isLoggable(TAG, Log.DEBUG)) Log.d(TAG, "scene=${now.scene} legs=${now.legs.joinToString(",") { it.state.name }} route=${now.sound.current?.kind} muted=${now.sound.muted} bubble=${bubble.up}")
        next?.let { id ->
            if (now.find(id)?.state != LegState.Ringing) next = null
            else if (now.freeFor(id)) { next = null; answer(id) }
        }
        step("notice") { notice.show(now, bubble) }
        step("sensor") { dim(now.dark) }
        step("float") { float() }
    }

    /** The bubble over other apps, see [FloatWindow]. It comes a moment late, so that it never flashes before a call screen that is just opening. */
    private fun float() {
        if (!FloatWindow.wanted(board, Desk.open.value)) { floating?.cancel(); floating = null; float?.show(false); return }
        if (floating?.isActive == true || FloatWindow.up.value) return
        floating = scope.launch {
            delay(max(350L, Desk.added + 2000 - SystemClock.uptimeMillis()))
            if (!unlocked || !FloatWindow.allowed(this@CallService) || Crash.recent(this@CallService) || quietly { store.data.first()[FLOAT] } == false) return@launch
            if (FloatWindow.wanted(board, Desk.open.value)) step("float") { (float ?: FloatWindow(this@CallService).also { float = it }).show(true); Log.d(TAG, "float=up") }
        }
    }

    @SuppressLint("WakelockTimeout") // Held exactly as long as a call is at the ear.
    private fun dim(on: Boolean) {
        val lock = dark ?: return
        if (on && !lock.isHeld) lock.acquire()
        else if (!on && lock.isHeld) lock.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
    }

    private fun asleep() = !getSystemService(PowerManager::class.java).isInteractive || getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked

    /** Every call opens its screen at once, whatever is on the phone. Android lets the phone app do that from the background. */
    private fun bring() { if (!Desk.open.value) startActivity(CallNotice.screen(this)) }

    /** Should a phone refuse the screen all the same, the caller comes as a bubble, and the screen gets a second try. */
    private fun missing(id: String) {
        if (Desk.open.value || board.find(id)?.state != LegState.Ringing || !bubble.late()) return
        Log.w(TAG, "the screen did not come up")
        notice.show(board, bubble)
        bring()
    }

    override fun onBringToForeground(showDialpad: Boolean) = step("screen") { startActivity(CallNotice.screen(this)) }

    // Sound. From Android 14 on routes are endpoints with names, before that a mask.
    @Suppress("DEPRECATION")
    @Deprecated("Replaced by endpoints on Android 14")
    override fun onCallAudioStateChanged(state: CallAudioState?) {
        if (Build.VERSION.SDK_INT >= 34 || state == null) return
        step("sound") {
            val plain = listOf(CallAudioState.ROUTE_EARPIECE to WayKind.Ear, CallAudioState.ROUTE_WIRED_HEADSET to WayKind.Wired, CallAudioState.ROUTE_SPEAKER to WayKind.Speaker)
                .filter { state.supportedRouteMask and it.first != 0 }.map { Way("${it.first}", it.second) }
            val blue = if (Build.VERSION.SDK_INT >= 28) state.supportedBluetoothDevices.map { device ->
                Way("bt:${device.address}", WayKind.Bluetooth, nameOf(device))
            } else emptyList()
            val any = blue.ifEmpty { if (state.supportedRouteMask and CallAudioState.ROUTE_BLUETOOTH != 0) listOf(Way("${CallAudioState.ROUTE_BLUETOOTH}", WayKind.Bluetooth)) else emptyList() }
            val now = if (state.route != CallAudioState.ROUTE_BLUETOOTH) "${state.route}"
                else (if (Build.VERSION.SDK_INT >= 28) state.activeBluetoothDevice?.address?.let { "bt:$it" } else null) ?: any.firstOrNull()?.id
            show(board.copy(sound = Sound(plain + any, now, state.isMuted)))
        }
    }

    /** Before Android 14 the name needs a permission that is not worth asking for. Without it the button just says Bluetooth. */
    @SuppressLint("MissingPermission")
    private fun nameOf(device: android.bluetooth.BluetoothDevice) = try { device.name.orEmpty() } catch (_: SecurityException) { "" }

    @RequiresApi(34) override fun onAvailableCallEndpointsChanged(available: MutableList<CallEndpoint>) = step("sound") {
        ends = available
        show(board.copy(sound = board.sound.copy(ways = available.map { Way(it.identifier.toString(), it.kind, it.endpointName.toString()) })))
    }
    @RequiresApi(34) override fun onCallEndpointChanged(point: CallEndpoint) = step("sound") {
        val way = Way(point.identifier.toString(), point.kind, point.endpointName.toString())
        val ways = board.sound.ways
        show(board.copy(sound = board.sound.copy(ways = if (ways.any { it.id == way.id }) ways else ways + way, now = way.id)))
    }
    @RequiresApi(34) override fun onMuteStateChanged(muted: Boolean) = step("sound") { show(board.copy(sound = board.sound.copy(muted = muted))) }

    private val CallEndpoint.kind @RequiresApi(34) get() = when (endpointType) {
        CallEndpoint.TYPE_EARPIECE -> WayKind.Ear
        CallEndpoint.TYPE_SPEAKER -> WayKind.Speaker
        CallEndpoint.TYPE_BLUETOOTH -> WayKind.Bluetooth
        CallEndpoint.TYPE_WIRED_HEADSET -> WayKind.Wired
        else -> WayKind.Other
    }

    // The buttons.
    override fun answer(id: String) = step("answer") { calls[id]?.answer(VideoProfile.STATE_AUDIO_ONLY) }

    override fun endAndAnswer(id: String) = step("end and answer") {
        if (board.freeFor(id)) return@step answer(id)
        next = id
        board.legs.filter { it.id != id && it.state in listOf(LegState.Dialing, LegState.Active) }.forEach { hangUp(it.id) }
        // The network may never confirm the end. The caller who waits is answered anyway.
        scope.launch { delay(3000); if (next == id) { next = null; answer(id) } }
    }
    override fun decline(id: String, text: String?) = step("decline") {
        val call = calls[id] ?: return@step
        if (stateOf(call) == LegState.Ringing) call.reject(text != null, text)
    }
    override fun hangUp(id: String) = step("hang up") { calls[id]?.disconnect() }
    override fun hold(id: String, on: Boolean) = step("hold") { calls[id]?.let { if (on) it.hold() else it.unhold() } }
    // Android puts the active call on hold by itself when the other one is resumed.
    override fun swap() = step("swap") { board.legs.find { it.state == LegState.Held }?.let { calls[it.id]?.unhold() } }
    override fun merge() = step("merge") {
        val pair = board.legs.filter { it.state == LegState.Active || it.state == LegState.Held }.mapNotNull { calls[it.id] }
        for (call in pair) {
            val other = call.conferenceableCalls.firstOrNull { it in pair } ?: continue
            return@step call.conference(other)
        }
        pair.firstOrNull { it.details?.can(Call.Details.CAPABILITY_MERGE_CONFERENCE) == true }?.mergeConference()
    }
    override fun mute(on: Boolean) = step("mute") { setMuted(on) }
    @Suppress("DEPRECATION")
    override fun route(way: Way) = step("route") {
        if (Build.VERSION.SDK_INT >= 34) {
            val point = ends.find { it.identifier.toString() == way.id } ?: return@step
            requestCallEndpointChange(point, mainExecutor, object : OutcomeReceiver<Void, CallEndpointException> {
                override fun onResult(result: Void?) = Unit
                override fun onError(error: CallEndpointException) { Log.w(TAG, "route refused: ${error.code}") }
            })
        } else if (way.id.startsWith("bt:")) {
            if (Build.VERSION.SDK_INT >= 28) callAudioState?.supportedBluetoothDevices?.find { "bt:${it.address}" == way.id }?.let(::requestBluetoothAudio)
        } else setAudioRoute(way.id.toInt())
    }
    private fun speaking() = board.legs.find { it.state == LegState.Active || it.state == LegState.Dialing }?.let { calls[it.id] }
    override fun tone(key: Char) = step("tone") { speaking()?.playDtmfTone(key) }
    override fun toneOff() = step("tone") { speaking()?.stopDtmfTone() }
    override fun digits(id: String, send: Boolean) = step("digits") {
        calls[id]?.postDialContinue(send)
        board.find(id)?.let { show(board.copy(legs = board.legs.map { l -> if (l.id == id) l.copy(digits = null) else l })) }
    }
    @SuppressLint("MissingPermission") // The phone role brings it. Without it the list is empty and the call is ended below.
    private fun accounts(call: Call): List<PhoneAccountHandle> {
        @Suppress("DEPRECATION")
        val offered = runCatching { call.details?.intentExtras?.getParcelableArrayList<PhoneAccountHandle>(Call.AVAILABLE_PHONE_ACCOUNTS) }.getOrNull()
        return if (!offered.isNullOrEmpty()) offered else getSystemService(TelecomManager::class.java)?.callCapablePhoneAccounts.orEmpty()
    }
    override fun sims(id: String): List<Sim> = try {
        val telecom = getSystemService(TelecomManager::class.java)
        calls[id]?.let(::accounts).orEmpty().mapIndexed { i, handle ->
            Sim(handle.componentName.flattenToString() + "|" + handle.id, telecom?.getPhoneAccount(handle)?.label?.toString()?.takeIf { it.isNotBlank() } ?: "SIM ${i + 1}")
        }
    } catch (e: Exception) { Log.w(TAG, "accounts failed", e); emptyList() }
    override fun choose(id: String, sim: String?) = step("choose") {
        val call = calls[id] ?: return@step
        val handle = accounts(call).find { it.componentName.flattenToString() + "|" + it.id == sim }
        if (handle == null) call.disconnect() else call.phoneAccountSelected(handle, false)
    }
}

/** Remembers that the call screen has crashed, where it can be read even before the phone is unlocked. */
object Crash {
    private const val DAY = 24 * 3600_000L
    private var watching = false
    private fun notes(context: Context) = context.createDeviceProtectedStorageContext().getSharedPreferences("calls", Context.MODE_PRIVATE)
    private fun build(context: Context) = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime

    @SuppressLint("ApplySharedPref") // The process is about to die.
    fun watch(context: Context) {
        if (watching) return
        watching = true
        val app = context.applicationContext
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try { if (Desk.board.value.live) notes(app).edit().putLong("at", System.currentTimeMillis()).putLong("build", build(app)).commit() } catch (_: Throwable) {}
            before?.uncaughtException(thread, error)
        }
    }
    /** For a day, or until the next version, calls use the plain screen. */
    fun recent(context: Context): Boolean = try {
        val at = notes(context).getLong("at", 0)
        System.currentTimeMillis() - at in 0..DAY && notes(context).getLong("build", 0) == build(context)
    } catch (_: Exception) { false }
}
