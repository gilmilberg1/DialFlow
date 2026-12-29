package flow

import android.Manifest
import android.app.Application
import android.content.*
import android.content.pm.PackageManager
import android.database.ContentObserver
import androidx.core.net.toUri
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

fun Context.canRead() = checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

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

    private suspend fun query(id: Long?, starredOnly: Boolean) = withContext(Dispatchers.IO) {
        val rows = linkedMapOf<String, Person>()
        val numbers = mutableMapOf<String, MutableSet<Line>>()
        val projection = arrayOf(Phone.CONTACT_ID, Phone.LOOKUP_KEY, Phone.DISPLAY_NAME,
            Phone.PHOTO_THUMBNAIL_URI, Phone.NUMBER, Phone.TYPE, Phone.LABEL,
            Contacts.STARRED, Contacts.CONTACT_LAST_UPDATED_TIMESTAMP, Phone.PHOTO_URI)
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
                rows.getOrPut(key) { Person(key, c.getString(2) ?: number, c.getString(9) ?: c.getString(3), emptyList(), c.getInt(7) != 0, c.getLong(8)) }
                val label = Phone.getTypeLabel(context.resources, c.getInt(5), c.getString(6)).toString()
                numbers.getOrPut(key) { linkedSetOf() }.add(Line(number, label))
            }
        }
        rows.map { (key, person) -> person.copy(lines = numbers.getValue(key).distinctBy { it.raw }) }
    }
}

data class AddressState(val people: List<Person> = emptyList(), val denied: Boolean = false,
                        val partial: Boolean = false, val busy: Boolean = false, val error: Boolean = false)

class Model(app: Application, val directory: Directory, val db: Library, val history: History = DeviceHistory(app)) : AndroidViewModel(app) {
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
                db.records().filter { it.active && it.key !in keys }.forEach { star ->
                    directory.resolve(star.key)?.takeIf { it.key != star.key }?.let { db.migrateKey(star, it.key) }
                }
                db.reconcile(people.filter { it.starred }.mapTo(linkedSetOf()) { it.key }, keys)
                ensureActive()
                address.value = AddressState(people)
            } catch (e: CancellationException) { throw e }
            catch (_: SecurityException) { address.value = AddressState(denied = true) }
            catch (_: RuntimeException) { address.value = address.value.copy(busy = false, error = true) }
        }
    }
}
