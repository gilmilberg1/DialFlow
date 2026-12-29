package flow

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt
import android.Manifest
import android.content.Intent
import androidx.core.net.toUri
import android.provider.Settings
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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

@Composable
fun Avatar(p: Person, modifier: Modifier = Modifier) {
    Box(modifier.aspectRatio(1f).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center) {
        Text(p.name.split(' ').take(2).joinToString("") { it.take(1) }.uppercase(),
            color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.titleLarge)
        p.photo?.let { uri ->
            val context = LocalContext.current
            val request = remember(uri, p.revision) {
                coil.request.ImageRequest.Builder(context).data(uri).memoryCacheKey("$uri-${p.revision}").build()
            }
            AsyncImage(request, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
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
    var editing by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf<String?>(null) }
    BackHandler(editing) { editing = false }
    LaunchedEffect(groups, stars) {
        if (groups.none { it.id == group }) group = 0
        if (stars.isEmpty()) editing = false
    }
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    val grid = page == Page.Favorites && !adding
    val people = state.people
    val byKey = remember(people) { people.associateBy { it.key } }
    val saved = remember(stars) { stars.associateBy { it.key } }
    val filtered by key(grid, people, stars, group, members, query) { produceState(emptyList<Person>(), people, stars, members, group, grid, query) {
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
    fun finish() { picked = emptyList(); adding = false; query = ""; group = 0 }
    BackHandler(adding) { finish() }
    Column(Modifier.fillMaxSize().singleTouch().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (page == Page.Keypad) {
            Keypad(people, { detail = it.key }) { send(Action.Call, null, it) }
            return@Column
        }
        if (state.busy || loaded == null || (state.partial && !grid && !state.error)) { CircularProgressIndicator(); return@Column }
        if (state.denied || state.error) {
            Spacer(Modifier.height(24.dp))
            Text(stringResource(if (state.denied) R.string.why else R.string.error))
            Button({ if (state.denied) permission.launch(Manifest.permission.READ_CONTACTS) else model.refresh() }) {
                Text(stringResource(if (state.denied) R.string.allow else R.string.retry))
            }
            TextButton({ context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                "package:${context.packageName}".toUri())) }) { Text(stringResource(R.string.settings)) }
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(query, { query = it }, Modifier.weight(1f), singleLine = true,
                shape = CircleShape, leadingIcon = { Icon(Icons.Default.Search, null) },
                placeholder = { Text(stringResource(R.string.search), maxLines = 1) })
            if (grid && stars.isNotEmpty()) TextButton({ editing = !editing; query = ""; group = 0 }) {
                Text(stringResource(if (editing) R.string.done else R.string.edit))
            }
            if (grid && !editing) IconButton({ adding = true; query = "" }) { Icon(Icons.Default.Add, stringResource(R.string.add)) }
            if (adding) TextButton({
                val keys = picked
                scope.launch { db.add(keys) }
                finish()
            }) { Text(stringResource(R.string.done) + " (${picked.size})") }
        }
        if (grid) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(group == 0L, { group = 0 }, { Text(stringResource(R.string.all)) })
                groups.forEach { g -> FilterChip(group == g.id, { group = g.id }, { Text(g.titleText()) }) }
            }
            if (stars.isEmpty()) {
                Spacer(Modifier.weight(1f))
                Text(stringResource(R.string.welcome), style = MaterialTheme.typography.titleLarge)
                Button({ adding = true }) { Text(stringResource(R.string.add)) }
                Spacer(Modifier.weight(1f))
            } else BoxWithConstraints(Modifier.weight(1f)) {
                val columns = minOf(options.columns, ((maxWidth.value + 8) / 56).toInt().coerceAtLeast(1))
                val gridState = rememberLazyGridState()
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
                LazyVerticalGrid(GridCells.Fixed(columns), state = gridState,
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
                    itemsIndexed(filtered, key = { _, p -> p.key }) { index, p ->
                        val drag = if (dragging == p.key) delta else Offset.Zero
                        Column(Modifier.zIndex(if (dragging == p.key) 1f else 0f)
                            .offset { IntOffset(drag.x.roundToInt(), drag.y.roundToInt()) },
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            val avatar = Modifier.widthIn(max = listOf(68,92,112)[options.size].dp).fillMaxWidth()
                            if (editing) {
                                Avatar(p, avatar.semantics {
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
                                })
                                Row {
                                    TextButton({ reorder(p.key, filtered.getOrNull(index-1)?.key) },
                                        Modifier.width(48.dp), enabled = index > 0, contentPadding = PaddingValues(0.dp)) { Text("−") }
                                    if (columns <= 3) TextButton({ reorder(p.key, filtered.getOrNull(index+1)?.key) },
                                        Modifier.width(48.dp), enabled = index < filtered.lastIndex, contentPadding = PaddingValues(0.dp)) { Text("+") }
                                }
                            } else Tile(p, options, avatar) { action ->
                                when (action) {
                                    Action.None -> Unit
                                    Action.Menu -> menu = p.key
                                    Action.Details -> detail = p.key
                                    else -> send(action, p, null)
                                }
                            }
                            if (editing) Text(p.name, Modifier.padding(top = 8.dp), fontSize = listOf(13,15,18)[options.font].sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        } else LazyColumn {
            itemsIndexed(filtered, key = { _, item -> item.key }) { i, p ->
                val initial = p.name.take(1).uppercase()
                if (i == 0 || filtered[i-1].name.take(1).uppercase() != initial)
                    Text(initial, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.primary)
                val star = p.key in saved
                fun toggle() {
                    if (adding && star) return
                    if (adding) picked = if (p.key in picked) picked - p.key else picked + p.key
                    else scope.launch { if (star) db.unfavorite(p.key, p.starred) else db.add(listOf(p.key)) }
                }
                ListItem({ Text(p.name) }, Modifier.clickable { if (adding) toggle() else detail = p.key },
                    leadingContent = { Avatar(p, Modifier.size(48.dp)) },
                    trailingContent = {
                        if (adding) Checkbox(star || p.key in picked, if (star) null else { _ -> toggle() })
                        else IconButton({ toggle() }) {
                            Icon(Icons.Default.Star, stringResource(if (star) R.string.remove else R.string.add),
                                tint = if (star) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
                        }
                    })
            }
        }
        if (filtered.isEmpty() && (!grid || stars.isNotEmpty())) Text(stringResource(R.string.empty))
    }
    byKey[menu]?.let { p ->
        AlertDialog({ menu = null }, title = { Text(p.name) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Actions { menu = null; send(it, p, null) }
                listOf(R.string.details, R.string.preferred).forEach { label ->
                    TextButton({ menu = null; detail = p.key }) { Text(stringResource(label)) }
                }
                TextButton({ menu = null; scope.launch { db.unfavorite(p.key, p.starred) } }) { Text(stringResource(R.string.remove)) }
            }
        }, confirmButton = { TextButton({ menu = null }) { Text(stringResource(R.string.cancel)) } })
    }
    byKey[detail]?.let { p ->
        val star = saved[p.key]
        AlertDialog({ detail = null }, title = { Text(p.name) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Avatar(p, Modifier.size(80.dp))
                Actions { send(it, p, null) }
                TextButton({
                    if (!context.launchSafe(Intent(Intent.ACTION_EDIT, p.key.toUri())))
                        android.widget.Toast.makeText(context, R.string.unavailable, android.widget.Toast.LENGTH_SHORT).show()
                }) { Text(stringResource(R.string.editor)) }
                TextButton({ scope.launch { if (star == null) db.add(listOf(p.key)) else db.unfavorite(p.key, p.starred) } }) {
                    Text(stringResource(if (star == null) R.string.add else R.string.remove))
                }
                if (star != null) Text(stringResource(R.string.preferred))
                p.lines.forEach { line ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (star != null) RadioButton(star.preferred == line.raw, { scope.launch { db.prefer(p.key, line.raw) } })
                        Text(line.label + "  " + line.raw)
                    }
                }
                if (star != null) {
                    TextButton({ scope.launch { db.prefer(p.key, null) } }) { Text(stringResource(R.string.ask)) }
                    Text(stringResource(R.string.groups))
                    groups.forEach { g ->
                        val link = Member(p.key, g.id)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(link in members, { scope.launch { if (it) db.join(link) else db.leave(link) } })
                            Text(g.titleText())
                        }
                    }
                }
            }
        }, confirmButton = { TextButton({ detail = null }) { Text(stringResource(R.string.done)) } })
    }
}

@Composable
private fun Actions(send: (Action) -> Unit) {
    FlowRow {
        listOf(Action.Call, Action.Sms, Action.Chat).forEach { a ->
            TextButton({ send(a) }) { Text(stringResource(a.label)) }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview(showBackground = true, widthDp = 390, heightDp = 780)
@androidx.compose.ui.tooling.preview.Preview(locale = "iw", widthDp = 390, heightDp = 780)
@Composable
private fun FavoritesPreview() {
    Shell {
        Column(Modifier.padding(horizontal = 16.dp)) {
            OutlinedTextField("", {}, Modifier.fillMaxWidth(), shape = CircleShape,
                leadingIcon = { Icon(Icons.Default.Search, null) },
                placeholder = { Text(stringResource(R.string.search)) })
            Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(R.string.all, R.string.family, R.string.work, R.string.friends).forEach { label ->
                    FilterChip(label == R.string.all, {}, { Text(stringResource(label)) })
                }
            }
            LazyVerticalGrid(GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)) {
                items(listOf("Maya Levin", "נועם", "Ari Cohen", "Alex", "טל לוי", "Dana")) { name ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Avatar(Person(name, name, null, emptyList()), Modifier.size(92.dp))
                        Text(name, Modifier.padding(top = 8.dp), fontSize = 15.sp)
                    }
                }
            }
        }
    }
}
