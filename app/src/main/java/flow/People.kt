package flow

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import kotlinx.coroutines.*

@Composable
fun Circle.titleText() = when (title) {
    "@family" -> stringResource(R.string.family)
    "@work" -> stringResource(R.string.work)
    "@friends" -> stringResource(R.string.friends)
    else -> title
}

private const val FACE_PX = 400

@Composable
fun Avatar(p: Person, modifier: Modifier = Modifier) {
    val (ground, ink) = LocalLook.current.ground(p.name)
    BoxWithConstraints(modifier.aspectRatio(1f).clip(CircleShape).background(ground), contentAlignment = Alignment.Center) {
        val letter = with(LocalDensity.current) { (maxWidth * .34f).toSp() }
        Text(p.name.split(' ').filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1) }.uppercase(),
            Modifier.clearAndSetSemantics {}, color = ink, fontSize = letter, lineHeight = letter * 1.3f, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
        p.photo?.let { uri ->
            val context = LocalContext.current
            val request = remember(uri, p.revision) {
                // One fixed decode size, so the lifted copy finds the picture in memory on its very first frame.
                val key = "$uri-${p.revision}"
                coil.request.ImageRequest.Builder(context).data(uri).size(FACE_PX).precision(coil.size.Precision.INEXACT)
                    .memoryCacheKey(key).placeholderMemoryCacheKey(key).build()
            }
            AsyncImage(request, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

/** Favorites and contacts, with search, adding, arranging and a person's sheets. */
@Composable
fun People(model: Model, page: Page, options: Options, send: (Action, Person?, String?) -> Unit) {
    if (page == Page.Settings) return
    val state by model.address.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { model.refresh() }
    val db = model.db
    val loaded by remember(db) { db.stars() }.collectAsStateWithLifecycle(null)
    val stars = loaded.orEmpty()
    val groups by remember(db) { db.groups() }.collectAsStateWithLifecycle(emptyList())
    val members by remember(db) { db.members() }.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    var adding by rememberSaveable { mutableStateOf(false) }
    var picked by rememberSaveable { mutableStateOf(listOf<String>()) }
    var query by rememberSaveable { mutableStateOf("") }
    val group by model.group.collectAsStateWithLifecycle()
    val editing by model.arranging.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf<String?>(null) }
    val answers by remember(db) { db.answers() }.collectAsStateWithLifecycle(emptyList())
    BackHandler(editing && page == Page.Favorites) { model.arranging.value = false }
    LaunchedEffect(groups, loaded, editing) {
        if (groups.isNotEmpty() && groups.none { it.id == group }) model.group.value = 0
        if (editing) query = ""
        if (loaded?.isEmpty() == true) model.arranging.value = false
    }
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    // Typing on the favorites page looks through everyone, so the grid gives way to the list.
    val grid = page == Page.Favorites && !adding && query.isBlank()
    val people = state.people
    val byKey = remember(people) { people.associateBy { it.key } }
    val saved = remember(stars) { stars.associateBy { it.key } }
    val found by key(grid) { produceState<List<Person>?>(null, people, stars, members, group, query) {
        val q = clean(query)
        val selected = group
        val favorites = stars
        val links = members
        if (q.isNotEmpty()) delay(150)
        value = withContext(Dispatchers.Default) {
            if (grid) {
                val keys = links.filter { it.groupId == selected }.map { it.key }.toSet()
                favorites.filter { selected == 0L || it.key in keys }.mapNotNull { byKey[it.key] }
            } else if (q.isEmpty()) people else people.filter { it.matchesClean(q) }
        }
    } }
    val filtered = found.orEmpty()
    fun finish() { picked = emptyList(); adding = false; query = "" }
    BackHandler(query.isNotEmpty() && !adding) { query = "" }
    BackHandler(adding) { finish() }
    Column(Modifier.fillMaxSize().singleTouch(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (page == Page.Keypad) {
            Keypad(people, { detail = it.key }, model.history, send)
            return@Column
        }
        val ready = !state.denied && !state.error
        val arranging = editing && page == Page.Favorites
        val low = LocalConfiguration.current.screenHeightDp < 480
        Column(Modifier.clears(LocalStage.current)) {
            Spacer(Modifier.height(if (low) 4.dp else 12.dp))
            if (arranging) Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(group == 0L, stringResource(R.string.all)) { model.group.value = 0 }
                groups.forEach { g -> Pill(group == g.id, g.titleText()) { model.group.value = g.id } }
            } else if (ready) SearchBar(query, Modifier.padding(horizontal = 20.dp), adding) { query = it }
            if (!low || arranging || adding) {
                Spacer(Modifier.height(if (low) 0.dp else 14.dp))
                TitleRow(stringResource(when { adding -> R.string.add; arranging -> R.string.arrange; page == Page.Contacts || !grid -> R.string.contacts; else -> R.string.favorites })
                    .let { base -> if (grid && !arranging) groups.find { it.id == group }?.titleText() ?: base else base }) {
                    when {
                        adding -> TextAction(stringResource(R.string.done) + " (${picked.size})", strong = true) {
                            val keys = picked
                            scope.launch { db.add(keys) }
                            finish()
                        }
                        arranging -> {
                            TextAction(stringResource(R.string.add_short), Glyphs.plus) { model.arranging.value = false; adding = true; query = "" }
                            TextAction(stringResource(R.string.done), strong = true) { model.arranging.value = false }
                        }
                        grid && ready && stars.isNotEmpty() -> TextAction(stringResource(R.string.edit), Glyphs.edit) { model.arranging.value = true }
                    }
                }
                Spacer(Modifier.height(if (low) 0.dp else 8.dp))
            }
        }
        if (state.busy || loaded == null || (state.partial && !grid && !state.error)) {
            CircularProgressIndicator(Modifier.padding(top = 48.dp), strokeWidth = 3.dp); return@Column
        }
        if (!ready) {
            Notice(Glyphs.account, stringResource(if (state.denied) R.string.why else R.string.error),
                stringResource(if (state.denied) R.string.allow else R.string.retry), true) {
                if (state.denied) permission.launch(Manifest.permission.READ_CONTACTS) else model.refresh()
            }
            return@Column
        }
        if (grid) {
            if (stars.isEmpty()) Notice(Glyphs.star, stringResource(R.string.welcome), stringResource(R.string.add)) { adding = true }
            else FavoritesGrid(filtered, options, arranging, Modifier.weight(1f), { keys -> scope.launch { db.reorder(keys) } },
                if (arranging) null else rememberLog(model.history).let { log -> { Newest(log, people, send) } }) { action, p ->
                when (action) {
                    Action.None -> Unit
                    Action.Menu -> menu = p.key
                    Action.Details -> detail = p.key
                    else -> send(action, p, null)
                }
            }
        } else Row(Modifier.weight(1f)) {
            val list = rememberLazyListState()
            LazyColumn(Modifier.weight(1f).fadesUnder(), list, PaddingValues(start = 12.dp, top = 6.dp, bottom = LocalBottom.current)) {
                itemsIndexed(filtered, key = { _, item -> item.key }) { i, p ->
                    val star = p.key in saved
                    fun toggle() {
                        if (star) return
                        picked = if (p.key in picked) picked - p.key else picked + p.key
                    }
                    ListRow(p.name, last = i == filtered.lastIndex, active = detail == p.key, open = { if (adding) toggle() else detail = p.key }, face = { Avatar(p) },
                        swipe = if (adding) null else swipe(p.chats) { send(it, p, null) }) {
                        if (adding) Checkbox(star || p.key in picked, if (star) null else { _ -> toggle() })
                        else RoundCall(p.name) { send(Action.Call, p, null) }
                    }
                }
            }
            if (query.isEmpty()) LetterRail(filtered, Modifier.width(30.dp).fillMaxHeight().padding(top = 8.dp, bottom = LocalBottom.current)) { index ->
                scope.launch { list.scrollToItem(index) }
            } else Spacer(Modifier.width(12.dp))
        }
        if (found?.isEmpty() == true && (!grid || stars.isNotEmpty())) Text(stringResource(R.string.empty), Modifier.padding(bottom = LocalBottom.current + 60.dp),
            color = LocalLook.current.muted)
    }
    byKey[menu]?.let { p ->
        Sheet({ menu = null }) {
            PersonTitle(p) { menu = null }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 16.dp)) {
                Actions(p.chats) { menu = null; send(it, p, null) }
                Spacer(Modifier.height(12.dp))
                listOfNotNull(R.string.details, R.string.preferred.takeIf { p.lines.size > 1 }).forEach { label ->
                    MenuRow(stringResource(label)) { menu = null; detail = p.key }
                }
                MenuRow(stringResource(R.string.arrange)) { menu = null; model.arranging.value = true }
                MenuRow(stringResource(R.string.remove)) { menu = null; scope.launch { db.unfavorite(p.key, p.starred) } }
            }
        }
    }
    byKey[detail]?.let { p ->
        val star = saved[p.key]
        Sheet({ detail = null }) {
            PersonTitle(p) { detail = null }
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
                    val slide = remember { Slide() }
                    Box(Modifier.pulls(slide, pull)) {
                        Behind(slide, pull)
                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).graphicsLayer { translationX = slide.shift }.offers(pull)
                            .tappable(depth = .985f) { send(Action.Call, p, line.raw) }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (several) RadioButton(line == own, { scope.launch { db.remember(p.key, line.raw) } })
                            Column(Modifier.weight(1f)) {
                                Text("\u2066${line.raw}\u2069", style = MaterialTheme.typography.bodyLarge)
                                Text(line.label, style = MaterialTheme.typography.bodySmall, color = LocalLook.current.muted)
                            }
                            Icon(Glyphs.receiver, null, Modifier.padding(horizontal = 6.dp).size(19.dp), tint = LocalLook.current.tone(Action.Call).ink)
                        }
                    }
                }
                if (several) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(answer == ASK, { scope.launch { db.remember(p.key, ASK) } })
                    Text(stringResource(R.string.ask), style = MaterialTheme.typography.bodyLarge)
                }
                if (star != null) {
                    Section(stringResource(R.string.groups))
                    groups.forEach { g ->
                        val link = Member(p.key, g.id)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(link in members, { scope.launch { if (it) db.join(link) else db.leave(link) } })
                            Text(g.titleText(), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp, horizontal = 10.dp), color = LocalLook.current.line)
                MenuRow(stringResource(if (star == null) R.string.add else R.string.remove)) {
                    scope.launch { if (star == null) db.add(listOf(p.key)) else db.unfavorite(p.key, p.starred) }
                }
                MenuRow(stringResource(R.string.editor)) {
                    if (!context.launchSafe(Intent(Intent.ACTION_EDIT, p.key.toUri())))
                        android.widget.Toast.makeText(context, R.string.unavailable, android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}

/** Rows dissolve into the page where they pass under the title. */
@Composable
fun Modifier.fadesUnder(): Modifier {
    val canvas = LocalLook.current.canvas
    return drawWithContent {
        drawContent()
        drawRect(Brush.verticalGradient(listOf(canvas, canvas.copy(alpha = 0f)), 0f, 16.dp.toPx()), size = size.copy(height = 16.dp.toPx()))
    }
}

/** Centered explanation with one clear step, used for empty pages and permissions. */
@Composable
fun ColumnScope.Notice(icon: ImageVector, text: String, button: String, settings: Boolean = false, act: () -> Unit) {
    val look = LocalLook.current
    val context = LocalContext.current
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 36.dp).padding(bottom = LocalBottom.current),
        verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(92.dp).background(Brush.radialGradient(listOf(look.mint.copy(alpha = .8f), look.mint.copy(alpha = 0f))), CircleShape), contentAlignment = Alignment.Center) {
            Box(Modifier.size(60.dp).soft(6.dp, CircleShape, look).background(look.node, CircleShape).border(1.2.dp, look.edge, CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(30.dp), tint = look.star)
            }
        }
        Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
        MainButton(button, onClick = act)
        if (settings) TextAction(stringResource(R.string.app_settings)) {
            context.launchSafe(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))
        }
    }
}

@Composable
private fun PersonTitle(p: Person, close: () -> Unit) = Box(Modifier.fillMaxWidth().padding(top = 8.dp)) {
    Box(Modifier.align(Alignment.TopEnd).padding(end = 8.dp).size(48.dp).tappable(stringResource(R.string.close), onClick = close), contentAlignment = Alignment.Center) {
        Icon(Glyphs.close, null, Modifier.size(19.dp), tint = LocalLook.current.muted)
    }
    Column(Modifier.align(Alignment.Center).padding(top = 18.dp, start = 48.dp, end = 48.dp, bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Avatar(p, Modifier.size(88.dp))
        Text(p.name, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun Section(text: String, inset: Dp = 10.dp) = Text(text, Modifier.padding(top = 10.dp, bottom = 2.dp, start = inset).semantics { heading() },
    style = MaterialTheme.typography.titleSmall, color = LocalLook.current.accent)

@Composable
fun MenuRow(text: String, inset: Dp = 10.dp, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val look = LocalLook.current
    val fill by animateColorAsState(if (pressed) look.pressed else look.pressed.copy(alpha = 0f), label = "row")
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).background(fill, RoundedCornerShape(14.dp))
        .clickable(source, null, role = Role.Button, onClick = onClick).padding(horizontal = inset, vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

/** The three direct actions in the colors they have in the ring. */
@Composable
private fun Actions(chats: Boolean, send: (Action) -> Unit) {
    val look = LocalLook.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        listOf(Action.Call, Action.Chat, Action.Sms).filter { it != Action.Chat || chats }.forEach { a ->
            val tone = look.tone(a)
            Column(Modifier.widthIn(min = 72.dp).tappable { send(a) }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(52.dp).soft(4.dp, CircleShape, look).background(tone.pale, CircleShape).border(1.2.dp, look.edge, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(a.glyph(), null, Modifier.size(24.dp), tint = tone.ink)
                }
                Text(stringResource(a.label), Modifier.padding(top = 6.dp), fontSize = 14.sp, color = look.soft)
            }
        }
    }
}

/** One line of a list: a round face, a name, an optional second line and something to press at the end. It can be pulled to both sides. */
@Composable
fun ListRow(title: String, last: Boolean, active: Boolean = false, open: (() -> Unit)?, face: @Composable () -> Unit,
            tint: Color = LocalLook.current.ink, swipe: Swipe? = null, below: (@Composable () -> Unit)? = null, trailing: @Composable () -> Unit) {
    val look = LocalLook.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val fill by animateColorAsState(if (pressed || active) look.pressed else look.pressed.copy(alpha = 0f), label = "row")
    val slide = remember { Slide() }
    Column(Modifier.padding(horizontal = 8.dp)) {
        Box(Modifier.pulls(slide, swipe)) {
            if (swipe != null) Behind(slide, swipe)
            Row(Modifier.fillMaxWidth().heightIn(min = 66.dp).graphicsLayer { translationX = slide.shift }.gives(source, .985f).background(fill, RoundedCornerShape(18.dp)).offers(swipe)
                .then(if (open == null) Modifier else Modifier.clickable(source, null, role = Role.Button, onClick = open)).padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(50.dp)) { face() }
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(title, color = tint, fontSize = 17.sp, lineHeight = 23.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    below?.invoke()
                }
                trailing()
            }
        }
        if (!last) HorizontalDivider(Modifier.padding(start = 72.dp, end = 8.dp), color = look.line)
    }
}

@Composable
fun RoundCall(name: String, call: () -> Unit) {
    val look = LocalLook.current
    val tone = look.tone(Action.Call)
    Box(Modifier.size(48.dp).tappable(stringResource(R.string.call) + " " + name, onClick = call), contentAlignment = Alignment.Center) {
        Box(Modifier.size(40.dp).background(tone.pale, CircleShape).border(1.dp, look.edge, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Glyphs.receiver, null, Modifier.size(19.dp), tint = tone.ink)
        }
    }
}

/** First index of every rail letter that has a contact. Other scripts, digits and symbols share the last entry. */
fun railTargets(names: List<String>, letters: List<Char>): Map<Char, Int> = buildMap {
    names.forEachIndexed { i, name ->
        val first = name.trim().firstOrNull()?.uppercaseChar()
        putIfAbsent(if (first != null && first in letters) first else '#', i)
    }
}

fun railLetters(hebrew: Boolean) = if (hebrew) "אבגדהוזחטיכלמנסעפצקרשת".toList() else ('A'..'Z').toList()

@Composable
private fun LetterRail(people: List<Person>, modifier: Modifier, jump: (Int) -> Unit) {
    val hebrew = LocalConfiguration.current.locales[0].language in listOf("he", "iw")
    val letters = remember(hebrew) { railLetters(hebrew) }
    val targets = remember(people, letters) { railTargets(people.map { it.name }, letters) }
    val rail = letters + '#'
    val look = LocalLook.current
    // Search and scrolling cover the same ground for screen readers, so the tiny letters stay out of their way.
    BoxWithConstraints(modifier.clearAndSetSemantics {}.pointerInput(targets) {
        awaitEachGesture {
            var last = -1
            fun pick(y: Float) {
                val i = (y / size.height * rail.size).toInt().coerceIn(rail.indices)
                if (i == last) return
                last = i
                (i downTo 0).firstNotNullOfOrNull { targets[rail[it]] }.let { jump(it ?: 0) }
            }
            var change = awaitFirstDown()
            while (true) {
                change.consume()
                pick(change.position.y)
                change = awaitPointerEvent().changes.firstOrNull { it.id == change.id } ?: break
                if (!change.pressed) break
            }
        }
    }) {
        val step = maxHeight / rail.size
        val text = with(LocalDensity.current) { minOf(step * .74f, 14.dp).toSp() }
        val skip = if (step < 11.dp) 2 else 1
        Column(Modifier.fillMaxSize()) {
            rail.forEachIndexed { i, c ->
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (i % skip == 0 || c == '#') Text(c.toString(), Modifier.wrapContentHeight(unbounded = true), fontSize = text * (if (skip == 2) 1.6f else 1f),
                        fontWeight = FontWeight.Medium, color = if (c in targets) look.ink else look.muted.copy(alpha = .6f), maxLines = 1)
                }
            }
        }
    }
}
