package flow

import android.content.*
import android.content.ClipboardManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.*

/** The faces of a card. It never closes between them: the picture stays and what lies under it turns. */
enum class Side { Details, Message, Edit, Delete, Number, New, Pick }

/** Which card lies over a page: a person by key, a number that belongs to nobody, or someone who is being written down. */
@Stable
class Cards(side: MutableState<Side?>, person: MutableState<String?>, number: MutableState<String?>) {
    var side by side
    var key by person
    var number by number
    /** Who is open now. */
    val person get() = key.takeIf { side != null }
    /** Just written, and maybe not yet among the people of the page. */
    internal var fresh by mutableStateOf<Person?>(null)
    internal var face by mutableStateOf<ImageBitmap?>(null)
    /** What a new person begins with. */
    internal var start by mutableStateOf<Draft?>(null)
    private fun clear() { fresh = null; face = null; key = null; number = null; start = null }
    fun open(person: String, at: Side = Side.Details) { clear(); key = person; side = at }
    fun dial(unknown: String) { clear(); number = unknown; side = Side.Number }
    fun create(name: String? = null, number: String? = null) { clear(); start = blank(name, number); side = Side.New }
    fun close() { side = null; clear() }
}

/** The cards of a page. Every list opens them the same way: a tap on the picture. */
@Composable
fun rememberCards(model: Model, people: Map<String, Person>, send: (Action, Person?, String?) -> Unit): Cards {
    val side = rememberSaveable { mutableStateOf<Side?>(null) }
    val person = rememberSaveable { mutableStateOf<String?>(null) }
    val number = rememberSaveable { mutableStateOf<String?>(null) }
    val cards = remember { Cards(side, person, number) }
    val who = people[cards.key] ?: cards.fresh?.takeIf { it.key == cards.key }
    if (cards.side != null && (who != null || cards.key == null)) Card(model, cards, who, people, send)
    return cards
}

private fun Context.say(text: Int) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

private fun Context.copy(number: String) {
    getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(getString(R.string.number), number))
    // Android 13 and later show by themselves what was copied.
    if (android.os.Build.VERSION.SDK_INT < 33) say(R.string.copied)
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalSharedTransitionApi::class)
@Composable
private fun Card(model: Model, cards: Cards, p: Person?, people: Map<String, Person>, send: (Action, Person?, String?) -> Unit) {
    val side = cards.side ?: return
    val look = LocalLook.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gate = remember { Gate() }
    val saved by remember(context) { context.replies }.collectAsStateWithLifecycle(null)
    val own = p?.let { saved?.get(replyKey(it.key)) }
    val inherit = saved?.replyFor(null, stringResource(R.string.reply_1)) ?: stringResource(R.string.reply_1)
    val close = { gate.out?.invoke() ?: cards.close() }
    val scroll = rememberScrollState()
    // Only what belongs to the card that is open.
    val draft = model.draft?.takeIf { it.form.key == if (side == Side.New) null else cards.key }
    var drops by remember { mutableStateOf(false) }
    val writes = side == Side.Edit || side == Side.New
    /** Reads the contact as it is now and turns the card once everything is known. [number] is added to it. */
    fun edit(person: Person, number: String? = null) { scope.launch {
        val form = model.pen.read(person.key)
        if (form == null) { context.say(R.string.contact_gone); return@launch }
        model.draft = Draft(form).apply { if (number != null) { entries.removeAll { it.field == Field.Phone && it.text.isBlank() }; add(Field.Phone, number); focus = null } }
        cards.key = person.key; cards.fresh = person; cards.side = Side.Edit
    } }
    LaunchedEffect(side) {
        drops = false
        if (side == Side.New) {
            val now = cards.start ?: model.draft?.takeIf { it.form.key == null } ?: blank(null, cards.number)
            cards.start = null; model.draft = now
            if (now.shelves.isEmpty()) { now.shelves = model.pen.shelves(); if (now.shelf == null) now.shelf = now.shelves.firstOrNull() }
        } else if (side == Side.Edit && p != null && draft == null) edit(p)
        // Whoever comes back from writing sees the person from the top.
        if (side == Side.Edit) { delay(400); scroll.scrollTo(0) }
    }
    Sheet(close) {
        // While something is written the keyboard takes half of the screen, so the picture steps back.
        val typing = WindowInsets.isImeVisible && side !in listOf(Side.Details, Side.Number)
        val crop = draft?.crop?.takeIf { writes }
        val size by animateDpAsState(if (crop != null) 232.dp else if (typing) 46.dp else 88.dp, spring(.82f, 300f), label = "face")
        val title = when {
            crop != null -> stringResource(R.string.photo_place)
            side == Side.Message -> messageTitle(p?.name)
            side == Side.Edit -> stringResource(R.string.contact_edit)
            side == Side.New -> stringResource(R.string.contact_new)
            side == Side.Delete -> stringResource(R.string.delete_ask, p?.name.orEmpty())
            side == Side.Pick -> stringResource(R.string.add_to_whom)
            side == Side.Number -> "\u2066${cards.number}\u2069"
            else -> p?.name.orEmpty()
        }
        val note = when {
            typing -> null
            crop != null -> stringResource(R.string.photo_hint)
            side == Side.Message -> stringResource(R.string.reply_when)
            side == Side.Delete -> stringResource(R.string.delete_note)
            side == Side.Pick -> "\u2066${cards.number}\u2069"
            // Where someone new will stand is said at once. The choice is further down.
            side == Side.New -> draft?.shelf?.let { stringResource(R.string.kept_in, context.nameOf(it)) }
            else -> null
        }
        CardTitle(title, close, note) {
            val change = stringResource(R.string.photo_change)
            // A narrow screen gives less than it asks for. It stays round.
            Box(Modifier.width(size).aspectRatio(1f).then(if (writes && crop == null) Modifier.tappable(change, depth = .97f) { drops = !drops } else Modifier)) {
                AnimatedContent(crop ?: if (writes && draft != null) draft.face ?: (if (draft.picture != null) null else p) else cards.face ?: p, modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center, transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(240)) using null }, contentKey = { it?.let { x -> if (x is Person) "person" else System.identityHashCode(x).toString() } }, label = "who") { who ->
                    when (who) {
                        is Crop -> CropFace(who, Modifier.fillMaxSize())
                        is ImageBitmap -> Image(who, null, Modifier.fillMaxSize().clip(CircleShape), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                        is Person -> Avatar(who, Modifier.fillMaxSize())
                        else -> Box(Modifier.fillMaxSize().background(look.field, CircleShape), contentAlignment = Alignment.Center) { Icon(Glyphs.person, null, Modifier.fillMaxSize(.43f), tint = look.muted) }
                    }
                }
                // The sign of the camera rises out of the picture when it can be changed.
                val badge by animateFloatAsState(if (writes && crop == null && !typing) 1f else 0f, spring(.55f, 320f), label = "badge")
                if (badge > .01f) Box(Modifier.align(AbsoluteAlignment.BottomRight).absoluteOffset(4.dp, 4.dp).size(34.dp).graphicsLayer { scaleX = badge; scaleY = badge; alpha = badge.coerceAtMost(1f) }.soft(3.dp, CircleShape, look)
                    .background(look.leaf, CircleShape).border(2.dp, look.edge, CircleShape), contentAlignment = Alignment.Center) { Icon(Glyphs.camera, null, Modifier.size(18.dp), tint = Color.White) }
            }
        }
        if (writes && draft != null) Box(Modifier.align(Alignment.CenterHorizontally).padding(horizontal = 14.dp)) { PhotoDrops(draft, drops && crop == null && !typing) { drops = false } }
        SharedTransitionLayout(Modifier.weight(1f, false)) {
            AnimatedContent(if (crop != null) null else side, transitionSpec = {
                (fadeIn(tween(260, 50)) togetherWith fadeOut(tween(210))).using(SizeTransform(false) { _, _ -> spring(.86f, 300f) })
            }, label = "side") { now ->
                // The line of the card opens into the sheet that is written on, and closes into it again.
                val paper = Modifier.sharedBounds(rememberSharedContentState("message"), this, fadeIn(tween(150)), fadeOut(tween(190, 40)),
                    boundsTransform = { _, _ -> spring(.84f, 300f) }, resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds)
                // What leaves keeps what it showed.
                val person = remember { p } ?: p
                val sheet = remember { draft } ?: draft
                when (now) {
                    null -> if (sheet != null) Placing(sheet, gate)
                    Side.Details -> (p ?: person)?.let { who -> Details(model, who, scroll, own, inherit, paper, { cards.side = Side.Message }, { edit(who) }, send) }
                    // Known before anything can be typed over it.
                    Side.Message -> if (saved != null && person != null) MessageEditor(own, inherit, messageTitle(person.name), gate, paper = paper, done = { cards.side = Side.Details }) { context.saveReply(person.key, it) }
                    Side.Edit, Side.New -> if (sheet != null) Writing(model, cards, sheet, person, gate, typing)
                    Side.Delete -> if (person != null) Deleting(model, cards, person, gate)
                    Side.Number -> cards.number?.let { number -> Unknown(model.history, cards, number) { send(it, null, number) } }
                    Side.Pick -> Picking(people.values.toList(), gate, { cards.side = Side.Number }) { edit(it, cards.number) }
                }
            }
        }
    }
}

/** The picture is being moved into its circle, which has grown for it. */
@Composable
private fun Placing(draft: Draft, gate: Gate) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val back = { if (!busy) draft.crop = null }
    DisposableEffect(gate) { gate.out = back; onDispose { if (gate.out === back) gate.out = null } }
    Footer(true, false, false, Modifier.padding(start = 24.dp, end = 24.dp, top = 10.dp, bottom = 18.dp), yes = R.string.photo_take, after = {}, leave = back) {
        val crop = draft.crop ?: return@Footer
        busy = true
        scope.launch {
            val (face, bytes) = withContext(Dispatchers.Default) { crop.cut().let { it.asImageBitmap() to it.jpeg() } }
            draft.face = face; draft.picture = Picture(bytes); draft.crop = null; busy = false
        }
    }
}

/** What a write to the phone's contacts needs first, and the words for what came of it. */
@Stable
private class Consent(private val allowed: () -> Boolean) {
    var explains by mutableStateOf(false)
    var refused by mutableStateOf(false)
    var failed by mutableStateOf<Int?>(null)
    var then: (() -> Unit)? = null
    lateinit var ask: () -> Unit
    /** The first touch says what is about to happen, the second one asks the phone. */
    fun first(act: () -> Unit) { failed = null; refused = false; if (allowed()) { explains = false; act() } else if (!explains) explains = true else { then = act; ask() } }
}
@Composable
private fun rememberLeave(model: Model): Consent {
    val leave = remember { Consent { model.pen.allowed() } }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { given ->
        if (given) { leave.explains = false; leave.then?.invoke() } else leave.refused = true
        leave.then = null
    }
    leave.ask = { permission.launch(android.Manifest.permission.WRITE_CONTACTS) }
    return leave
}
@Composable
private fun Consent.words(): String? = when { refused -> stringResource(R.string.write_refused); failed != null -> stringResource(failed!!); explains -> stringResource(R.string.write_why); else -> null }
private fun Written.words() = when (this) { Written.Changed -> R.string.write_changed; Written.Gone -> R.string.contact_gone; Written.Refused -> R.string.write_refused; else -> R.string.write_failed }

@Composable
private fun Writing(model: Model, cards: Cards, draft: Draft, person: Person?, gate: Gate, typing: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val leave = rememberLeave(model)
    var busy by remember { mutableStateOf(false) }
    var sealed by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    var after by remember { mutableStateOf<Person?>(null) }
    fun back() {
        if (busy) return
        if (draft.changed && !asking) { asking = true; leave.explains = false; leave.failed = null; focus.clearFocus(); return }
        if (draft.form.key != null) cards.side = Side.Details else if (cards.number != null) cards.side = Side.Number else cards.close()
        model.draft = null
    }
    fun write() { scope.launch {
        busy = true
        val form = draft.base
        when (val done = model.pen.write(form, draft.lasting, draft.picture, draft.shelf)) {
            is Written.Saved -> {
                after = model.settle(form.key, done.key, draft.renumbered(), draft.favorite)
                sealed = true
            }
            // Someone else was here. What was typed stays, and the next touch writes it over the contact as it is now.
            Written.Changed -> { draft.rebase(model.pen.read(form.key!!)); leave.failed = R.string.write_changed; busy = false }
            else -> { leave.failed = done.words(); if (done == Written.Refused) leave.refused = true; busy = false }
        }
    } }
    val out by rememberUpdatedState({ back() })
    DisposableEffect(gate) { val mine = { out() }; gate.out = mine; onDispose { if (gate.out === mine) gate.out = null } }
    LaunchedEffect(Unit) { if (draft.form.key == null && !draft.changed) draft.focus = draft.entries.first { it.field == Field.Given }.id }
    LaunchedEffect(draft.changed) { if (!draft.changed) asking = false }
    Column(Modifier.padding(horizontal = 12.dp)) {
        Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState())) {
            ContactForm(draft, busy, if (person == null) null else ({ cards.side = Side.Delete }))
        }
        val words = leave.words()
        Footer(draft.ready, sealed, asking, Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = if (typing) 10.dp else 18.dp), words ?: stringResource(R.string.unsaved).takeIf { asking }, leave.refused || leave.failed != null,
            if (leave.explains && !leave.refused) R.string.write_allow else R.string.save, settings = leave.refused, after = {
                // The card turns back to the person, as the phone has them now.
                cards.face = draft.face ?: cards.face.takeIf { draft.picture == null }
                val now = after
                if (now == null) { context.say(R.string.contact_saved); cards.close() } else { cards.fresh = now; cards.key = now.key; cards.number = null; cards.side = Side.Details }
                model.draft = null
            }, leave = { back() }) { asking = false; focus.clearFocus(); leave.first { write() } }
    }
}

@Composable
private fun Deleting(model: Model, cards: Cards, person: Person, gate: Gate) {
    val scope = rememberCoroutineScope()
    val leave = rememberLeave(model)
    var busy by remember { mutableStateOf(false) }
    var sealed by remember { mutableStateOf(false) }
    val back = { if (!busy) cards.side = Side.Edit }
    DisposableEffect(gate) { gate.out = back; onDispose { if (gate.out === back) gate.out = null } }
    Footer(true, sealed, false, Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 18.dp), leave.words(), leave.refused || leave.failed != null, if (leave.explains && !leave.refused) R.string.write_allow_delete else R.string.delete_yes,
        fill = LocalLook.current.danger, settings = leave.refused, after = { model.draft = null; cards.close() }, leave = back) {
        leave.first { scope.launch {
            busy = true
            val done = model.pen.delete(person.key)
            if (done is Written.Saved || done == Written.Gone) { model.forget(person.key); sealed = true } else { leave.failed = done.words(); leave.refused = done == Written.Refused; busy = false }
        } }
    }
}

/** Who gets the number. Found by typing, like everywhere. */
@Composable
private fun Picking(people: List<Person>, gate: Gate, leave: () -> Unit, choose: (Person) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val shown = remember(people, query) { people.filter { it.matches(query) } }
    DisposableEffect(gate) { gate.out = leave; onDispose { if (gate.out === leave) gate.out = null } }
    Column(Modifier.padding(horizontal = 14.dp)) {
        SearchBar(query, Modifier.padding(horizontal = 6.dp, vertical = 6.dp)) { query = it }
        Box(Modifier.weight(1f, false).heightIn(max = 420.dp)) {
            LazyColumn(Modifier.fadesUnderCard(), contentPadding = PaddingValues(top = 6.dp, bottom = 14.dp)) {
                items(shown, key = { it.key }) { p -> ListRow(p.name, open = { choose(p) }, face = { Avatar(p) }, below = { Text("\u2066${p.lines.firstOrNull()?.raw.orEmpty()}\u2069", color = LocalLook.current.muted, fontSize = 13.sp, lineHeight = 17.sp) }) {} }
                if (shown.isEmpty()) item { Text(stringResource(R.string.empty), Modifier.fillMaxWidth().padding(24.dp), color = LocalLook.current.muted, textAlign = TextAlign.Center) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Details(model: Model, p: Person, scroll: ScrollState, own: String?, inherit: String, paper: Modifier, message: () -> Unit, edit: () -> Unit, send: (Action, Person?, String?) -> Unit) {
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
        MenuRow(stringResource(R.string.contact_edit), Glyphs.pencil, onClick = edit)
    }
}

/** A number outside the contacts. WhatsApp is offered where it is installed, only the chat itself can tell whether the number has it. */
@Composable
private fun Unknown(history: History, cards: Cards, number: String, send: (Action) -> Unit) {
    val context = LocalContext.current
    val chats = remember { listOf("com.whatsapp", "com.whatsapp.w4b").any { runCatching { context.packageManager.getPackageInfo(it, 0) }.isSuccess } }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 16.dp)) {
        Actions(chats, send)
        Spacer(Modifier.height(12.dp))
        MenuRow(stringResource(R.string.save_new), Glyphs.enrol) { cards.start = blank(null, number); cards.side = Side.New }
        MenuRow(stringResource(R.string.save_to), Glyphs.person) { cards.side = Side.Pick }
        MenuRow(stringResource(R.string.copy), Glyphs.copy) { cards.close(); context.copy(number) }
        Past(history, listOf(number))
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
