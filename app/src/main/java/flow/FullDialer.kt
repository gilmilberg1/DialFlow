package flow

import android.Manifest
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.telecom.TelecomManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.compose.*
import kotlinx.coroutines.*

/**
 * The switch between the phone's own dialer and ours. Android alone decides who the phone app is, so nothing is stored
 * here: the switch shows what Android says.
 *
 * While it is off, the part of the app that offers to be a phone app ([door]) does not exist for Android. Nothing on the
 * phone can notice that DialFlow could be one. Turning it on opens the door and lets Android ask. Turning it off closes
 * the door, and Android gives the role back to the phone's own dialer.
 */
class PhoneRole(private val context: Context) {
    private val telecom = context.getSystemService(TelecomManager::class.java)
    private val door = ComponentName(context, "flow.PhoneDoor")

    fun ours() = try { telecom?.defaultDialerPackage == context.packageName } catch (_: RuntimeException) { false }
    fun possible() = context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
    private fun open(on: Boolean) = context.packageManager.setComponentEnabledSetting(door,
        if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)

    /** Android's own question. */
    fun question(): Intent {
        open(true)
        return if (Build.VERSION.SDK_INT >= 29) context.getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_DIALER)
        else @Suppress("DEPRECATION") Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, context.packageName)
    }
    /** After a no, or after going back in the phone's settings, the door closes again. */
    fun settle() { runCatching { if (context.packageManager.getComponentEnabledSetting(door) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED && !ours()) open(false) } }
    /** Never during a call: whoever is on the line would lose the screen. */
    suspend fun giveBack(): Boolean {
        if (Desk.board.value.live) return false
        runCatching { open(false) }
        repeat(20) { if (!ours()) return true; delay(150) }
        return !ours()
    }
    val settings get() = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
    val details get() = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    fun heard() = context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    val notices get() = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
}

/** The phone's own dialer, for what must stay with it: emergency numbers and service codes. */
fun Context.ownDialer(): String? = try {
    val telecom = getSystemService(TelecomManager::class.java)
    if (telecom?.defaultDialerPackage != packageName) null else if (Build.VERSION.SDK_INT >= 29) telecom.systemDialerPackage else null
} catch (_: RuntimeException) { null }

private enum class Asking { On, Refused, Off }

/** The row of the switch with its warning, for the calls card of the settings page. */
@Composable
fun FullDialer() {
    val look = LocalLook.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val role = remember { PhoneRole(context.applicationContext) }
    if (!remember { role.possible() }) return
    var on by remember { mutableStateOf(role.ours()) }
    var heard by remember { mutableStateOf(role.heard()) }
    // The steps have to be there still when the owner comes back from the phone's settings.
    var asking by rememberSaveable { mutableStateOf<Asking?>(null) }
    var away by rememberSaveable { mutableStateOf(false) }
    var back by rememberSaveable { mutableStateOf(false) }
    // What comes once the sheet has gone down, so that Android's question never cuts it off.
    var next by remember { mutableStateOf<(() -> Unit)?>(null) }
    var waiting by remember { mutableStateOf(false) }
    val notices = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { heard = role.heard() }
    val answer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        waiting = false
        on = role.ours()
        if (!on) { role.settle(); away = false; back = false; asking = Asking.Refused }
        else if (!role.heard() && Build.VERSION.SDK_INT >= 33) notices.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    // The phone's settings can change the role as well.
    LifecycleResumeEffect(role) {
        on = role.ours(); heard = role.heard()
        if (!waiting) role.settle()
        if (away) { away = false; back = true }
        if (on && asking == Asking.Refused) asking = null
        onPauseOrDispose {}
    }
    // Whoever is on the line would lose the screen, so nothing changes during a call.
    val board by Desk.board.collectAsStateWithLifecycle()
    val free = !board.live
    // The owner of the phone knows its dialer by the name of its maker.
    val maker = stringResource(if (Build.MANUFACTURER.equals("samsung", true)) R.string.maker_samsung else R.string.maker_any)
    fun turnOn() {
        waiting = true
        try { answer.launch(role.question()) } catch (_: RuntimeException) { waiting = false; role.settle(); away = false; back = false; asking = Asking.Refused }
    }
    fun gone() { asking = null; next?.let { next = null; it() } }
    fun turnOff() { scope.launch { on = false; if (!role.giveBack()) { on = role.ours(); asking = Asking.Off } } }

    val source = remember { MutableInteractionSource() }
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).toggleable(on, source, null, free, androidx.compose.ui.semantics.Role.Switch) { if (it) asking = Asking.On else turnOff() },
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(top = 8.dp, bottom = 6.dp)) {
                Text(stringResource(R.string.full_dialer), fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
                Text(if (free) stringResource(R.string.full_dialer_line, maker) else stringResource(R.string.full_busy), color = look.muted, fontSize = 12.5.sp, lineHeight = 17.sp)
            }
            // On while Android asks, and it glides back when the answer is no.
            Toggle(on || waiting)
        }
        val shape = RoundedCornerShape(11.dp)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp).background(if (look.dark) Color(0xff2b2519) else Color(0xfffdf7ec), shape).border(1.dp, if (look.dark) Color(0xff453a26) else Color(0xfff3e3c8), shape)
            .padding(horizontal = 12.dp, vertical = 11.dp), Arrangement.spacedBy(10.dp)) {
            Icon(CallGlyphs.info, null, Modifier.padding(top = 2.dp).size(16.dp), tint = if (look.dark) Color(0xffe0ac66) else Color(0xffb9803a))
            Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                val ink = if (look.dark) Color(0xffe5d5b8) else Color(0xff5d4a2f)
                Text(stringResource(R.string.full_dialer_warn, maker), color = ink, fontSize = 13.sp, lineHeight = 18.sp)
                Text(stringResource(R.string.full_dialer_back, maker), color = if (look.dark) Color(0xfff3e6cd) else Color(0xff4a3a22), fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
            }
        }
        AnimatedVisibility(on && !heard) {
            Column(Modifier.padding(top = 8.dp)) {
                Text(stringResource(R.string.full_quiet), color = look.danger, fontSize = 13.sp, lineHeight = 18.sp)
                TextAction(stringResource(R.string.full_quiet_open), strong = true) { context.launchSafe(role.notices) }
            }
        }
    }
    when (asking) {
        null -> Unit
        Asking.On -> Tray(stringResource(R.string.full_on_title), ::gone) { leave ->
            listOf(R.string.full_on_1, R.string.full_on_2, R.string.full_on_3).forEach { Step(stringResource(it)) }
            Step(stringResource(R.string.full_dialer_warn, maker))
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), Arrangement.spacedBy(12.dp)) {
                Block(stringResource(R.string.full_on_go), Modifier.weight(1f), look.leaf) { next = ::turnOn; leave() }
                Block(stringResource(R.string.cancel), Modifier.weight(1f), onClick = leave)
            }
        }
        Asking.Refused -> Tray(stringResource(R.string.full_refused_title), ::gone) { leave ->
            Barred(back, { away = true; context.launchSafe(role.details) }, { next = ::turnOn; leave() }, leave)
        }
        Asking.Off -> Last(R.string.full_off_title, R.string.full_off, R.string.full_off_open, { asking = null }) { context.launchSafe(role.settings) }
    }
}

@Composable
private fun Step(text: String) = Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), Arrangement.spacedBy(12.dp)) {
    Box(Modifier.padding(top = 8.dp).size(6.dp).background(LocalLook.current.star, CircleShape))
    Text(text, Modifier.weight(1f), fontSize = 16.sp, lineHeight = 22.sp)
}

@Composable
private fun Last(title: Int, text: Int, go: Int, dismiss: () -> Unit, act: () -> Unit) = Tray(stringResource(title), dismiss) { leave ->
    Text(stringResource(text), Modifier.padding(horizontal = 10.dp), fontSize = 16.sp, lineHeight = 23.sp)
    Row(Modifier.fillMaxWidth().padding(top = 18.dp), Arrangement.spacedBy(12.dp)) {
        Block(stringResource(go), Modifier.weight(1f), LocalLook.current.leaf) { leave(); act() }
        Block(stringResource(R.string.cancel), Modifier.weight(1f), onClick = leave)
    }
}

/**
 * After a no from Android. It says no by itself when the app came from a file, and the app cannot tell that from the
 * owner's own no, so the words fit both. The steps hang on one thread. Light runs down it as they appear, and on to the
 * last one when the owner is [back] from the page of the app.
 */
@Composable
internal fun Barred(back: Boolean, page: () -> Unit, again: () -> Unit, leave: () -> Unit) {
    val look = LocalLook.current
    val steps = listOf(R.string.full_barred_1, R.string.full_barred_2, R.string.full_barred_3, R.string.full_barred_4)
    val grown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { grown.animateTo(steps.size.toFloat(), tween(900, 120, FastOutSlowInEasing)) }
    val light by animateFloatAsState(if (back) steps.size - 1f else 0f, spring(dampingRatio = 1f, stiffness = 60f), label = "light")
    Text(stringResource(R.string.full_refused), Modifier.padding(horizontal = 10.dp).padding(bottom = 12.dp), color = look.soft, fontSize = 15.sp, lineHeight = 21.sp)
    steps.forEachIndexed { n, text ->
        fun seen() = (grown.value - n).coerceIn(0f, 1f)
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 10.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(13.dp)) {
            Box(Modifier.width(30.dp).fillMaxHeight().drawBehind {
                if (n == steps.lastIndex) return@drawBehind
                val top = Offset(size.width / 2, 30.dp.toPx()); val end = size.height * (grown.value - n - .4f).coerceIn(0f, .6f) / .6f
                if (end <= top.y) return@drawBehind
                drawLine(look.track, top, Offset(top.x, end), 1.2.dp.toPx(), StrokeCap.Round)
                val lit = top.y + (end - top.y) * (light - n).coerceIn(0f, 1f)
                if (lit > top.y) drawLine(look.leaf, top, Offset(top.x, lit), 1.6.dp.toPx(), StrokeCap.Round)
            }, Alignment.TopCenter) {
                Box(Modifier.size(30.dp).graphicsLayer { val t = seen(); alpha = t; scaleX = .7f + .3f * t; scaleY = scaleX }.drawBehind {
                    // The first is where to begin, the last where to go on after coming back.
                    val on = if (n == 0) (1f - light).coerceIn(0f, 1f) else if (n == steps.lastIndex) (light - n + 1).coerceIn(0f, 1f) else 0f
                    drawCircle(if (look.dark) look.field else Color.White)
                    drawCircle(look.chosen, size.minDimension / 2 * on, alpha = on)
                    drawCircle(lerp(look.track, look.leaf, on), size.minDimension / 2 - .6.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()))
                }, Alignment.Center) { Text("${n + 1}", color = if (n == 0 && !back || n == steps.lastIndex && back) look.leafInk else look.soft, fontSize = 14.sp) }
            }
            Row(Modifier.weight(1f).padding(top = 4.dp, bottom = 16.dp).graphicsLayer { val t = seen(); alpha = t; translationY = (1 - t) * 10.dp.toPx() }, Arrangement.spacedBy(10.dp)) {
                Text(stringResource(text), Modifier.weight(1f), fontSize = 16.sp, lineHeight = 22.sp)
                // The sign to look for at the top of that page.
                if (n == 1) Canvas(Modifier.size(22.dp)) { for (k in -1..1) drawCircle(look.soft, 1.7.dp.toPx(), center + Offset(0f, k * 6.dp.toPx())) }
            }
        }
    }
    AnimatedContent(back, Modifier.fillMaxWidth().padding(top = 4.dp), {
        ContentTransform(fadeIn(tween(260, 90)) + slideInVertically(tween(320, 60)) { it / 3 }, fadeOut(tween(140)), sizeTransform = SizeTransform(false))
    }, label = "barred") { ready ->
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            if (ready) {
                Block(stringResource(R.string.full_again), Modifier.weight(1f), look.leaf, onClick = again)
                Block(stringResource(R.string.full_refused_open), Modifier.weight(1f), onClick = page)
            } else {
                Block(stringResource(R.string.full_refused_open), Modifier.weight(1f), look.leaf, onClick = page)
                Block(stringResource(R.string.full_leave), Modifier.weight(1f), onClick = leave)
            }
        }
    }
}

private enum class Leave { Ask, Refused }

/**
 * The way to the bubble over other apps. In the settings ([row]) it is a switch. Elsewhere it is silent, and explains the
 * bubble once by itself when DialFlow has become the phone app, because nobody would look for it in the phone's settings.
 */
@Composable
fun FloatDoor(row: Boolean) {
    val look = LocalLook.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val role = remember { PhoneRole(context.applicationContext) }
    var ours by remember { mutableStateOf(role.ours()) }
    var allowed by remember { mutableStateOf(FloatWindow.allowed(context)) }
    var asking by rememberSaveable { mutableStateOf<Leave?>(null) }
    var away by rememberSaveable { mutableStateOf(false) }
    /** Came back from the page of the app, where Android hides the leave for a file of its own accord. */
    var back by rememberSaveable { mutableStateOf(false) }
    var page by rememberSaveable { mutableStateOf(false) }
    var next by remember { mutableStateOf<(() -> Unit)?>(null) }
    val prefs by remember { context.store.data }.collectAsStateWithLifecycle(null)
    fun save(key: androidx.datastore.preferences.core.Preferences.Key<Boolean>, on: Boolean) { scope.launch { context.store.edit { it[key] = on } } }
    fun open() { away = true; page = false; save(FLOAT, true); if (!context.launchSafe(FloatWindow.page(context))) { away = false; asking = Leave.Refused } }
    fun gone() { asking = null; next?.let { next = null; it() } }
    LifecycleResumeEffect(role) {
        ours = role.ours(); allowed = FloatWindow.allowed(context)
        if (!ours && asking == Leave.Ask) asking = null
        if (away) { away = false; if (allowed) asking = null else if (page) back = true else { back = false; asking = Leave.Refused } }
        onPauseOrDispose {}
    }
    val board by Desk.board.collectAsStateWithLifecycle()
    val wanted = prefs?.let { it[FLOAT] ?: true } ?: false
    if (!row) LaunchedEffect(ours, allowed, prefs == null, board.live) {
        val known = prefs ?: return@LaunchedEffect
        if (!ours || allowed || board.live || known[FLOAT_ASKED] == true || known[FLOAT] == false) return@LaunchedEffect
        delay(900)
        save(FLOAT_ASKED, true); asking = Leave.Ask
    }
    if (row) androidx.compose.animation.AnimatedVisibility(ours) {
        val source = remember { MutableInteractionSource() }
        val on = allowed && wanted
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).heightIn(min = 60.dp).toggleable(on, source, null, true, androidx.compose.ui.semantics.Role.Switch) { if (!it) save(FLOAT, false) else if (allowed) save(FLOAT, true) else asking = Leave.Ask },
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(top = 8.dp, bottom = 6.dp)) {
                Text(stringResource(R.string.float_title), fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
                Text(stringResource(R.string.float_line), color = look.muted, fontSize = 12.5.sp, lineHeight = 17.sp)
            }
            Toggle(on)
        }
    }
    when (asking) {
        null -> Unit
        Leave.Ask -> Tray(stringResource(R.string.float_ask_title), ::gone) { leave ->
            FloatSample()
            listOf(R.string.float_ask_1, R.string.float_ask_2, R.string.float_ask_3).forEach { Step(stringResource(it)) }
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), Arrangement.spacedBy(12.dp)) {
                Block(stringResource(R.string.float_go), Modifier.weight(1f), look.leaf) { next = ::open; leave() }
                Block(stringResource(R.string.float_later), Modifier.weight(1f), onClick = leave)
            }
        }
        Leave.Refused -> Tray(stringResource(R.string.float_refused), ::gone) { leave ->
            Barred(back, { away = true; page = true; context.launchSafe(role.details) }, { next = ::open; leave() }, leave)
        }
    }
}

/** The real bubble, alive in the sheet that explains it. It opens and closes by itself and answers to nothing. */
@Composable
private fun FloatSample() {
    val drift = remember { Drift().apply { size(300f, 196f, -40f, -40f); down = .5f; arrive() } }
    val still = LocalStill.current || remember { android.animation.ValueAnimator.areAnimatorsEnabled().not() }
    val name = stringResource(R.string.float_sample)
    val leg = remember(name) { Leg("sample", LegState.Active, "", since = System.currentTimeMillis() - 102_000, who = Who(name), can = setOf(Can.Hold)) }
    LaunchedEffect(Unit) {
        drift.still = still
        if (still) { drift.step(0f); return@LaunchedEffect }
        var last = 0L; var t = 0f
        while (true) withFrameNanos { now ->
            val e = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(.034f); last = now
            val before = t; t = (t + e) % 7f
            if (before < 1.6f && t >= 1.6f) { drift.right = true }
            if (t < before) { drift.right = false }
            drift.step(e)
        }
    }
    Box(Modifier.fillMaxWidth().height(150.dp).clearAndSetSemantics {}, Alignment.Center) {
        CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
            CallFloat(drift, Board(listOf(leg)), { Offset(0f, drift.homeY - 75f) }, System::currentTimeMillis, {}, Modifier.size(300.dp, 150.dp))
        }
    }
}
