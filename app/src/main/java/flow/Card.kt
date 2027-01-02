package flow

import android.content.*
import android.content.ClipboardManager
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.Intents.Insert
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

/** Which card lies over a page: a person by key, or a number that belongs to nobody. */
@Stable
class Cards(person: MutableState<String?>, number: MutableState<String?>, message: MutableState<Boolean>) {
    var person by person
    var number by number
    /** The card of [person] opens on their message. */
    var message by message
}

/** The cards of a page. Every list opens them the same way: a tap on the picture. */
@Composable
fun rememberCards(model: Model, people: Map<String, Person>, send: (Action, Person?, String?) -> Unit): Cards {
    val person = rememberSaveable { mutableStateOf<String?>(null) }
    val number = rememberSaveable { mutableStateOf<String?>(null) }
    val message = rememberSaveable { mutableStateOf(false) }
    val cards = remember { Cards(person, number, message) }
    people[cards.person]?.let { PersonCard(model, it, cards.message, { cards.person = null; cards.message = false }, send) }
    cards.number?.let { NumberCard(model.history, it, { cards.number = null }) { action -> send(action, null, it) } }
    return cards
}

private fun Context.say(text: Int) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

/** The phone's own contact editor saves. DialFlow never writes to the contacts and needs no permission for it. */
fun Context.newContact(name: String? = null, number: String? = null) {
    if (!launchSafe(Intent(Intent.ACTION_INSERT, Contacts.CONTENT_URI).putExtra(Insert.NAME, name).putExtra(Insert.PHONE, number)
        .putExtra("finishActivityOnSaveCompleted", true))) say(R.string.unavailable)
}

private fun Context.addToContact(number: String) {
    if (!launchSafe(Intent(Intent.ACTION_INSERT_OR_EDIT).setType(Contacts.CONTENT_ITEM_TYPE).putExtra(Insert.PHONE, number)
        .putExtra("finishActivityOnSaveCompleted", true))) say(R.string.unavailable)
}

private fun Context.copy(number: String) {
    getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(getString(R.string.number), number))
    // Android 13 and later show by themselves what was copied.
    if (android.os.Build.VERSION.SDK_INT < 33) say(R.string.copied)
}

/** The faces of a person's card. It never closes between them: the picture stays and what lies under it turns. */
private enum class Side { Details, Message }

@OptIn(ExperimentalLayoutApi::class, ExperimentalSharedTransitionApi::class)
@Composable
private fun PersonCard(model: Model, p: Person, message: Boolean, dismiss: () -> Unit, send: (Action, Person?, String?) -> Unit) {
    val context = LocalContext.current
    var side by rememberSaveable { mutableStateOf(if (message) Side.Message else Side.Details) }
    val gate = remember { Gate() }
    val saved by remember(context) { context.replies }.collectAsStateWithLifecycle(null)
    val own = saved?.get(replyKey(p.key))
    val inherit = saved?.replyFor(null, stringResource(R.string.reply_1)) ?: stringResource(R.string.reply_1)
    val close = { gate.out?.invoke() ?: dismiss() }
    val scroll = rememberScrollState()
    Sheet(close) {
        // While something is written the keyboard takes half of the screen, so the picture steps back.
        val typing = WindowInsets.isImeVisible && side != Side.Details
        val face by animateDpAsState(if (typing) 46.dp else 88.dp, spring(.86f, 320f), label = "face")
        CardTitle(if (side == Side.Message) messageTitle(p.name) else p.name, close, if (side == Side.Message && !typing) stringResource(R.string.reply_when) else null) { Avatar(p, Modifier.size(face)) }
        SharedTransitionLayout(Modifier.weight(1f, false)) {
            AnimatedContent(side, transitionSpec = {
                (fadeIn(tween(260, 110)) togetherWith fadeOut(tween(150))).using(SizeTransform(false) { _, _ -> spring(.86f, 300f) })
            }, label = "side") { now ->
                // The line of the card opens into the sheet that is written on, and closes into it again.
                val paper = Modifier.sharedBounds(rememberSharedContentState("message"), this, fadeIn(tween(220, 60)), fadeOut(tween(180)),
                    boundsTransform = { _, _ -> spring(.84f, 300f) }, resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds)
                when (now) {
                    Side.Details -> Details(model, p, scroll, own, inherit, paper, { side = Side.Message }, send)
                    // Known before anything can be typed over it.
                    Side.Message -> if (saved != null) MessageEditor(own, inherit, messageTitle(p.name), gate, paper = paper, done = { side = Side.Details }) { context.saveReply(p.key, it) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Details(model: Model, p: Person, scroll: ScrollState, own: String?, inherit: String, paper: Modifier, message: () -> Unit, send: (Action, Person?, String?) -> Unit) {
    val db = model.db
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stars by remember(db) { db.stars() }.collectAsStateWithLifecycle(emptyList())
    val groups by remember(db) { db.groups() }.collectAsStateWithLifecycle(emptyList())
    val members by remember(db) { db.members() }.collectAsStateWithLifecycle(emptyList())
    val answers by remember(db) { db.answers() }.collectAsStateWithLifecycle(emptyList())
    val star = stars.any { it.key == p.key }
    Column(Modifier.verticalScroll(scroll).padding(start = 14.dp, end = 14.dp, bottom = 16.dp)) {
        Actions(p.chats) { send(it, p, null) }
        Spacer(Modifier.height(12.dp))
        val several = p.lines.size > 1
        val answer = answers.find { it.key == p.key }?.preferred
        val chosen = p.favored(answer)
        if (several) Section(stringResource(R.string.preferred))
        p.lines.forEach { line ->
            // A number is a row like any other: it is called with a tap and pulled to both sides.
            val pull = swipe(line.chat) { send(it, p, line.raw) }
            Pulled(pull, Modifier.padding(vertical = 4.dp), Beside.Card, face = false) { travel ->
                Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).then(travel.moves).then(travel.body).offers(pull)
                    .tappable(depth = .985f, hold = stringResource(R.string.copy) to { context.copy(line.raw) }) { send(Action.Call, p, line.raw) }
                    .padding(start = if (several) 6.dp else 20.dp, end = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (several) Box(Modifier.size(48.dp).selectable(line == chosen, remember { MutableInteractionSource() }, null, role = Role.RadioButton) { scope.launch { db.remember(p.key, line.raw) } }.semantics { contentDescription = line.raw }, contentAlignment = Alignment.Center) { Mark(line == chosen) }
                    Column(Modifier.weight(1f).then(travel.text)) {
                        Text("\u2066${line.raw}\u2069", style = MaterialTheme.typography.bodyLarge)
                        Text(line.label, style = MaterialTheme.typography.bodySmall, color = LocalLook.current.muted)
                    }
                    RoundCall(p.name, travel, null)
                }
            }
        }
        if (several) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(answer == ASK, remember { MutableInteractionSource() }, null, role = Role.RadioButton) { scope.launch { db.remember(p.key, ASK) } }
            .padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Mark(answer == ASK) }
            Text(stringResource(R.string.ask), style = MaterialTheme.typography.bodyLarge)
        }
        // Groups belong to favorites, so they open and close with the star.
        AnimatedVisibility(star && groups.isNotEmpty(), enter = expandVertically(spring(.9f, 300f)) + fadeIn(tween(220, 80)), exit = shrinkVertically(spring(1f, 360f)) + fadeOut(tween(140))) {
            Column {
                Section(stringResource(R.string.groups))
                FlowRow(Modifier.padding(horizontal = 6.dp), Arrangement.spacedBy(8.dp)) {
                    groups.forEach { g ->
                        val link = Member(p.key, g.id)
                        Tag(g.titleText(), link in members) { scope.launch { if (it) db.join(link) else db.leave(link) } }
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        MessageRow(p.name, own, inherit, paper, message)
        SimRow(model.sims, p)
        Past(model.history, p.lines.map { it.raw })
        Spacer(Modifier.height(8.dp))
        MenuRow(stringResource(if (star) R.string.remove else R.string.add), Glyphs.star, if (star) LocalLook.current.star else LocalLook.current.faint) {
            scope.launch { if (star) db.unfavorite(p.key, p.starred) else db.add(listOf(p.key)) }
        }
        MenuRow(stringResource(R.string.editor), Glyphs.pencil) { if (!context.launchSafe(Intent(Intent.ACTION_EDIT, p.key.toUri()))) context.say(R.string.unavailable) }
    }
}

/** A number outside the contacts. WhatsApp is offered where it is installed, only the chat itself can tell whether the number has it. */
@Composable
private fun NumberCard(history: History, number: String, dismiss: () -> Unit, send: (Action) -> Unit) {
    val look = LocalLook.current
    val context = LocalContext.current
    val chats = remember { listOf("com.whatsapp", "com.whatsapp.w4b").any { runCatching { context.packageManager.getPackageInfo(it, 0) }.isSuccess } }
    Sheet(dismiss) {
        CardTitle("\u2066$number\u2069", dismiss) {
            Box(Modifier.size(88.dp).background(look.field, CircleShape), contentAlignment = Alignment.Center) { Icon(Glyphs.person, null, Modifier.size(38.dp), tint = look.muted) }
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 16.dp)) {
            Actions(chats, send)
            Spacer(Modifier.height(12.dp))
            MenuRow(stringResource(R.string.save_new), Glyphs.enrol) { dismiss(); context.newContact(number = number) }
            MenuRow(stringResource(R.string.save_to), Glyphs.person) { dismiss(); context.addToContact(number) }
            MenuRow(stringResource(R.string.copy), Glyphs.copy) { dismiss(); context.copy(number) }
            Past(history, listOf(number))
        }
    }
}

/** The calls with one person, newest first, with their length. Read when the card opens, kept nowhere. */
@Composable
private fun Past(history: History, numbers: List<String>) {
    if (!history.allowed()) return
    val look = LocalLook.current
    val context = LocalContext.current
    val calls by produceState<List<Recent>>(emptyList(), numbers) {
        val own = numbers.map(::tail).filter { it.isNotEmpty() }.toSet()
        value = try { history.all().filter { tail(it.number) in own } } catch (_: RuntimeException) { emptyList() }
    }
    var more by remember { mutableStateOf(false) }
    // The log is read after the card has opened, so its place opens softly.
    AnimatedVisibility(calls.isNotEmpty(), enter = expandVertically(spring(.95f, 260f)) + fadeIn(tween(260, 100)), exit = fadeOut()) {
        Column {
            Section(stringResource(R.string.past))
            val shown = calls.take(if (more) 60 else 4)
            // A thread through time: one bead for each call, in the color of its kind.
            Column(Modifier.animateContentSize(spring(.9f, 240f))) {
                shown.forEachIndexed { i, call -> key(call.time) {
                    val tone = when (call.kind) { Kind.Missed -> look.missed; Kind.Out -> look.accent; Kind.In -> look.tone(Action.Call).ink }
                    val arrive = remember { Animatable(0f) }
                    LaunchedEffect(Unit) { arrive.animateTo(1f, tween(280, (i % 4) * 45 + 60)) }
                    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).graphicsLayer { alpha = arrive.value; translationY = 8.dp.toPx() * (1 - arrive.value) }.drawBehind {
                        val x = 26.dp.toPx().let { if (rtl) size.width - it else it }
                        val gap = 15.dp.toPx()
                        val mid = size.height / 2
                        if (i > 0) drawLine(look.track, Offset(x, 0f), Offset(x, mid - gap), 1.dp.toPx())
                        if (i < shown.lastIndex) drawLine(look.track, Offset(x, mid + gap), Offset(x, size.height), 1.dp.toPx())
                    }.padding(start = 12.dp, end = 12.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                        Box(Modifier.size(28.dp).background(tone.copy(alpha = if (look.dark) .2f else .10f), CircleShape), contentAlignment = Alignment.Center) {
                            Icon(if (call.kind == Kind.Out) Glyphs.outgoing else Glyphs.incoming, null, Modifier.size(12.dp), tint = tone)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(call.kind.label), color = if (call.kind == Kind.Missed) look.missed else look.ink, fontSize = 15.sp, lineHeight = 19.sp)
                            Text(stamp(context, call.time, false), color = look.muted, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1)
                        }
                        if (call.seconds > 0) Text("\u2066" + android.text.format.DateUtils.formatElapsedTime(call.seconds) + "\u2069", color = look.soft, fontSize = 14.sp)
                    }
                } }
            }
            AnimatedVisibility(!more && calls.size > 4, exit = shrinkVertically() + fadeOut(tween(120))) { TextAction(stringResource(R.string.past_more), Glyphs.clock) { more = true } }
        }
    }
}

@Composable
fun PersonTitle(p: Person, close: () -> Unit) = CardTitle(p.name, close) { Avatar(p, Modifier.size(88.dp)) }

@Composable
private fun CardTitle(title: String, close: () -> Unit, note: String? = null, face: @Composable () -> Unit) = Box(Modifier.fillMaxWidth().padding(top = 8.dp)) {
    Box(Modifier.align(Alignment.TopEnd).padding(end = 8.dp).size(48.dp).tappable(stringResource(R.string.close), onClick = close), contentAlignment = Alignment.Center) {
        Icon(Glyphs.close, null, Modifier.size(19.dp), tint = LocalLook.current.muted)
    }
    Column(Modifier.align(Alignment.Center).padding(top = 18.dp, start = 48.dp, end = 48.dp, bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        face()
        AnimatedContent(title, Modifier.padding(top = 10.dp), { (fadeIn(tween(220, 80)) + slideInVertically(tween(300)) { it / 2 }) togetherWith (fadeOut(tween(120)) + slideOutVertically(tween(220)) { -it / 2 }) using SizeTransform(false) }, Alignment.Center, label = "title") {
            Text(it, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal, textAlign = TextAlign.Center, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        var last by remember { mutableStateOf("") }
        if (note != null) last = note
        AnimatedVisibility(note != null, enter = expandVertically(spring(.9f, 320f)) + fadeIn(tween(220, 100)), exit = shrinkVertically(spring(1f, 360f)) + fadeOut(tween(100))) {
            Text(last, Modifier.padding(top = 2.dp), color = LocalLook.current.muted, fontSize = 14.sp, lineHeight = 19.sp, textAlign = TextAlign.Center)
        }
    }
}
