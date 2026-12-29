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

@Composable
fun PreferencesPanel(options: Options) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun save(block: (MutablePreferences) -> Unit) {
        scope.launch { context.store.edit { block(it) } }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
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
    }
}
