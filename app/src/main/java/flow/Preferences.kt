package flow

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map

val WAVE = booleanPreferencesKey("wave_navigation")
val Context.store by preferencesDataStore("options")
/** When the calls page was last looked at. */
val SEEN = longPreferencesKey("seen")
/** The newest call the note about missed calls no longer speaks of, see [Missed]. */
val NOTE_SEEN = longPreferencesKey("note_seen")
/** The bubble of a running call, wanted unless it was turned off. [FLOAT_ASKED] once the app has explained it. */
val FLOAT = booleanPreferencesKey("float_call")
val FLOAT_ASKED = booleanPreferencesKey("float_asked")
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
        data[intPreferencesKey("font")] ?: 1, data[intPreferencesKey("theme")] ?: 0,
        data[WAVE] ?: false
    )
}
