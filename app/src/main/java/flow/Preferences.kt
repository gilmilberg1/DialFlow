package flow

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map

val Context.store by preferencesDataStore("options")
val Context.options get() = store.data.map { data ->
    Options(
        Motion.entries.associateWith { m ->
            Action.entries.find { it.name == data[stringPreferencesKey(m.name)] } ?: m.default
        },
        data[booleanPreferencesKey("vertical")] ?: true,
        data[booleanPreferencesKey("vibrate")] ?: true,
        data[booleanPreferencesKey("confirm")] ?: false,
        data[stringPreferencesKey("region")] ?: "IL",
        data[intPreferencesKey("columns")] ?: 3, data[intPreferencesKey("size")] ?: 1,
        data[intPreferencesKey("font")] ?: 1, data[intPreferencesKey("theme")] ?: 0
    )
}
