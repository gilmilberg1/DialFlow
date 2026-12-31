package flow

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.catch

// Separate from gesture settings so resetting gestures never erases personal replies.
private val Context.replyStore by preferencesDataStore("call_replies")
internal val Context.replies get() = replyStore.data.catch { emit(emptyPreferences()) }
internal fun replyKey(contact: String?) = stringPreferencesKey(contact?.let { "contact:$it" } ?: "default")

internal fun Preferences.replyFor(contact: String?, fallback: String): String =
    this[replyKey(contact)] ?: this[replyKey(null)] ?: fallback

internal suspend fun Context.saveReply(contact: String?, value: String) {
    replyStore.edit {
        val key = replyKey(contact)
        if (value.isBlank()) it.remove(key) else it[key] = value.trim()
    }
}

internal fun chatDraft(link: String, text: String?): Uri = Uri.parse(link).let {
    if (text == null) it else it.buildUpon().appendQueryParameter("text", text).build()
}

internal fun smsDraft(number: String, text: String?) =
    Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)).apply {
        if (text != null) putExtra("sms_body", text)
    }

internal val autoSmsKey = booleanPreferencesKey("send_on_swipe")
internal suspend fun Context.setAutoSms(enabled: Boolean) {
    replyStore.edit { it[autoSmsKey] = enabled }
}
