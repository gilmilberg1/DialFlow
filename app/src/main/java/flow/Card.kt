package flow

import android.content.*
import android.content.ClipboardManager
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.Intents.Insert
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

/** Which card lies over a page: a person by key, or a number that belongs to nobody. */
@Stable
class Cards(person: MutableState<String?>, number: MutableState<String?>) {
    var person by person
    var number by number
}

/** The cards of a page. Every list opens them the same way: a tap on the picture. */
@Composable
fun rememberCards(model: Model, people: Map<String, Person>, send: (Action, Person?, String?) -> Unit): Cards {
    val person = rememberSaveable { mutableStateOf<String?>(null) }
    val number = rememberSaveable { mutableStateOf<String?>(null) }
    val cards = remember { Cards(person, number) }
    people[cards.person]?.let { PersonCard(model, it, { cards.person = null }, send) }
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

@Composable
private fun PersonCard(model: Model, p: Person, dismiss: () -> Unit, send: (Action, Person?, String?) -> Unit) {
    val db = model.db
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stars by remember(db) { db.stars() }.collectAsStateWithLifecycle(emptyList())
    val groups by remember(db) { db.groups() }.collectAsStateWithLifecycle(emptyList())
    val members by remember(db) { db.members() }.collectAsStateWithLifecycle(emptyList())
    val answers by remember(db) { db.answers() }.collectAsStateWithLifecycle(emptyList())
    val star = stars.any { it.key == p.key }
    Sheet(dismiss) {
        PersonTitle(p, dismiss)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 16.dp)) {
            Actions(p.chats) { send(it, p, null) }
            Spacer(Modifier.height(12.dp))
            val several = p.lines.size > 1
            val answer = answers.find { it.key == p.key }?.preferred
            val own = p.favored(answer)
            if (several) Section(stringResource(R.string.preferred))
            p.lines.forEach { line ->
                // A number is a row like any other: it is called with a tap and pulled to both sides.
                val pull = swipe(line.chat) { send(it, p, line.raw) }
                Pulled(pull, Modifier.padding(vertical = 4.dp), Beside.Card, face = false) { travel ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).then(travel.moves).then(travel.body).offers(pull)
                        .tappable(depth = .985f, hold = stringResource(R.string.copy) to { context.copy(line.raw) }) { send(Action.Call, p, line.raw) }
                        .padding(start = if (several) 6.dp else 20.dp, end = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (several) RadioButton(line == own, { scope.launch { db.remember(p.key, line.raw) } })
                        Column(Modifier.weight(1f).then(travel.text)) {
                            Text("\u2066${line.raw}\u2069", style = MaterialTheme.typography.bodyLarge)
                            Text(line.label, style = MaterialTheme.typography.bodySmall, color = LocalLook.current.muted)
                        }
                        RoundCall(p.name, travel, null)
                    }
                }
            }
            if (several) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(answer == ASK, { scope.launch { db.remember(p.key, ASK) } })
                Text(stringResource(R.string.ask), style = MaterialTheme.typography.bodyLarge)
            }
            if (star) {
                Section(stringResource(R.string.groups))
                groups.forEach { g ->
                    val link = Member(p.key, g.id)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(link in members, { scope.launch { if (it) db.join(link) else db.leave(link) } })
                        Text(g.titleText(), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            SimRow(model.sims, p)
            Past(model.history, p.lines.map { it.raw })
            HorizontalDivider(Modifier.padding(vertical = 6.dp, horizontal = 10.dp), color = LocalLook.current.line)
            MenuRow(stringResource(if (star) R.string.remove else R.string.add)) {
                scope.launch { if (star) db.unfavorite(p.key, p.starred) else db.add(listOf(p.key)) }
            }
            MenuRow(stringResource(R.string.editor)) { if (!context.launchSafe(Intent(Intent.ACTION_EDIT, p.key.toUri()))) context.say(R.string.unavailable) }
        }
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
            MenuRow(stringResource(R.string.save_new)) { dismiss(); context.newContact(number = number) }
            MenuRow(stringResource(R.string.save_to)) { dismiss(); context.addToContact(number) }
            MenuRow(stringResource(R.string.copy)) { dismiss(); context.copy(number) }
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
    if (calls.isEmpty()) return
    Section(stringResource(R.string.past))
    Column(Modifier.animateContentSize()) {
        calls.take(if (more) 60 else 4).forEach { call ->
            Row(Modifier.fillMaxWidth().heightIn(min = 36.dp).padding(horizontal = 10.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                Icon(if (call.kind == Kind.Out) Glyphs.outgoing else Glyphs.incoming, null, Modifier.size(12.dp),
                    tint = when (call.kind) { Kind.Missed -> look.missed; Kind.Out -> look.accent; Kind.In -> look.tone(Action.Call).ink })
                Text(stringResource(call.kind.label), color = if (call.kind == Kind.Missed) look.missed else look.ink, fontSize = 15.sp)
                Text(stamp(context, call.time, false), Modifier.weight(1f), color = look.muted, fontSize = 13.sp, maxLines = 1)
                if (call.seconds > 0) Text("\u2066" + android.text.format.DateUtils.formatElapsedTime(call.seconds) + "\u2069", color = look.soft, fontSize = 13.sp)
            }
        }
    }
    if (!more && calls.size > 4) TextAction(stringResource(R.string.past_more), Glyphs.clock) { more = true }
}

@Composable
fun PersonTitle(p: Person, close: () -> Unit) = CardTitle(p.name, close) { Avatar(p, Modifier.size(88.dp)) }

@Composable
private fun CardTitle(title: String, close: () -> Unit, face: @Composable () -> Unit) = Box(Modifier.fillMaxWidth().padding(top = 8.dp)) {
    Box(Modifier.align(Alignment.TopEnd).padding(end = 8.dp).size(48.dp).tappable(stringResource(R.string.close), onClick = close), contentAlignment = Alignment.Center) {
        Icon(Glyphs.close, null, Modifier.size(19.dp), tint = LocalLook.current.muted)
    }
    Column(Modifier.align(Alignment.Center).padding(top = 18.dp, start = 48.dp, end = 48.dp, bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        face()
        Text(title, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}
