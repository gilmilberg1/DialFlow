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
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.*
import java.util.*
import kotlinx.coroutines.*

enum class Kind(val label: Int) { In(R.string.incoming), Out(R.string.outgoing), Missed(R.string.missed) }

/** One line of the recent calls page. [number] is empty when the caller hid it. */
data class Recent(val number: String, val name: String?, val kind: Kind, val time: Long, val count: Int = 1, val seconds: Long = 0,
                  /** Missed, and the phone has not shown it to anyone yet. */
                  val fresh: Boolean = false)

interface History {
    fun allowed(): Boolean
    /** The newest calls, for the lists. */
    suspend fun load(): List<Recent>
    /** Far enough back for the history with one person. */
    suspend fun all(): List<Recent> = load()
}

/** Reads the phone's own call log. Nothing is written, stored, logged or sent. */
class DeviceHistory(private val context: Context) : History {
    override fun allowed() = context.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED

    override suspend fun load() = read(400)
    override suspend fun all() = read(4000)

    private suspend fun read(limit: Int): List<Recent> = withContext(Dispatchers.IO) {
        val uri = CallLog.Calls.CONTENT_URI.buildUpon().appendQueryParameter(CallLog.Calls.LIMIT_PARAM_KEY, limit.toString()).build()
        val projection = arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.NUMBER_PRESENTATION,
            CallLog.Calls.DURATION, CallLog.Calls.NEW, CallLog.Calls.IS_READ)
        checkNotNull(context.contentResolver.query(uri, projection, null, null, CallLog.Calls.DATE + " DESC")).use { c ->
            buildList {
                while (c.moveToNext()) {
                    ensureActive()
                    val shown = c.getInt(4) == CallLog.Calls.PRESENTATION_ALLOWED
                    add(Recent(if (shown) c.getString(0).orEmpty() else "", c.getString(1)?.takeIf { it.isNotBlank() }, when (c.getInt(2)) {
                        CallLog.Calls.OUTGOING_TYPE -> Kind.Out
                        CallLog.Calls.INCOMING_TYPE, CallLog.Calls.ANSWERED_EXTERNALLY_TYPE -> Kind.In
                        else -> Kind.Missed
                    }, c.getLong(3), seconds = c.getLong(5),
                        // Only a dialer that is the default may mark a call as seen. This one reads what that dialer wrote.
                        fresh = c.getInt(2) == CallLog.Calls.MISSED_TYPE && (c.isNull(6) || c.getInt(6) != 0) && (c.isNull(7) || c.getInt(7) == 0)))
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

/** What a page knows of the call log. [calls] is null until it was read once. */
@Stable
class Log(allowed: Boolean) {
    var allowed by mutableStateOf(allowed)
    /** The phone asked and the answer was no. */
    var asked by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var turn by mutableIntStateOf(0)
    var calls by mutableStateOf<List<Recent>?>(null)
    /** The same calls one by one. */
    var each by mutableStateOf<List<Recent>>(emptyList())
    var ask: () -> Unit = {}
}

/** The one reading of the call log that all pages share. Absent in previews and tests of single pages. */
val LocalLog = staticCompositionLocalOf<Log?> { null }

/** Missed calls since [seen], each caller once. Someone who was called back or has called again is no longer waiting. */
fun waiting(calls: List<Recent>, seen: Long): Int {
    val newest = calls.sortedByDescending { it.time }.distinctBy { if (it.number.isEmpty()) it.time.toString() else tail(it.number) }
    return newest.count { it.fresh && it.time > seen }
}

/** Reads the call log while the page that shows it is open, and again when it changes. */
@Composable
fun rememberLog(history: History): Log {
    val context = LocalContext.current
    val log = remember(history) { Log(history.allowed()) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { log.allowed = history.allowed(); log.asked = true }
    log.ask = { permission.launch(Manifest.permission.READ_CALL_LOG) }
    LifecycleResumeEffect(history) {
        log.allowed = history.allowed()
        log.turn++
        onPauseOrDispose {}
    }
    DisposableEffect(log.allowed) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) { override fun onChange(selfChange: Boolean) { log.turn++ } }
        if (log.allowed) runCatching { context.contentResolver.registerContentObserver(CallLog.Calls.CONTENT_URI, true, observer) }
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    LaunchedEffect(log, log.allowed, log.turn) {
        if (!log.allowed) return@LaunchedEffect
        if (log.calls != null) delay(150)
        try { log.each = history.load(); log.calls = withContext(Dispatchers.Default) { fold(log.each) }; log.failed = false }
        catch (e: CancellationException) { throw e }
        catch (_: RuntimeException) { log.failed = true; if (log.calls == null) log.calls = emptyList() }
    }
    return log
}

@Composable
fun Recents(model: Model, send: (Action, Person?, String?) -> Unit) {
    val look = LocalLook.current
    val state by model.address.collectAsStateWithLifecycle()
    val log = LocalLog.current ?: rememberLog(model.history)
    var only by rememberSaveable { mutableStateOf(false) }
    val known = remember(state.people) { directoryOf(state.people) }
    val cards = rememberCards(model, remember(state.people) { state.people.associateBy { it.key } }, send)
    Column(Modifier.fillMaxSize().singleTouch()) {
        Spacer(Modifier.height(12.dp))
        TitleRow(stringResource(R.string.recent_calls))
        Spacer(Modifier.height(8.dp))
        val lost = remember(log.each) { fold(log.each.filter { it.kind == Kind.Missed }) }
        val rows = if (only) lost else log.calls
        val at = remember { Animatable(if (only) 1f else 0f) }
        if (log.allowed && !log.calls.isNullOrEmpty())
            Strait(at, only, remember(log.each) { log.each.count { it.kind == Kind.Missed } }, Modifier.padding(start = 20.dp, bottom = 4.dp)) { only = it }
        when {
            !log.allowed -> Notice(Glyphs.clock, stringResource(R.string.why_calls), stringResource(R.string.allow_calls), log.asked) { log.ask() }
            rows == null -> Unit
            log.failed && rows.isEmpty() -> Notice(Glyphs.clock, stringResource(R.string.calls_error), stringResource(R.string.retry)) { log.turn++ }
            log.calls.isNullOrEmpty() -> Box(Modifier.weight(1f).fillMaxWidth().padding(bottom = LocalBottom.current), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.no_calls), color = look.muted)
            }
            else -> Box(Modifier.weight(1f).fillMaxWidth()) {
                val days = remember(rows) {
                    val seen = HashMap<String, Int>()
                    rows.map { call -> "${call.time}-${call.number}".let { key -> "$key-${seen.merge(key, 1, Int::plus)}" to call } }.groupBy { part(it.second.time) }
                }
                LazyColumn(Modifier.fillMaxSize().fadesUnder(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = LocalBottom.current)) {
                    // A call keeps its key on both sides. So the others leave where they stand and the missed ones glide together.
                    days.forEach { (section, calls) ->
                        item("day-$section") { DayTitle(stringResource(section), Modifier.glides(this)) }
                        items(calls, key = { it.first }) { (_, call) ->
                            // The finger on the drop already shows what will leave.
                            Box(Modifier.glides(this).then(if (call.kind == Kind.Missed) Modifier else Modifier.graphicsLayer {
                                val t = at.value.coerceIn(0f, 1f)
                                alpha = 1f - .8f * t
                                scaleX = 1f - .06f * t; scaleY = 1f - .06f * t
                            })) { CallRow(call, known[tail(call.number)], false, cards, send) }
                        }
                    }
                }
                androidx.compose.animation.AnimatedVisibility(only && lost.isEmpty(), Modifier.align(Alignment.Center).padding(bottom = LocalBottom.current),
                    enter = fadeIn(tween(260, 120)) + scaleIn(spring(.8f, 200f), .92f), exit = fadeOut(tween(160)) + scaleOut(tween(200), .94f)) { Answered() }
            }
        }
    }
}

/** A line of the calls comes, goes and finds its new place softly when the list changes under it. */
private fun Modifier.glides(place: androidx.compose.foundation.lazy.LazyItemScope) =
    with(place) { this@glides.animateItem(tween(260, 90), spring(.86f, 190f, IntOffset.VisibilityThreshold), tween(180)) }

private fun part(time: Long) = when (dayOf(time)) {
    dayOf(System.currentTimeMillis()) -> R.string.today
    dayOf(System.currentTimeMillis() - 86_400_000L) -> R.string.yesterday
    else -> R.string.older
}

/** One call. A tap calls the same line again, a tap on the picture opens the card of the person or the number. [dated] names yesterday, where no heading does. */
@Composable
private fun CallRow(call: Recent, match: Pair<Person, Line>?, dated: Boolean, cards: Cards, send: (Action, Person?, String?) -> Unit) {
    val look = LocalLook.current
    val context = LocalContext.current
    val section = part(call.time)
    val hidden = call.number.none(Char::isDigit)
    val name = match?.first?.name ?: call.name ?: if (hidden) stringResource(R.string.private_number) else "\u2066${call.number}\u2069"
    val act = { if (match != null) send(Action.Call, match.first, match.second.raw) else send(Action.Call, null, call.number) }
    // Nothing tells whether a number outside the contacts has WhatsApp, so it gets a message. A person's chat goes to
    // the number of this call where WhatsApp has it, and otherwise to the one it has.
    val pull = if (hidden) null else swipe(match?.first?.chats == true) { action ->
        if (match == null) send(action, null, call.number)
        else send(action, match.first, match.second.raw.takeIf { action != Action.Chat || match.second.chat })
    }
    val day = if (dated && section == R.string.yesterday) stringResource(section) + ", " else ""
    ListRow(if (call.count > 1) "$name (${call.count})" else name, open = if (hidden) null else act, tint = if (call.kind == Kind.Missed) look.missed else look.ink, swipe = pull,
        meet = if (hidden) null else ({ if (match != null) cards.person = match.first.key else cards.number = call.number }),
        face = {
            if (match != null) Avatar(match.first)
            else Box(Modifier.fillMaxSize().background(look.field, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Glyphs.person, null, Modifier.size(24.dp), tint = look.muted)
            }
        }, below = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (call.kind == Kind.Out) Glyphs.outgoing else Glyphs.incoming, null, Modifier.size(12.dp),
                    tint = when (call.kind) { Kind.Missed -> look.missed; Kind.Out -> look.accent; Kind.In -> look.tone(Action.Call).ink })
                Text(stringResource(call.kind.label) + ", " + day + stamp(context, call.time, section != R.string.older), Modifier.padding(start = 6.dp),
                    color = look.muted, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1)
            }
        }) { travel ->
        // The whole row calls, so this is a sign and not a second button.
        if (!hidden) RoundCall(name, travel, null)
    }
}

/** How many calls stand under the favorites. The rest is one tap away. */
const val NEWEST = 8

/** The newest calls under the favorites, on the same page. Without access to the call log one quiet line offers it. */
@Composable
fun Newest(log: Log, people: List<Person>, cards: Cards, send: (Action, Person?, String?) -> Unit) {
    val look = LocalLook.current
    val go = LocalGo.current
    val known = remember(people) { directoryOf(people) }
    val rows = log.calls
    if (log.allowed && rows == null) return
    Column(Modifier.fillMaxWidth().clears(LocalStage.current, under = true)) {
        HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = look.line)
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 6.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.recent_calls), Modifier.weight(1f).semantics { heading() }, fontSize = 19.sp, lineHeight = 26.sp)
            if (log.allowed && !rows.isNullOrEmpty()) TextAction(stringResource(R.string.all_calls)) { go(Page.Calls) }
        }
        when {
            // Once the phone no longer asks, the calls page explains and leads to its settings.
            !log.allowed -> Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).tappable(depth = .985f) { if (log.asked) go(Page.Calls) else log.ask() }.padding(horizontal = 20.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Icon(Glyphs.clock, null, Modifier.size(20.dp), tint = look.star)
                Column {
                    Text(stringResource(R.string.show_calls), fontSize = 15.sp, lineHeight = 20.sp)
                    Text(stringResource(R.string.calls_stay), color = look.muted, fontSize = 13.sp, lineHeight = 18.sp)
                }
            }
            rows.isNullOrEmpty() -> Text(stringResource(if (log.failed) R.string.calls_error else R.string.no_calls), Modifier.padding(horizontal = 20.dp, vertical = 10.dp), color = look.muted, fontSize = 15.sp)
            else -> Column(Modifier.padding(horizontal = 12.dp)) {
                rows.take(NEWEST).let { few -> few.forEachIndexed { i, call -> key(call.time, i) { CallRow(call, known[tail(call.number)], true, cards, send) } } }
            }
        }
    }
}

@Composable
private fun DayTitle(text: String, modifier: Modifier = Modifier) = Text(text, modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp), color = LocalLook.current.muted,
    fontSize = 14.sp, style = MaterialTheme.typography.titleSmall)

/** The hour for the last two days, the date and the hour before that. */
fun stamp(context: Context, time: Long, near: Boolean): String {
    val clock = DateFormat.getTimeFormat(context).format(Date(time))
    if (near) return clock
    val pattern = DateFormat.getBestDateTimePattern(context.resources.configuration.locales[0], "dMMM")
    return DateFormat.format(pattern, time).toString() + ", " + clock
}
