package flow

import android.Manifest
import android.app.Application
import android.content.*
import android.content.pm.PackageManager
import android.database.ContentObserver
import androidx.core.net.toUri
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

fun Context.canRead() = checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

/**
 * What the phone says about WhatsApp. WhatsApp and WhatsApp Business add their own row to every contact they know, so
 * the contacts permission is enough to tell. [rows] holds the numbers of those rows by contact.
 */
class Chats(private val installed: Boolean, private val rows: Map<Long, Set<String>>) {
    fun mark(contact: Long, lines: List<Line>): List<Line> {
        if (!installed) return lines.map { it.copy(chat = false) }
        // Installed, but not a single row: it has no access to the contacts. Nothing is known, so nothing is hidden.
        if (rows.isEmpty()) return lines
        val own = rows[contact] ?: return lines.map { it.copy(chat = false) }
        val marked = lines.map { it.copy(chat = tail(it.raw) in own) }
        // The contact has WhatsApp, but under a number that is written in a way that cannot be compared.
        return if (marked.any { it.chat }) marked else lines
    }
}

interface Directory {
    suspend fun load(id: Long? = null): List<Person>
    suspend fun favorites(): List<Person> = emptyList()
    suspend fun resolve(key: String): Person?
}

class DeviceDirectory(private val context: Context) : Directory {
    private val resolver get() = context.contentResolver
    override suspend fun resolve(key: String) = withContext(Dispatchers.IO) {
        Contacts.lookupContact(resolver, key.toUri())?.let { load(ContentUris.parseId(it)).singleOrNull() }
    }

    override suspend fun load(id: Long?) = query(id, false)
    override suspend fun favorites() = query(null, true)

    private fun chats(): Chats {
        val installed = listOf("com.whatsapp", "com.whatsapp.w4b").any { runCatching { context.packageManager.getPackageInfo(it, 0) }.isSuccess }
        val rows = mutableMapOf<Long, MutableSet<String>>()
        if (installed) resolver.query(Data.CONTENT_URI, arrayOf(Data.CONTACT_ID, Data.DATA1, Data.DATA3),
            "${Data.MIMETYPE} LIKE 'vnd.android.cursor.item/vnd.com.whatsapp%.profile'", null, null)?.use { c ->
            while (c.moveToNext()) {
                val numbers = rows.getOrPut(c.getLong(0)) { mutableSetOf() }
                // The first column is the chat address, number@server. The third shows the number to people.
                listOfNotNull(c.getString(1)?.substringBefore('@'), c.getString(2)).map(::tail).filterTo(numbers) { it.length >= 7 }
            }
        }
        return Chats(installed, rows)
    }

    private suspend fun query(id: Long?, starredOnly: Boolean) = withContext(Dispatchers.IO) {
        val rows = linkedMapOf<String, Person>()
        val numbers = mutableMapOf<String, MutableSet<Line>>()
        val ids = mutableMapOf<String, Long>()
        val chats = chats()
        val projection = arrayOf(Phone.CONTACT_ID, Phone.LOOKUP_KEY, Phone.DISPLAY_NAME,
            Phone.PHOTO_THUMBNAIL_URI, Phone.NUMBER, Phone.TYPE, Phone.LABEL,
            Contacts.STARRED, Contacts.CONTACT_LAST_UPDATED_TIMESTAMP, Phone.PHOTO_URI, Phone.IS_SUPER_PRIMARY)
        val region = context.options.first().region
        val selection = when {
            starredOnly -> "${Contacts.STARRED}=1"
            id != null -> "${Phone.CONTACT_ID}=?"
            else -> null
        }
        checkNotNull(resolver.query(Phone.CONTENT_URI, projection,
            selection, id?.let { arrayOf(it.toString()) }, Phone.SORT_KEY_PRIMARY)).use { c ->
            while (c.moveToNext()) {
                ensureActive()
                val key = Contacts.getLookupUri(c.getLong(0), c.getString(1) ?: continue)?.toString() ?: continue
                val number = c.getString(4)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                ids[key] = c.getLong(0)
                rows.getOrPut(key) { Person(key, c.getString(2) ?: number, c.getString(9) ?: c.getString(3), emptyList(), c.getInt(7) != 0, c.getLong(8)) }
                val label = Phone.getTypeLabel(context.resources, c.getInt(5), c.getString(6)).toString()
                numbers.getOrPut(key) { linkedSetOf() }.add(Line(number, label, main = c.getInt(10) != 0))
            }
        }
        rows.map { (key, person) -> person.copy(lines = merge(chats.mark(ids.getValue(key), numbers.getValue(key).toList()), region)) }
    }
}

data class AddressState(val people: List<Person> = emptyList(), val denied: Boolean = false,
                        val partial: Boolean = false, val busy: Boolean = false, val error: Boolean = false)

class Model(app: Application, val directory: Directory, val db: Library, val history: History = DeviceHistory(app), val sims: Sims = DeviceSims(app), val pen: Pen = DevicePen(app)) : AndroidViewModel(app) {
    constructor(app: Application) : this(app, DeviceDirectory(app), book(app).library())
    companion object {
        @Volatile private var instance: Book? = null
        @Synchronized fun book(app: Application) = instance ?: Book.open(app).also { instance = it }
    }
    private var lastAction = -1000L
    fun reserve(now: Long): Boolean {
        if (now - lastAction < 900) return false
        lastAction = now
        return true
    }
    val address = MutableStateFlow(AddressState(busy = true))
    /** Explicit reorder mode of the favorites grid. Contact gestures are off while it is on. */
    val arranging = MutableStateFlow(false)
    /** Group shown on the favorites page, 0 for everyone. Chosen on the arrange screen. */
    val group = MutableStateFlow(0L)
    /** Someone who is being written down or changed right now. */
    var draft by mutableStateOf<Draft?>(null)
    /**
     * After a contact was written: what this app keeps about the person goes along to the key that was [written] when Android gave them another one than
     * [old], a chosen number follows its new digits, and the lists show the person at once. Null when nobody with a number is left.
     */
    suspend fun settle(old: String?, written: String, numbers: Map<String, String> = emptyMap(), favorite: Boolean = false): Person? {
        val app = getApplication<Application>()
        val person = directory.resolve(written)
        val key = person?.key ?: written
        if (old != null) {
            val row = db.records().find { it.key == old }
            row?.preferred?.takeIf { it != ASK }?.let { kept -> numbers.entries.find { (from, _) -> from == kept || tail(from).length >= 7 && tail(from) == tail(kept) }?.let { db.prefer(old, it.value) } }
            if (old != key) {
                db.find(old)?.let { db.migrateKey(it, key) }
                val others = address.value.people.mapTo(hashSetOf()) { it.key } - old
                app.followSims(others) { if (it == old) key else null }
                try { app.followReplies(others) { if (it == old) key else null } } catch (_: java.io.IOException) {}
            }
        }
        if (favorite) db.add(listOf(key))
        address.update { now ->
            val at = now.people.indexOfFirst { it.key == old || it.key == key }
            val rest = now.people.filter { it.key != old && it.key != key }
            now.copy(people = if (person == null) rest else if (at >= 0) rest.toMutableList().apply { add(at.coerceAtMost(size), person) } else {
                val sort = java.text.Collator.getInstance()
                (rest + person).sortedWith { a, b -> sort.compare(a.name, b.name) }
            })
        }
        refresh(600)
        return person
    }
    /** A contact that was deleted leaves the lists at once, and the favorites with it. */
    suspend fun forget(key: String) {
        db.remove(key)
        address.update { now -> now.copy(people = now.people.filter { it.key != key }) }
        refresh(600)
    }
    private val resolver = app.contentResolver
    private var job: Job? = null
    private var observing = false
    private val observer = object : ContentObserver(android.os.Handler(app.mainLooper)) {
        override fun onChange(selfChange: Boolean) { if (observing) refresh(200) }
    }
    fun stop() {
        job?.cancel()
        if (observing) resolver.unregisterContentObserver(observer)
        observing = false
    }
    override fun onCleared() = stop()
    fun refresh(wait: Long = 0) {
        job?.cancel()
        if (!getApplication<Application>().canRead()) {
            stop()
            address.value = AddressState(denied = true)
            return
        }
        job = viewModelScope.launch {
            try {
                if (!observing) {
                    resolver.registerContentObserver(android.provider.ContactsContract.AUTHORITY_URI, true, observer)
                    observing = true
                }
                delay(wait)
                if (address.value.people.isEmpty()) {
                    val first = directory.favorites()
                    if (first.isNotEmpty()) {
                        db.reconcile(first.mapTo(linkedSetOf()) { it.key }, null)
                        address.value = AddressState(first, partial = true)
                    }
                }
                val people = directory.load()
                val keys = people.mapTo(hashSetOf()) { it.key }
                db.records().filter { (it.active || it.preferred != null) && it.key !in keys }.forEach { star ->
                    directory.resolve(star.key)?.takeIf { it.key != star.key }?.let { db.migrateKey(star, it.key) }
                }
                getApplication<Application>().followSims(keys) { directory.resolve(it)?.key }
                try { getApplication<Application>().followReplies(keys) { directory.resolve(it)?.key } } catch (_: java.io.IOException) {}
                db.reconcile(people.filter { it.starred }.mapTo(linkedSetOf()) { it.key }, keys)
                ensureActive()
                address.value = AddressState(people)
            } catch (e: CancellationException) { throw e }
            catch (_: SecurityException) { address.value = AddressState(denied = true) }
            catch (_: RuntimeException) { address.value = address.value.copy(busy = false, error = true) }
        }
    }
}
