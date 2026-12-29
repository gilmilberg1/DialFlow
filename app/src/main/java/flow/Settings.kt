package flow

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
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
fun PreferencesPanel(options: Options, db: Library) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun save(block: (MutablePreferences) -> Unit) {
        scope.launch { context.store.edit { block(it) } }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        val sizes = listOf(R.string.small, R.string.medium, R.string.large).map { stringResource(it) }
        Choices(R.string.columns, listOf("3","4","5"), options.columns - 3) { n -> save { it[intPreferencesKey("columns")] = n + 3 } }
        Choices(R.string.size, sizes, options.size) { n -> save { it[intPreferencesKey("size")] = n } }
        Choices(R.string.font, sizes, options.font) { n -> save { it[intPreferencesKey("font")] = n } }
        Choices(R.string.theme, listOf(R.string.system, R.string.light, R.string.dark).map { stringResource(it) }, options.theme) {
            n -> save { it[intPreferencesKey("theme")] = n }
        }
        var country by remember(options.region) { mutableStateOf(options.region) }
        OutlinedTextField(country, { country = it.uppercase().take(2) }, label = { Text(stringResource(R.string.region)) },
            trailingIcon = { TextButton({ save { it[stringPreferencesKey("region")] = country } },
                enabled = country in java.util.Locale.getISOCountries() && country != options.region) { Text(stringResource(R.string.save)) } })
        HorizontalDivider(Modifier.padding(vertical = 16.dp))
        listOf(Triple("confirm", R.string.confirm, options.confirm), Triple("vertical", R.string.vertical, options.vertical),
            Triple("vibrate", R.string.vibrate, options.vibrate)).forEach { (key, label, enabled) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(label), Modifier.weight(1f))
                Switch(enabled, { value -> save { it[booleanPreferencesKey(key)] = value } })
            }
        }
        Motion.entries.forEach { m ->
            var open by remember { mutableStateOf(false) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(m.label), Modifier.weight(1f))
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
        TextButton({ save { data -> Motion.entries.forEach { data.remove(stringPreferencesKey(it.name)) } } }) {
            Text(stringResource(R.string.defaults))
        }
        Text(stringResource(R.string.groups), style = MaterialTheme.typography.titleLarge)
        val groups by db.groups().collectAsStateWithLifecycle(emptyList())
        var editing by remember { mutableStateOf<Circle?>(null) }
        var title by remember { mutableStateOf("") }
        groups.forEach { g ->
            val label = g.titleText()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f))
                TextButton({ editing = g; title = label }) { Text(stringResource(R.string.edit)) }
                TextButton({ scope.launch { db.drop(g.id) }; editing = null; title = "" }) { Text(stringResource(R.string.delete)) }
            }
        }
        OutlinedTextField(title, { title = it.take(40) }, label = { Text(stringResource(R.string.new_group)) },
            trailingIcon = { TextButton({
                val group = Circle(editing?.id ?: 0, title.trim())
                scope.launch { db.save(group) }
                editing = null
                title = ""
            }, enabled = title.isNotBlank() && !title.trim().startsWith("@")) { Text(stringResource(R.string.save)) } })
        var reset by remember { mutableStateOf(false) }
        TextButton({ reset = true }) { Text(stringResource(R.string.reset)) }
        if (reset) AlertDialog({ reset = false }, title = { Text(stringResource(R.string.reset_question)) },
            confirmButton = { TextButton({ reset = false; save { it.clear() } }) { Text(stringResource(R.string.reset)) } },
            dismissButton = { TextButton({ reset = false }) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable
private fun Choices(label: Int, items: List<String>, selected: Int, choose: (Int) -> Unit) {
    Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { i, item -> FilterChip(i == selected, { choose(i) }, { Text(item) }) }
    }
}
