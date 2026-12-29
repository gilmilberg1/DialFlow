package flow

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.*
import android.provider.CallLog
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.*
import java.util.*
import kotlinx.coroutines.*

enum class Kind(val label: Int) { In(R.string.incoming), Out(R.string.outgoing), Missed(R.string.missed) }

/** One line of the recent calls page. [number] is empty when the caller hid it. */
data class Recent(val number: String, val name: String?, val kind: Kind, val time: Long, val count: Int = 1)

interface History {
    fun allowed(): Boolean
    suspend fun load(): List<Recent>
}

/** Reads the phone's own call log. Nothing is written, stored, logged or sent. */
class DeviceHistory(private val context: Context) : History {
    override fun allowed() = context.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED

    override suspend fun load(): List<Recent> = withContext(Dispatchers.IO) {
        val uri = CallLog.Calls.CONTENT_URI.buildUpon().appendQueryParameter(CallLog.Calls.LIMIT_PARAM_KEY, "400").build()
        val projection = arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.NUMBER_PRESENTATION)
        checkNotNull(context.contentResolver.query(uri, projection, null, null, CallLog.Calls.DATE + " DESC")).use { c ->
            buildList {
                while (c.moveToNext()) {
                    ensureActive()
                    val shown = c.getInt(4) == CallLog.Calls.PRESENTATION_ALLOWED
                    add(Recent(if (shown) c.getString(0).orEmpty() else "", c.getString(1)?.takeIf { it.isNotBlank() }, when (c.getInt(2)) {
                        CallLog.Calls.OUTGOING_TYPE -> Kind.Out
                        CallLog.Calls.INCOMING_TYPE, CallLog.Calls.ANSWERED_EXTERNALLY_TYPE -> Kind.In
                        else -> Kind.Missed
                    }, c.getLong(3)))
                }
            }
        }
    }
}

/** The part of a number that is the same with and without a country code. Short numbers count whole. */
fun tail(raw: String) = raw.filter(Char::isDigit).takeLast(9)

/** Repeated calls with the same number become one line with a count. The newest call gives the line its kind and time. */
fun fold(calls: List<Recent>) = buildList<Recent> {
    for (call in calls) {
        val top = lastOrNull()
        if (top != null && call.number.isNotEmpty() && tail(top.number) == tail(call.number) && dayOf(top.time) == dayOf(call.time)) set(lastIndex, top.copy(count = top.count + call.count))
        else add(call)
    }
}

private fun dayOf(time: Long) = Calendar.getInstance().run { timeInMillis = time; get(Calendar.YEAR) * 400 + get(Calendar.DAY_OF_YEAR) }

/** Number to contact line, so that a call shows the person's picture and calls the very same line. */
fun directoryOf(people: List<Person>) = buildMap { people.forEach { p -> p.lines.forEach { l -> tail(l.raw).takeIf { it.isNotEmpty() }?.let { putIfAbsent(it, p to l) } } } }

@Composable
fun Recents(model: Model, send: (Action, Person?, String?) -> Unit) {
    val context = LocalContext.current
    val look = LocalLook.current
    val history = model.history
    val state by model.address.collectAsStateWithLifecycle()
    var allowed by remember { mutableStateOf(history.allowed()) }
    var turn by remember { mutableIntStateOf(0) }
    var asked by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = history.allowed(); asked = true }
    LifecycleResumeEffect(history) {
        allowed = history.allowed()
        turn++
        onPauseOrDispose {}
    }
    DisposableEffect(allowed) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) { override fun onChange(selfChange: Boolean) { turn++ } }
        if (allowed) runCatching { context.contentResolver.registerContentObserver(CallLog.Calls.CONTENT_URI, true, observer) }
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    var failed by remember { mutableStateOf(false) }
    val calls by produceState<List<Recent>?>(null, allowed, turn) {
        if (!allowed) return@produceState
        if (value != null) delay(150)
        value = try { history.load().let { withContext(Dispatchers.Default) { fold(it) } }.also { failed = false } }
            catch (e: CancellationException) { throw e }
            catch (_: RuntimeException) { failed = true; value ?: emptyList() }
    }
    val known = remember(state.people) { directoryOf(state.people) }
    Column(Modifier.fillMaxSize().singleTouch()) {
        Spacer(Modifier.height(12.dp))
        TitleRow(stringResource(R.string.recent_calls))
        Spacer(Modifier.height(8.dp))
        val rows = calls
        when {
            !allowed -> Notice(Glyphs.clock, stringResource(R.string.why_calls), stringResource(R.string.allow_calls), asked) { permission.launch(Manifest.permission.READ_CALL_LOG) }
            rows == null -> Unit
            failed && rows.isEmpty() -> Notice(Glyphs.clock, stringResource(R.string.calls_error), stringResource(R.string.retry)) { turn++ }
            rows.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth().padding(bottom = LocalBottom.current), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.no_calls), color = look.muted)
            }
            else -> {
                val today = dayOf(System.currentTimeMillis())
                val before = dayOf(System.currentTimeMillis() - 86_400_000L)
                fun part(call: Recent) = when (dayOf(call.time)) { today -> R.string.today; before -> R.string.yesterday; else -> R.string.older }
                LazyColumn(Modifier.weight(1f).fadesUnder(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = LocalBottom.current)) {
                    itemsIndexed(rows, key = { i, call -> "${call.time}-$i" }) { i, call ->
                        val section = part(call)
                        if (i == 0 || part(rows[i - 1]) != section) DayTitle(stringResource(section))
                        val match = known[tail(call.number)]
                        val hidden = call.number.none(Char::isDigit)
                        val name = match?.first?.name ?: call.name ?: if (hidden) stringResource(R.string.private_number) else "\u2066${call.number}\u2069"
                        val act = { if (match != null) send(Action.Call, match.first, match.second.raw) else send(Action.Call, null, call.number) }
                        val last = i == rows.lastIndex || part(rows[i + 1]) != section
                        ListRow(if (call.count > 1) "$name (${call.count})" else name, last, open = if (hidden) null else act, tint = if (call.kind == Kind.Missed) look.missed else look.ink,
                            face = {
                                if (match != null) Avatar(match.first)
                                else Box(Modifier.fillMaxSize().background(look.field, CircleShape), contentAlignment = Alignment.Center) {
                                    Icon(Glyphs.person, null, Modifier.size(24.dp), tint = look.muted)
                                }
                            }, below = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(if (call.kind == Kind.Out) Glyphs.outgoing else Glyphs.incoming, null, Modifier.size(12.dp),
                                        tint = when (call.kind) { Kind.Missed -> look.missed; Kind.Out -> look.accent; Kind.In -> look.tone(Action.Call).ink })
                                    Text(stringResource(call.kind.label) + ", " + stamp(context, call.time, section != R.string.older), Modifier.padding(start = 6.dp),
                                        color = look.muted, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1)
                                }
                            }) {
                            if (!hidden) Icon(Glyphs.receiver, null, Modifier.padding(horizontal = 12.dp).size(20.dp), tint = look.tone(Action.Call).ink)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayTitle(text: String) = Text(text, Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp), color = LocalLook.current.muted,
    fontSize = 14.sp, style = MaterialTheme.typography.titleSmall)

/** The hour for the last two days, the date and the hour before that. */
private fun stamp(context: Context, time: Long, near: Boolean): String {
    val clock = DateFormat.getTimeFormat(context).format(Date(time))
    if (near) return clock
    val pattern = DateFormat.getBestDateTimePattern(context.resources.configuration.locales[0], "dMMM")
    return DateFormat.format(pattern, time).toString() + ", " + clock
}
