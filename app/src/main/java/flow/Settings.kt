package flow

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.*
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun PreferencesPanel(options: Options, db: Library, arrange: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun save(block: (MutablePreferences) -> Unit) {
        scope.launch { context.store.edit { block(it) } }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = LocalBottom.current),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.padding(top = 12.dp)) { TitleRow(stringResource(R.string.settings)) }
        Panel(R.string.display) {
            val sizes = listOf(R.string.small, R.string.medium, R.string.large).map { stringResource(it) }
            Choices(R.string.columns, listOf("3","4","5"), options.columns - 3) { n -> save { it[intPreferencesKey("columns")] = n + 3 } }
            Choices(R.string.size, sizes, options.size) { n -> save { it[intPreferencesKey("size")] = n } }
            Choices(R.string.font, sizes, options.font) { n -> save { it[intPreferencesKey("font")] = n } }
            Choices(R.string.theme, listOf(R.string.system, R.string.light, R.string.dark).map { stringResource(it) }, options.theme) {
                n -> save { it[intPreferencesKey("theme")] = n }
            }
            var country by remember(options.region) { mutableStateOf(options.region) }
            OutlinedTextField(country, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), singleLine = true, onValueChange = { country = it.uppercase().take(2) }, label = { Text(stringResource(R.string.region)) },
                trailingIcon = { TextButton({ save { it[stringPreferencesKey("region")] = country } },
                    enabled = country in java.util.Locale.getISOCountries() && country != options.region) { Text(stringResource(R.string.save)) } })
            MenuRow(stringResource(R.string.arrange), 0.dp, arrange)
        }
        Panel(R.string.gestures) {
            listOf(Triple("confirm", R.string.confirm, options.confirm), Triple("vertical", R.string.vertical, options.vertical),
                Triple("vibrate", R.string.vibrate, options.vibrate)).forEach { (key, label, enabled) ->
                Row(Modifier.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Switch(enabled, { value -> save { it[booleanPreferencesKey(key)] = value } })
                }
            }
            Motion.entries.forEach { m ->
                var open by remember { mutableStateOf(false) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(m.label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Box {
                        TextButton({ open = true }) { Text(stringResource(options.mapping.getValue(m).label)) }
                        DropdownMenu(open, { open = false }) {
                            Action.entries.forEach { a ->
                                DropdownMenuItem({ Text(stringResource(a.label)) }, {
                                    save { it[stringPreferencesKey(m.name)] = a.name }
                                    open = false
                                })
                            }
                        }
                    }
                }
            }
            Text(stringResource(R.string.hold_info), Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = LocalLook.current.muted)
            TextButton({ save { data -> Motion.entries.forEach { data.remove(stringPreferencesKey(it.name)) } } }) {
                Text(stringResource(R.string.defaults))
            }
        }
        Panel(R.string.groups) {
            val groups by db.groups().collectAsStateWithLifecycle(emptyList())
            var editing by remember { mutableStateOf<Circle?>(null) }
            var title by remember { mutableStateOf("") }
            groups.forEach { g ->
                val label = g.titleText()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    TextButton({ editing = g; title = label }) { Text(stringResource(R.string.edit)) }
                    TextButton({ scope.launch { db.drop(g.id) }; editing = null; title = "" }) { Text(stringResource(R.string.delete)) }
                }
            }
            OutlinedTextField(title, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), singleLine = true, onValueChange = { title = it.take(40) }, label = { Text(stringResource(R.string.new_group)) },
                trailingIcon = { TextButton({
                    val group = Circle(editing?.id ?: 0, title.trim())
                    scope.launch { db.save(group) }
                    editing = null
                    title = ""
                }, enabled = title.isNotBlank() && !title.trim().startsWith("@")) { Text(stringResource(R.string.save)) } })
        }
        var reset by remember { mutableStateOf(false) }
        TextButton({ reset = true }) { Text(stringResource(R.string.reset)) }
        if (reset) AlertDialog({ reset = false }, title = { Text(stringResource(R.string.reset_question)) },
            confirmButton = { TextButton({ reset = false; save { it.clear() } }) { Text(stringResource(R.string.reset)) } },
            dismissButton = { TextButton({ reset = false }) { Text(stringResource(R.string.cancel)) } })
    }
}

/** A titled frosted card. */
@Composable
private fun Panel(title: Int, content: @Composable ColumnScope.() -> Unit) {
    val look = LocalLook.current
    val shape = RoundedCornerShape(24.dp)
    Column(Modifier.fillMaxWidth().background(look.card, shape).border(1.dp, look.line, shape).padding(horizontal = 18.dp, vertical = 12.dp)) {
        Section(stringResource(title), 0.dp)
        content()
    }
}

@Composable
private fun Choices(label: Int, items: List<String>, selected: Int, choose: (Int) -> Unit) {
    Text(stringResource(label), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge)
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 2.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { i, item -> Pill(i == selected, item, modifier = Modifier.widthIn(min = 64.dp)) { choose(i) } }
    }
}
