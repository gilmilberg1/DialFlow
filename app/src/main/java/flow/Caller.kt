package flow

import android.content.*
import android.graphics.*
import android.net.Uri
import android.os.UserManager
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.PhoneLookup
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.net.toUri
import kotlinx.coroutines.*

/** After a restart, before the first unlock, neither contacts nor our own settings can be read. */
val Context.unlocked get() = getSystemService(UserManager::class.java)?.isUserUnlocked != false

/**
 * Who is calling. Nothing here may ever stand between a call and its screen: the screen is already up with the number,
 * and each step that succeeds adds to it through [found]. Every failure ends in fewer details, never in an exception.
 */
class CallerLookup(private val context: Context, private val directory: Directory = DeviceDirectory(context)) {
    suspend fun find(number: String, found: (Who) -> Unit) {
        if (number.isEmpty() || !context.unlocked || !context.canRead()) return
        val quick = quietly { first(number) } ?: return
        var who = Who(quick.name, quick.label)
        found(who)
        // The whole contact tells whether there is WhatsApp. It takes longer, so it does not hold the name back.
        coroutineScope {
            val face = async { quick.photo?.let { uri -> quietly { picture(uri) } } }
            val person = async { quietly { directory.load(quick.id).firstOrNull() } }
            face.await()?.let { who = who.copy(face = it.asImageBitmap()); found(who) }
            person.await()?.let { who = who.copy(person = it); found(who) }
        }
    }

    private class Quick(val id: Long, val name: String, val label: String?, val photo: String?)

    private suspend fun first(number: String): Quick? = withContext(Dispatchers.IO) {
        val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        context.contentResolver.query(uri, arrayOf(PhoneLookup.CONTACT_ID, PhoneLookup.DISPLAY_NAME, PhoneLookup.TYPE, PhoneLookup.LABEL, PhoneLookup.PHOTO_URI), null, null, null)?.use { c ->
            if (!c.moveToFirst()) null else c.getString(1)?.takeIf { it.isNotBlank() }?.let { name ->
                Quick(c.getLong(0), name, Phone.getTypeLabel(context.resources, c.getInt(2), c.getString(3))?.toString()?.takeIf { it.isNotBlank() }, c.getString(4))
            }
        }
    }

    private suspend fun picture(uri: String): Bitmap? = withContext(Dispatchers.IO) {
        fun open() = context.contentResolver.openInputStream(uri.toUri())
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, size) }
        val options = BitmapFactory.Options().apply { inSampleSize = sample(minOf(size.outWidth, size.outHeight)) }
        open()?.use { BitmapFactory.decodeStream(it, null, options) }
    }
    companion object {
        /** Large enough for the picture on the screen, never the whole camera photo. */
        fun sample(side: Int): Int { var n = 1; while (side / (n * 2) >= 480) n *= 2; return n }
    }
}

/** Runs a step that may fail in any way. A cancelled one stays cancelled. */
internal suspend fun <T> quietly(step: suspend () -> T): T? = try { step() } catch (e: CancellationException) { throw e } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }
