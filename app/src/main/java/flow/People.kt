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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import kotlin.math.roundToInt
import kotlinx.coroutines.*

@Composable
fun Circle.titleText() = when (title) {
    "@family" -> stringResource(R.string.family)
    "@work" -> stringResource(R.string.work)
    "@friends" -> stringResource(R.string.friends)
    else -> title
}

/** Group markers follow the reference. Groups the user creates have no icon. */
private val Circle.icon get() = when (title) {
    "@family" -> Glyphs.peopleFull
    "@work" -> Glyphs.briefcase
    "@friends" -> Glyphs.heart
    else -> null
}

private const val FACE_PX = 400

@Composable
fun Avatar(p: Person, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    BoxWithConstraints(modifier.aspectRatio(1f).clip(CircleShape).background(Brush.verticalGradient(
        if (look.dark) listOf(Color(0xff54452f), Color(0xff382d1e)) else listOf(Color(0xfff6ebdb), Color(0xffe2c9a4)))),
        contentAlignment = Alignment.Center) {
        val letter = with(LocalDensity.current) { (maxWidth * .34f).toSp() }
        Text(p.name.split(' ').filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1) }.uppercase(),
            Modifier.clearAndSetSemantics {}, color = if (look.dark) Color(0xfff0d6a8) else Color(0xff6d4819),
            fontSize = letter, lineHeight = letter * 1.3f, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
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

/** Avatar in its champagne ring. [live] from 0 to 1 marks a long press, or with [halo] the picture being arranged. */
@Composable
fun Portrait(p: Person, modifier: Modifier = Modifier, ring: Dp = 2.6.dp, live: Float = 0f, halo: Boolean = false) {
    val look = LocalLook.current
    Box(modifier.aspectRatio(1f).drawBehind {
        if (halo && live > 0f) drawCircle(Brush.radialGradient(.76f to Color(0xfff3c877).copy(alpha = .7f * live), 1f to Color.Transparent,
            radius = size.width * .65f), size.width * .65f)
    }.soft(7.dp, CircleShape, look).background(Gold.ring, CircleShape)
        .background((if (halo) Gold.ringLive else Gold.ringHeld).copy(alpha = live.coerceIn(0f, 1f)), CircleShape)
        .padding(ring + 1.2.dp * live)) { Avatar(p, Modifier.fillMaxSize()) }
}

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
    var group by rememberSaveable { mutableLongStateOf(0L) }
    val editing by model.arranging.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf<String?>(null) }
    BackHandler(editing && page == Page.Favorites) { model.arranging.value = false }
    LaunchedEffect(groups, loaded, editing) {
        if (editing || groups.none { it.id == group }) group = 0
        if (editing) query = ""
        if (loaded?.isEmpty() == true) model.arranging.value = false
    }
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    val grid = page == Page.Favorites && !adding
    val people = state.people
    val byKey = remember(people) { people.associateBy { it.key } }
    val saved = remember(stars) { stars.associateBy { it.key } }
    val found by key(grid, people, stars, group, members, query) { produceState<List<Person>?>(null, people, stars, members, group, grid, query) {
        val q = clean(query)
        val selected = group
        val favorites = stars
        val links = members
        if (q.isNotEmpty()) delay(150)
        value = withContext(Dispatchers.Default) {
            val keys = links.filter { it.groupId == selected }.map { it.key }.toSet()
            val base = if (grid) favorites.filter { selected == 0L || it.key in keys }.mapNotNull { byKey[it.key] } else people
            if (q.isEmpty()) base else base.filter { it.matchesClean(q) }
        }
    }
    }
    val filtered = found.orEmpty()
    fun finish() { picked = emptyList(); adding = false; query = ""; group = 0 }
    BackHandler(adding) { finish() }
    var searching by rememberSaveable { mutableStateOf(false) }
    val field = searching || adding
    BackHandler(searching && !adding) { searching = false; query = "" }
    Column(Modifier.fillMaxSize().singleTouch(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (page == Page.Keypad) {
            Keypad(people, { detail = it.key }) { send(Action.Call, null, it) }
            return@Column
        }
        val ready = !state.denied && !state.error
        Header(leading = {
            if (grid && !editing && !field && ready) GlyphButton(Glyphs.plus, stringResource(R.string.add)) { adding = true; query = "" }
        }, trailing = {
            when {
                adding -> TextButton({
                    val keys = picked
                    scope.launch { db.add(keys) }
                    finish()
                }) { Text(stringResource(R.string.done) + " (${picked.size})") }
                editing && grid -> TextButton({ model.arranging.value = false }) { Text(stringResource(R.string.done)) }
                searching -> GlyphButton(Glyphs.close, stringResource(R.string.close_search)) { searching = false; query = "" }
                ready -> GlyphButton(Glyphs.search, stringResource(R.string.search)) { searching = true }
            }
        }) {
            when {
                field && ready -> SearchField(query, Modifier.fillMaxWidth()
                    .padding(start = 6.dp, end = if (adding) 96.dp else 52.dp), searching && !adding) { query = it }
                editing && grid -> Title(stringResource(R.string.arrange))
                grid -> Logo()
                else -> Title(stringResource(R.string.contacts))
            }
        }
        if (state.busy || loaded == null || (state.partial && !grid && !state.error)) {
            CircularProgressIndicator(Modifier.padding(top = 48.dp)); return@Column
        }
        if (!ready) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 36.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
                Emblem(Glyphs.people)
                Text(stringResource(if (state.denied) R.string.why else R.string.error), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyLarge)
                GoldButton(stringResource(if (state.denied) R.string.allow else R.string.retry)) {
                    if (state.denied) permission.launch(Manifest.permission.READ_CONTACTS) else model.refresh()
                }
                TextButton({ context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    "package:${context.packageName}".toUri())) }) { Text(stringResource(R.string.settings)) }
            }
            return@Column
        }
        if (grid) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                Row(Modifier.horizontalScroll(rememberScrollState()).widthIn(min = maxWidth).padding(start = 14.dp, end = 14.dp, top = 4.dp).selectableGroup(),
                    horizontalArrangement = if (maxWidth < 520.dp) Arrangement.SpaceBetween else Arrangement.Start) {
                    Pill(group == 0L, stringResource(R.string.all), modifier = Modifier.widthIn(min = 74.dp)) { group = 0 }
                    groups.forEach { g ->
                        Pill(group == g.id, g.titleText(), g.icon, if (g.title == "@friends") Gold.deep else LocalLook.current.ink,
                            Modifier.padding(start = 8.dp)) { group = g.id }
                    }
                }
            }
            if (stars.isEmpty()) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 36.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
                    Emblem(Glyphs.starFull)
                    Text(stringResource(R.string.welcome), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                    GoldButton(stringResource(R.string.add)) { adding = true }
                }
            } else BoxWithConstraints(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                // The setting describes a phone held upright. Wide windows add columns instead of blowing pictures up.
                val columns = maxOf(minOf(options.columns, ((maxWidth.value + 8) / 56).toInt().coerceAtLeast(1)), (maxWidth / 136.dp).toInt())
                val cell = maxWidth / columns
                val face = minOf(cell * listOf(.64f, .765f, .88f)[options.size], listOf(96, 124, 148)[options.size].dp, maxOf(maxHeight * .62f, 48.dp))
                val gridState = rememberLazyGridState()
                // Three rows breathe on tall phones, as they fill the page in the reference.
                val line = minOf(face, cell - 8.dp) + 7.dp + with(LocalDensity.current) { listOf(20, 24, 28)[options.font].sp.toDp() }
                val gap = if (columns == 3) ((maxHeight - 74.dp) / 3 - line).coerceIn(20.dp, 34.dp) else 16.dp
                var dragging by remember { mutableStateOf<String?>(null) }
                var delta by remember { mutableStateOf(Offset.Zero) }
                fun reorder(from: String, to: String?) {
                    val keys = stars.map { it.key }.toMutableList()
                    val index = keys.indexOf(to)
                    if (index < 0 || !keys.remove(from)) return
                    keys.add(index, from)
                    scope.launch { db.reorder(keys) }
                }
                val earlier = stringResource(R.string.earlier)
                val later = stringResource(R.string.later)
                LazyVerticalGrid(GridCells.Fixed(columns), state = gridState, contentPadding = PaddingValues(top = 32.dp, bottom = 40.dp),
                    verticalArrangement = Arrangement.spacedBy(gap)) {
                    itemsIndexed(filtered, key = { _, p -> p.key }) { index, p ->
                        val drag = if (dragging == p.key) delta else Offset.Zero
                        Column(Modifier.zIndex(if (dragging == p.key) 1f else 0f)
                            .offset { IntOffset(drag.x.roundToInt(), drag.y.roundToInt()) }.padding(horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            val avatar = Modifier.size(minOf(face, cell - 8.dp))
                            if (editing) {
                                Portrait(p, avatar.semantics {
                                    contentDescription = p.name
                                    customActions = listOf(CustomAccessibilityAction(earlier) {
                                        reorder(p.key, filtered.getOrNull(index-1)?.key); true
                                    }, CustomAccessibilityAction(later) {
                                        reorder(p.key, filtered.getOrNull(index+1)?.key); true
                                    })
                                }.pointerInput(p.key, filtered) {
                                    detectDragGestures(onDragStart = { dragging = p.key; delta = Offset.Zero },
                                        onDragCancel = { dragging = null }, onDragEnd = {
                                            val visible = gridState.layoutInfo.visibleItemsInfo
                                            visible.find { it.key == p.key }?.let { item ->
                                                val x = item.offset.x + item.size.width / 2 + delta.x
                                                val y = item.offset.y + item.size.height / 2 + delta.y
                                                val target = visible.find { x >= it.offset.x && x < it.offset.x + it.size.width &&
                                                    y >= it.offset.y && y < it.offset.y + it.size.height }
                                                reorder(p.key, target?.key as? String)
                                            }
                                            dragging = null
                                        }) { change, distance -> change.consume(); delta += distance }
                                }, live = if (dragging == p.key) 1f else 0f, halo = true)
                                Text(p.name, Modifier.padding(top = 7.dp), fontSize = listOf(15, 18, 21)[options.font].sp,
                                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Row {
                                    IconButton({ reorder(p.key, filtered.getOrNull(index-1)?.key) }, enabled = index > 0) {
                                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, earlier)
                                    }
                                    if (columns <= 3) IconButton({ reorder(p.key, filtered.getOrNull(index+1)?.key) }, enabled = index < filtered.lastIndex) {
                                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, later)
                                    }
                                }
                            } else Tile(p, options, avatar) { action ->
                                when (action) {
                                    Action.None -> Unit
                                    Action.Menu -> menu = p.key
                                    Action.Details -> detail = p.key
                                    else -> send(action, p, null)
                                }
                            }
                        }
                    }
                }
            }
        } else Row(Modifier.weight(1f)) {
            val list = rememberLazyListState()
            val sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            LazyColumn(Modifier.weight(1f).padding(start = 12.dp).clip(sheet)
                .background(Brush.verticalGradient(0f to LocalLook.current.card, .8f to LocalLook.current.card.copy(alpha = .75f), 1f to Color.Transparent)),
                list, PaddingValues(top = 4.dp, bottom = 34.dp)) {
                itemsIndexed(filtered, key = { _, item -> item.key }) { i, p ->
                    val star = p.key in saved
                    fun toggle() {
                        if (star) return
                        picked = if (p.key in picked) picked - p.key else picked + p.key
                    }
                    ContactRow(p, last = i == filtered.lastIndex, active = detail == p.key, open = { if (adding) toggle() else detail = p.key }) { lit ->
                        if (adding) Checkbox(star || p.key in picked, if (star) null else { _ -> toggle() })
                        else CallButton(p, lit) { send(Action.Call, p, null) }
                    }
                }
            }
            if (query.isEmpty()) LetterRail(filtered, Modifier.width(30.dp).fillMaxHeight().padding(top = 8.dp, bottom = 26.dp)) { index ->
                scope.launch { list.scrollToItem(index) }
            } else Spacer(Modifier.width(12.dp))
        }
        if (found?.isEmpty() == true && (!grid || stars.isNotEmpty())) Text(stringResource(R.string.empty), Modifier.padding(bottom = 60.dp),
            color = LocalLook.current.muted)
    }
    byKey[menu]?.let { p ->
        AlertDialog({ menu = null }, title = { PersonTitle(p) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Actions { menu = null; send(it, p, null) }
                Spacer(Modifier.height(12.dp))
                listOf(R.string.details, R.string.preferred).forEach { label ->
                    MenuRow(stringResource(label)) { menu = null; detail = p.key }
                }
                MenuRow(stringResource(R.string.arrange)) { menu = null; model.arranging.value = true }
                MenuRow(stringResource(R.string.remove)) { menu = null; scope.launch { db.unfavorite(p.key, p.starred) } }
            }
        }, confirmButton = { TextButton({ menu = null }) { Text(stringResource(R.string.cancel)) } })
    }
    byKey[detail]?.let { p ->
        val star = saved[p.key]
        AlertDialog({ detail = null }, title = { PersonTitle(p) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Actions { send(it, p, null) }
                Spacer(Modifier.height(12.dp))
                if (star != null) Section(stringResource(R.string.preferred))
                p.lines.forEach { line ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (star != null) RadioButton(star.preferred == line.raw, { scope.launch { db.prefer(p.key, line.raw) } })
                        Column {
                            Text("\u2066${line.raw}\u2069", style = MaterialTheme.typography.bodyLarge)
                            Text(line.label, style = MaterialTheme.typography.bodySmall, color = LocalLook.current.muted)
                        }
                    }
                }
                if (star != null) {
                    MenuRow(stringResource(R.string.ask)) { scope.launch { db.prefer(p.key, null) } }
                    Section(stringResource(R.string.groups))
                    groups.forEach { g ->
                        val link = Member(p.key, g.id)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(link in members, { scope.launch { if (it) db.join(link) else db.leave(link) } })
                            Text(g.titleText(), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                MenuRow(stringResource(if (star == null) R.string.add else R.string.remove)) {
                    scope.launch { if (star == null) db.add(listOf(p.key)) else db.unfavorite(p.key, p.starred) }
                }
                MenuRow(stringResource(R.string.editor)) {
                    if (!context.launchSafe(Intent(Intent.ACTION_EDIT, p.key.toUri())))
                        android.widget.Toast.makeText(context, R.string.unavailable, android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }, confirmButton = { TextButton({ detail = null }) { Text(stringResource(R.string.done)) } })
    }
}

@Composable
private fun Emblem(icon: ImageVector) = Box(Modifier.size(96.dp).soft(8.dp, CircleShape, LocalLook.current)
    .background(Gold.fill, CircleShape), contentAlignment = Alignment.Center) {
    Icon(icon, null, Modifier.size(44.dp), tint = Color.White)
}

@Composable
private fun PersonTitle(p: Person) = Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
    Portrait(p, Modifier.size(96.dp))
    Text(p.name, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Section(text: String) = Text(text, Modifier.padding(top = 10.dp, bottom = 2.dp).semantics { heading() },
    style = MaterialTheme.typography.titleSmall, color = LocalLook.current.accent)

@Composable
fun MenuRow(text: String, onClick: () -> Unit) = Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp))
    .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
    Text(text, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
}

/** The three direct actions in the colors they have in the drag overlay. */
@Composable
private fun Actions(send: (Action) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        listOf(Action.Call, Action.Chat, Action.Sms).forEach { a ->
            val hue = a.hue()
            Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) { send(a) }.padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(54.dp).background(Brush.verticalGradient(listOf(hue.top, hue.low)), CircleShape)
                    .border(1.2.dp, hue.rim, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(a.glyph(), null, Modifier.size(24.dp), tint = Color.White)
                }
                Text(stringResource(a.label), Modifier.padding(top = 5.dp), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun SearchField(query: String, modifier: Modifier, focus: Boolean, change: (String) -> Unit) {
    val look = LocalLook.current
    val request = remember { FocusRequester() }
    LaunchedEffect(focus) { if (focus) runCatching { request.requestFocus() } }
    BasicTextField(query, change, modifier.focusRequester(request), singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = look.ink), cursorBrush = SolidColor(look.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)) { inner ->
        Row(Modifier.heightIn(min = 48.dp).soft(4.dp, CircleShape, look).background(look.chip, CircleShape).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Glyphs.search, null, Modifier.size(19.dp), tint = look.muted)
            Box(Modifier.weight(1f).padding(start = 10.dp)) {
                if (query.isEmpty()) Text(stringResource(R.string.search), color = look.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                inner()
            }
        }
    }
}

@Composable
private fun ContactRow(p: Person, last: Boolean, active: Boolean, open: () -> Unit, trailing: @Composable (Boolean) -> Unit) {
    val look = LocalLook.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val lit = pressed || active
    val tint by animateColorAsState(if (lit) look.selected else look.selected.copy(alpha = 0f), label = "row")
    Column(Modifier.padding(horizontal = 8.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 69.dp).clip(RoundedCornerShape(16.dp)).background(tint)
            .clickable(source, null, role = Role.Button, onClick = open).padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).soft(3.dp, CircleShape, look).background(look.barEdge, CircleShape).padding(1.5.dp)) { Avatar(p) }
            Text(p.name, Modifier.weight(1f).padding(horizontal = 13.dp), fontSize = 19.sp, lineHeight = 25.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            trailing(lit)
        }
        if (!last) HorizontalDivider(Modifier.padding(horizontal = 8.dp), color = look.line)
    }
}

@Composable
private fun CallButton(p: Person, lit: Boolean, call: () -> Unit) {
    val look = LocalLook.current
    val label = stringResource(R.string.call) + " " + p.name
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = call).semantics { contentDescription = label }
        .padding(2.5.dp).background(if (lit) look.buttonActive else look.button, CircleShape), contentAlignment = Alignment.Center) {
        Icon(Glyphs.phone, null, Modifier.size(20.dp), tint = look.ink)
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
                        fontWeight = FontWeight.Medium, color = if (c in targets) look.ink else look.muted.copy(alpha = .75f), maxLines = 1)
                }
            }
        }
    }
}
