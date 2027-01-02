package flow

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.*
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
    val here = LocalHere.current
    BackHandler(here && editing && page == Page.Favorites) { model.arranging.value = false }
    LaunchedEffect(groups, loaded, editing) {
        if (groups.isNotEmpty() && groups.none { it.id == group }) model.group.value = 0
        if (editing) query = ""
        if (loaded?.isEmpty() == true) model.arranging.value = false
    }
    // Typing on the favorites page looks through everyone, so the grid gives way to the list.
    val grid = page == Page.Favorites && !adding && query.isBlank()
    val people = state.people
    val byKey = remember(people) { people.associateBy { it.key } }
    val cards = rememberCards(model, byKey, send)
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
    BackHandler(here && query.isNotEmpty() && !adding) { query = "" }
    BackHandler(here && adding) { finish() }
    Column(Modifier.fillMaxSize().singleTouch(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (page == Page.Keypad) {
            Keypad(people, { cards.open(it.key) }, { cards.dial(it) }, model.history, send)
            return@Column
        }
        val ready = !state.denied && !state.error
        val arranging = editing && page == Page.Favorites
        val low = LocalConfiguration.current.screenHeightDp < 480
        Column(Modifier.clears(LocalStage.current)) {
            Spacer(Modifier.height(if (low) 4.dp else 12.dp))
            if (arranging) Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).keeps().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp).selectableGroup(),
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
                        page == Page.Contacts && ready -> TextAction(stringResource(R.string.contact_new), Glyphs.enrol) { cards.create() }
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
                if (arranging) null else (LocalLog.current ?: rememberLog(model.history)).let { log -> { Newest(log, people, cards, send) } }) { action, p ->
                when (action) {
                    Action.None -> Unit
                    Action.Menu -> menu = p.key
                    Action.Details -> cards.open(p.key)
                    else -> send(action, p, null)
                }
            }
        } else Row(Modifier.weight(1f)) {
            val list = rememberLazyListState()
            val letters = query.isEmpty()
            Box(Modifier.weight(1f)) {
                LazyColumn(Modifier.fillMaxSize().fadesUnder(), list, PaddingValues(start = if (letters) 15.dp else 12.dp, end = if (letters) 14.dp else 0.dp, top = 6.dp, bottom = LocalBottom.current)) {
                    items(filtered, key = { it.key }) { p ->
                        val star = p.key in saved
                        fun toggle() {
                            if (star) return
                            picked = if (p.key in picked) picked - p.key else picked + p.key
                        }
                        ListRow(p.name, active = cards.person == p.key, open = { if (adding) toggle() else cards.open(p.key) }, face = { Avatar(p) },
                            swipe = if (adding) null else swipe(p.chats) { send(it, p, null) }, beside = if (letters) Beside.Letters else Beside.Glass) { travel ->
                            if (adding) (star || p.key in picked).let { on ->
                                Box(Modifier.size(48.dp).toggleable(on, remember { MutableInteractionSource() }, null, !star, Role.Checkbox) { toggle() }, contentAlignment = Alignment.Center) { Mark(on, enabled = !star) }
                            }
                            else RoundCall(p.name, travel) { send(Action.Call, p, null) }
                        }
                    }
                }
                Veil()
            }
            if (letters) LetterRail(filtered, Modifier.width(30.dp).fillMaxHeight().padding(top = 8.dp, bottom = LocalBottom.current)) { index ->
                scope.launch { list.scrollToItem(index) }
            } else Spacer(Modifier.width(12.dp))
        }
        if (found?.isEmpty() == true && (!grid || stars.isNotEmpty())) Column(Modifier.padding(bottom = LocalBottom.current + 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.empty), color = LocalLook.current.muted)
            if (query.isNotBlank() && !adding) TextAction(stringResource(R.string.contact_new), Glyphs.enrol, strong = true) {
                val number = query.trim().takeIf { it.matches(Regex("[+0-9*# ().-]+")) }
                cards.create(query.trim().takeIf { number == null }, number)
            }
        }
    }
    byKey[menu]?.let { p ->
        Sheet({ menu = null }) {
            PersonTitle(p) { menu = null }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 16.dp)) {
                Actions(p.chats) { menu = null; send(it, p, null) }
                Spacer(Modifier.height(12.dp))
                listOfNotNull(R.string.details to Glyphs.person, (R.string.preferred to Glyphs.receiver).takeIf { p.lines.size > 1 }).forEach { (label, icon) ->
                    MenuRow(stringResource(label), icon) { menu = null; cards.open(p.key) }
                }
                MenuRow(messageTitle(p.name), Glyphs.bubble, LocalLook.current.tone(Action.Sms).ink) { menu = null; cards.open(p.key, Side.Message) }
                MenuRow(stringResource(R.string.arrange), Glyphs.edit) { menu = null; model.arranging.value = true }
                MenuRow(stringResource(R.string.remove), Glyphs.star, LocalLook.current.star) { menu = null; scope.launch { db.unfavorite(p.key, p.starred) } }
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

/** The same inside a card, whose ground is not one color: the rows themselves grow transparent. */
fun Modifier.fadesUnderCard(): Modifier = graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
    drawContent()
    val edge = 12.dp.toPx()
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), 0f, edge), size = size.copy(height = edge), blendMode = BlendMode.DstIn)
    drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height - edge, size.height), topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - edge), size = size.copy(height = edge), blendMode = BlendMode.DstIn)
}

/**
 * Stands last in the box of a list that [fadesUnder]. What has almost dissolved there is not to be hit any more: a finger that
 * starts right under the title moves the screen and never the picture or the row that has just passed below it.
 */
@Composable
fun BoxScope.Veil() = Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(12.dp).pointerInput(Unit) {})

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
fun Section(text: String, inset: Dp = 10.dp) = Text(text, Modifier.padding(top = 10.dp, bottom = 2.dp, start = inset).semantics { heading() },
    style = MaterialTheme.typography.titleSmall, color = LocalLook.current.accent)

/** Something to do in a card: a sign in a small bubble and its words. When the words change they roll over, with the sign. */
@Composable
fun MenuRow(text: String, icon: ImageVector, tint: Color = LocalLook.current.soft, value: String? = null, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val look = LocalLook.current
    val fill by animateColorAsState(if (pressed) look.pressed else look.pressed.copy(alpha = 0f), label = "row")
    val ink by animateColorAsState(tint, tween(260), label = "sign")
    val turn = { ContentTransform(fadeIn(tween(200, 60)) + slideInVertically(tween(260)) { it / 3 }, fadeOut(tween(120)) + slideOutVertically(tween(200)) { -it / 3 }, sizeTransform = SizeTransform(false)) }
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).gives(source, .985f).background(fill, CircleShape)
        .clickable(source, null, role = Role.Button, onClick = onClick).padding(horizontal = 6.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).soft(2.dp, CircleShape, look).background(look.node, CircleShape).border(1.dp, look.edge, CircleShape), contentAlignment = Alignment.Center) {
            AnimatedContent(icon, transitionSpec = { (fadeIn(tween(200)) + scaleIn(spring(.6f, 420f), .5f)) togetherWith fadeOut(tween(120)) }, label = "sign") { Icon(it, null, Modifier.size(20.dp), tint = ink) }
        }
        AnimatedContent(text, Modifier.weight(1f), { turn() }, label = "words") { Text(it, style = MaterialTheme.typography.bodyLarge) }
        if (value != null) {
            AnimatedContent(value, Modifier, { turn() }, label = "value") { Text(it, color = look.soft, fontSize = 15.sp, maxLines = 1) }
            Icon(Glyphs.onward, null, Modifier.padding(end = 8.dp).size(15.dp).scale(if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f, 1f), tint = look.faint)
        }
    }
}

/** The three direct actions in the colors they have in the ring. */
@Composable
fun Actions(chats: Boolean, send: (Action) -> Unit) {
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

/** One line of a list, a capsule: a picture as its round end, a name, an optional second line and something to press at the end. */
@Composable
fun ListRow(title: String, active: Boolean = false, open: (() -> Unit)?, face: @Composable () -> Unit, meet: (() -> Unit)? = null,
            tint: Color = LocalLook.current.ink, swipe: Swipe? = null, beside: Beside = Beside.Glass, below: (@Composable () -> Unit)? = null, trailing: @Composable (Travel) -> Unit) {
    val look = LocalLook.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    // Read while drawing, so that a press composes nothing on its way.
    val fill = animateColorAsState(if (pressed || active) look.pressed.copy(alpha = .75f) else look.pressed.copy(alpha = 0f), label = "row")
    Pulled(swipe, Modifier.padding(vertical = 4.4.dp), beside, press = { fill.value }) { travel ->
        Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).then(travel.moves).gives(source, .985f).then(travel.body).offers(swipe)
            .then(if (open == null) Modifier else Modifier.clickable(source, null, role = Role.Button, onClick = open)).padding(horizontal = 5.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).then(if (meet == null) Modifier else Modifier.tappable(stringResource(R.string.details) + " " + title, onClick = meet))) { face() }
            Column(Modifier.weight(1f).padding(start = 11.dp, end = 8.dp).then(travel.text)) {
                Text(title, color = tint, fontSize = 17.sp, lineHeight = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                below?.invoke()
            }
            trailing(travel)
        }
    }
}

/** The call button at the end of a row. Where the whole row calls it is only a sign and [call] stays empty. */
@Composable
fun RoundCall(name: String, travel: Travel, call: (() -> Unit)?) {
    val look = LocalLook.current
    val tone = look.tone(Action.Call)
    Box(Modifier.size(48.dp).then(travel.call).then(if (call == null) Modifier else Modifier.tappable(stringResource(R.string.call) + " " + name, onClick = call))
        .drawBehind {
            // On the slim strip of a pull there is no room for the circle, the handset stands alone.
            val shown = travel.disc()
            drawCircle(tone.pale, 19.5.dp.toPx(), alpha = shown)
            drawCircle(look.edge, 19.5.dp.toPx(), alpha = shown, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        }, contentAlignment = Alignment.Center) {
        Icon(Glyphs.receiver, null, Modifier.size(19.dp), tint = tone.ink)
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
    BoxWithConstraints(modifier.clearAndSetSemantics {}.keeps(whole = true).pointerInput(targets) {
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
