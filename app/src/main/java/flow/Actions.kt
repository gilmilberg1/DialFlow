package flow

import android.Manifest
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.net.toUri
import android.os.SystemClock
import android.telecom.*
import android.telephony.PhoneNumberUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.*
import kotlinx.coroutines.*

enum class Route { Start, Confirm, Permission, Direct, Dial, Browser, OpenDial, OpenWeb }

fun Context.launchSafe(intent: Intent) = try {
    startActivity(intent)
    true
} catch (_: RuntimeException) { false }

/** Stands in for a number where the phone's own voicemail is meant. */
const val VOICEMAIL = "voicemail"

class AndroidDispatcher(private val context: Context, private val route: Route, private val region: String, private val sim: PhoneAccountHandle? = null,
                        private val offer: (Route) -> Unit) : Dispatcher {
    @Suppress("DEPRECATION")
    override fun send(request: Request): Boolean {
        if (request.action == Action.Call && request.number == VOICEMAIL) {
            val pm = context.packageManager
            if (!pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) return false
            // The phone knows its voicemail number. There is nothing a dial pad could show instead.
            if (context.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED)
                return context.launchSafe(Intent(Intent.ACTION_CALL, Uri.fromParts("voicemail", "", null)))
            if (route == Route.Direct || route == Route.OpenDial) return false
            offer(Route.Permission)
            return true
        }
        val raw = request.number.trim()
        if (!raw.matches(Regex("[+*#0-9 ().-]+")) || raw.none(Char::isDigit)) return false
        val dialable = PhoneNumberUtils.stripSeparators(raw)
        if (!dialable.matches(Regex("[+]?[0-9*#]+"))) return false
        val uri = Uri.fromParts("tel", dialable, null)
        val pm = context.packageManager
        when (request.action) {
            Action.Call -> {
                // Allow only the four-digit star service format through the short-code guard.
                if (route == Route.OpenDial) return context.launchSafe(Intent(Intent.ACTION_DIAL, uri).setPackage(context.ownDialer()))
                val starService = dialable.matches(Regex("[*][0-9]{4}"))
                val restricted = dialable.length < 7 || '*' in dialable || '#' in dialable
                val unsafe = (restricted && !starService) ||
                    runCatching { PhoneNumberUtils.isEmergencyNumber(dialable) }.getOrDefault(true)
                when {
                    unsafe || !pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY) -> offer(Route.Dial)
                    context.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED ->
                        offer(if (route == Route.Direct) Route.Dial else Route.Permission)
                    !context.launchSafe(Intent(Intent.ACTION_CALL, uri).putExtra(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, sim)) -> offer(Route.Dial)
                }
            }
            Action.Sms -> return context.launchSafe(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", dialable, null)))
            Action.Chat -> {
                val link = (chatLink(raw, region) ?: return false).toUri()
                val intent = Intent(Intent.ACTION_VIEW, link)
                if (route == Route.OpenWeb) return context.launchSafe(intent)
                for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
                    intent.setPackage(pkg)
                    if (intent.resolveActivity(pm) != null && context.launchSafe(intent)) return true
                }
                offer(Route.Browser)
            }
            else -> return false
        }
        return true
    }
}

/** Which of a person's different numbers to use. */
@Composable
fun NumberTray(person: Person, lines: List<Line>, always: Boolean, dismiss: () -> Unit, choose: (Line) -> Unit) =
    Tray(stringResource(R.string.choose), dismiss, person.name) { _ ->
        val look = LocalLook.current
        var picked by remember { mutableStateOf<Line?>(null) }
        Column(Modifier.verticalScroll(rememberScrollState())) {
            lines.forEach { line ->
                Pick("\u2066${line.raw}\u2069", line == picked, { Icon(Glyphs.receiver, null, Modifier.size(20.dp), tint = it) }, line.label) {
                    if (picked == null) { picked = line; choose(line) }
                }
            }
            if (!always) Text(stringResource(R.string.remembered), Modifier.padding(horizontal = 14.dp, vertical = 10.dp), style = MaterialTheme.typography.bodySmall, color = look.muted)
        }
    }

/** One last look at the number before something leaves DialFlow. */
@Composable
private fun CheckTray(route: Route, number: String, dismiss: () -> Unit, go: () -> Unit) {
    var sent by remember { mutableStateOf(false) }
    Tray(stringResource(when (route) {
        Route.Browser -> R.string.browser
        Route.Dial -> R.string.fallback
        else -> R.string.confirm
    }), dismiss, centered = true) { leave ->
        Text(if (number == VOICEMAIL) stringResource(R.string.voicemail) else "\u2066$number\u2069", Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 20.dp), color = LocalLook.current.soft, fontSize = 20.sp, textAlign = TextAlign.Center)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            Block(stringResource(if (route == Route.Browser) R.string.chat else R.string.call), Modifier.weight(1f), LocalLook.current.leaf) { if (!sent) { sent = true; go() } }
            Block(stringResource(R.string.cancel), Modifier.weight(1f), onClick = leave)
        }
    }
}

@Composable
fun ActionHost(model: Model, options: Options, content: @Composable ( (Action, Person?, String?) -> Unit ) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Request?>(null) }
    var chooser by remember { mutableStateOf<Pair<Action, Person>?>(null) }
    var route by remember { mutableStateOf(Route.Start) }
    fun fail() { Toast.makeText(context, R.string.unavailable, Toast.LENGTH_SHORT).show() }
    fun run(request: Request, step: Route) {
        if (busy) return
        busy = true
        pending = null
        scope.launch {
            try {
                val fresh = request.key?.let { model.directory.resolve(it) }
                val sim = request.key?.takeIf { request.action == Action.Call }?.let { model.sims.handle(context.simOf(it)) }
                ensureActive()
                if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@launch
                val platform = AndroidDispatcher(context, step, options.region, sim) { next ->
                    route = next
                    pending = request
                }
                if (!ActionResolver(platform).dispatch(request, fresh, SystemClock.elapsedRealtime())) fail()
            } catch (e: CancellationException) { throw e }
            catch (_: RuntimeException) { fail() }
            finally { busy = false }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        pending?.takeIf { route == Route.Permission }?.let {
            if (granted) run(it, Route.Direct) else if (it.number == VOICEMAIL) pending = null else route = Route.Dial
        }
    }
    fun submit(req: Request) {
        if (req.action == Action.Call && options.confirm) {
            pending = req
            route = Route.Confirm
        } else run(req, Route.Start)
    }
    CompositionLocalProvider(LocalVibrate provides options.vibrate) { content { action, person, explicit ->
        val now = SystemClock.elapsedRealtime()
        if (!busy && pending == null && chooser == null && model.reserve(now)) {
            scope.launch {
                busy = true
                try {
                    val line = explicit ?: person?.line(action, model.db.find(person.key)?.preferred)?.raw
                    busy = false
                    if (line != null) submit(Request(action, person?.key, line))
                    else if (person != null) { if (action == Action.Chat && !person.chats) fail() else chooser = action to person }
                } catch (e: CancellationException) { busy = false; throw e }
                catch (_: RuntimeException) { busy = false; fail() }
            }
        }
    } }
    chooser?.let { (action, person) ->
        // Asked once. The answer becomes the person's number and can be changed in their details.
        val answers by remember { model.db.answers() }.collectAsStateWithLifecycle(emptyList())
        val always = answers.any { it.key == person.key && it.preferred == ASK }
        NumberTray(person, person.able(action), always, { chooser = null }) { line ->
            // The other app or the next question takes over, so there is no way out to wait for.
            chooser = null
            if (!always) scope.launch { model.db.remember(person.key, line.raw) }
            submit(Request(action, person.key, line.raw))
        }
    }
    pending?.let { req ->
        if (route == Route.Permission) LaunchedEffect(req) { permission.launch(Manifest.permission.CALL_PHONE) }
        else CheckTray(route, req.number, { if (pending == req) pending = null }) {
            run(req, when (route) {
                Route.Browser -> Route.OpenWeb
                Route.Dial -> Route.OpenDial
                else -> Route.Start
            })
        }
    }
}
