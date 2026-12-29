package flow

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
        p.photo?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

@Composable
fun People(model: Model, page: Page, options: Options, send: (Action, Person?, String?) -> Unit) {
    if (page == Page.Settings || page == Page.Keypad) return
    val state by model.address.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { model.refresh() }
    val db = model.db
    val stars by db.stars().collectAsStateWithLifecycle(emptyList())
    val groups by db.groups().collectAsStateWithLifecycle(emptyList())
    val members by db.members().collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    var adding by rememberSaveable { mutableStateOf(false) }
    var picked by rememberSaveable { mutableStateOf(listOf<String>()) }
    var query by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableLongStateOf(0L) }
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    val grid = page == Page.Favorites && !adding
    val people = state.people
    val byKey = remember(people) { people.associateBy { it.key } }
    val saved = remember(stars) { stars.associateBy { it.key } }
    val filtered by produceState(emptyList<Person>(), people, stars, members, group, grid, query) {
        val q = query
        val selected = group
        val favorites = stars
        val links = members
        if (q.isNotEmpty()) delay(150)
        value = withContext(Dispatchers.Default) {
            val keys = links.filter { it.groupId == selected }.map { it.key }.toSet()
            val base = if (grid) favorites.filter { selected == 0L || it.key in keys }.mapNotNull { byKey[it.key] } else people
            base.filter { it.matches(q) }
        }
    }
    fun finish() { picked = emptyList(); adding = false; query = ""; group = 0 }
    BackHandler(adding) { finish() }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (state.busy) { CircularProgressIndicator(); return@Column }
        if (state.denied || state.error) {
            Spacer(Modifier.height(24.dp))
            Text(stringResource(if (state.denied) R.string.why else R.string.error))
            Button({ if (state.denied) permission.launch(Manifest.permission.READ_CONTACTS) else model.refresh() }) {
                Text(stringResource(if (state.denied) R.string.allow else R.string.retry))
            }
            TextButton({ context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}"))) }) { Text(stringResource(R.string.settings)) }
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(query, { query = it }, Modifier.weight(1f), singleLine = true,
                shape = CircleShape, leadingIcon = { Icon(Icons.Default.Search, null) },
                placeholder = { Text(stringResource(R.string.search), maxLines = 1) })
            if (grid) IconButton({ adding = true; query = "" }) { Icon(Icons.Default.Add, stringResource(R.string.add)) }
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
            } else LazyVerticalGrid(GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)) {
                items(filtered, key = { it.key }) { p ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Tile(p, options, Modifier.widthIn(max = 92.dp).fillMaxWidth()) { action ->
                            when (action) {
                                Action.None -> Unit
                                Action.Menu, Action.Details -> detail = p.key
                                else -> send(action, p, null)
                            }
                        }
                        Text(p.name, Modifier.padding(top = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        } else LazyColumn {
            items(filtered, key = { it.key }) { p ->
                val star = p.key in saved
                fun toggle() {
                    if (adding) picked = if (p.key in picked) picked - p.key else picked + p.key
                    else scope.launch { if (star) db.remove(p.key) else db.add(listOf(p.key)) }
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
    byKey[detail]?.let { p ->
        val star = saved[p.key]
        AlertDialog({ detail = null }, title = { Text(p.name) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Avatar(p, Modifier.size(80.dp))
                TextButton({ scope.launch { if (star == null) db.add(listOf(p.key)) else db.remove(p.key) } }) {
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
