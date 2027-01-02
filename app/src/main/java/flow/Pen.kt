package flow

import android.Manifest
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.ContactsContract.*
import android.provider.ContactsContract.CommonDataKinds as Kinds
import androidx.core.net.toUri
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

/**
 * What can be written about a person. [mime] and [column] say where Android keeps it. A field that is [whole] owns its row, the
 * others share one: both names, or the company and the job. [kinds] are the types that are offered, the first one for something new.
 */
enum class Field(val mime: String, val column: String, val many: Boolean = false, val whole: Boolean = true, val kinds: List<Int> = emptyList()) {
    Given(Kinds.StructuredName.CONTENT_ITEM_TYPE, Kinds.StructuredName.GIVEN_NAME, whole = false),
    Family(Kinds.StructuredName.CONTENT_ITEM_TYPE, Kinds.StructuredName.FAMILY_NAME, whole = false),
    Phone(Kinds.Phone.CONTENT_ITEM_TYPE, Kinds.Phone.NUMBER, many = true, kinds = listOf(Kinds.Phone.TYPE_MOBILE, Kinds.Phone.TYPE_HOME, Kinds.Phone.TYPE_WORK, Kinds.Phone.TYPE_OTHER)),
    Email(Kinds.Email.CONTENT_ITEM_TYPE, Kinds.Email.ADDRESS, many = true, kinds = listOf(Kinds.Email.TYPE_HOME, Kinds.Email.TYPE_WORK, Kinds.Email.TYPE_OTHER)),
    Birthday(Kinds.Event.CONTENT_ITEM_TYPE, Kinds.Event.START_DATE),
    Company(Kinds.Organization.CONTENT_ITEM_TYPE, Kinds.Organization.COMPANY, whole = false),
    Job(Kinds.Organization.CONTENT_ITEM_TYPE, Kinds.Organization.TITLE, whole = false),
    Address(Kinds.StructuredPostal.CONTENT_ITEM_TYPE, Kinds.StructuredPostal.FORMATTED_ADDRESS, many = true, kinds = listOf(Kinds.StructuredPostal.TYPE_HOME, Kinds.StructuredPostal.TYPE_WORK, Kinds.StructuredPostal.TYPE_OTHER)),
    Site(Kinds.Website.CONTENT_ITEM_TYPE, Kinds.Website.URL, many = true),
    Nick(Kinds.Nickname.CONTENT_ITEM_TYPE, Kinds.Nickname.NAME),
    Note(Kinds.Note.CONTENT_ITEM_TYPE, Kinds.Note.NOTE)
}

/** Where a contact is kept. No type at all is the phone itself. */
data class Shelf(val type: String?, val name: String?) {
    /** Only accounts that are known to take changes. An app that merely shows its people among the contacts, as WhatsApp does, and a SIM card do not. */
    fun writes(uploads: Set<String>) = type == null || type in uploads || type in listOf("com.google", "com.osp.app.signin", "vnd.sec.contact.phone", "com.android.exchange", "com.google.android.gm.exchange",
        "com.microsoft.office.outlook.USER_ACCOUNT", "com.android.localphone", "com.android.huawei.phone", "com.xiaomi")
}

/** One account's part of a contact, with the number of its state when it was read. */
data class Part(val id: Long, val shelf: Shelf, val version: Int, val writes: Boolean)

/** One row of the phone's table. [rest] says that it also holds something the form does not show. */
data class Cell(val part: Long, val row: Long, val rest: Boolean = false)

/**
 * One line of the form. The same number in two accounts is one line with two [spots]. A line is [locked] when only an app that
 * takes no changes has it. [id] belongs to the form alone.
 */
data class Entry(val id: Int, val field: Field, val text: String, val type: Int = field.kinds.firstOrNull() ?: 0, val label: String? = null,
                 val spots: List<Cell> = emptyList(), val locked: Shelf? = null)

/** A contact as it was when the form opened. [key] is null for someone new. */
data class Form(val key: String?, val name: String, val parts: List<Part>, val entries: List<Entry>, val photo: String? = null,
                /** The pictures that can be changed, and the part that shows its own now. */
                val pictures: List<Cell> = emptyList(), val face: Long? = null, val lead: Long? = null) {
    /** New lines go here: to the part that gives the contact its name if it takes changes, or else to the first that does. */
    val home get() = parts.filter { it.writes }.let { all -> all.find { it.id == lead } ?: all.firstOrNull() }
}

/** What happens to the picture: another one, or none. */
class Picture(val bytes: ByteArray?)

sealed interface Written {
    data class Saved(val key: String) : Written
    /** Someone else changed the contact meanwhile. Nothing was written. */
    data object Changed : Written
    data object Gone : Written
    data object Refused : Written
    data object Failed : Written
}

interface Pen {
    fun allowed(): Boolean
    suspend fun read(key: String): Form?
    /** The places for someone new, the phone's own choice first. */
    suspend fun shelves(): List<Shelf>
    suspend fun write(form: Form, entries: List<Entry>, picture: Picture?, shelf: Shelf?): Written
    suspend fun delete(key: String): Written
}

/** What is left after the spaces around it. An empty line of the form is no line. */
private val Entry.said get() = text.trim()
fun differs(a: Entry, b: Entry) = a.said != b.said || a.type != b.type || a.label != b.label

/** Whether [entries] say anything else than [form] does. A line that was added and left empty says nothing. */
fun changed(form: Form, entries: List<Entry>): Boolean {
    val before = form.entries.associateBy { it.id }
    val after = entries.associateBy { it.id }
    return entries.any { e -> before[e.id]?.let { differs(it, e) } ?: e.said.isNotEmpty() } || before.values.any { it.id !in after && it.said.isNotEmpty() }
}

/**
 * The steps that turn [form] into [entries], and nothing beyond them: a field that was not touched is not written, and what the
 * form does not show is not mentioned. First come the questions whether every part that is about to change is still as it was
 * read. Android takes all steps or none.
 */
fun steps(form: Form, entries: List<Entry>, picture: Picture?, shelf: Shelf?): ArrayList<ContentProviderOperation> {
    val before = form.entries.associateBy { it.id }
    val after = entries.associateBy { it.id }
    val work = mutableListOf<ContentProviderOperation.Builder>()
    val touched = linkedSetOf<Long>()
    // Android prefers the name of an account that takes changes to the one of an app. Only between two such accounts it has to be told,
    // because saying it touches the name rows of every part.
    val several = form.parts.count { it.writes } > 1
    fun row(spot: Cell) = ContentUris.withAppendedId(Data.CONTENT_URI, spot.row).also { touched += spot.part }

    // Rows that two fields share are written once, with the columns that changed.
    val shared = linkedMapOf<Cell, MutableMap<Field, String?>>()
    val added = mutableListOf<Entry>()
    for (old in form.entries) {
        if (old.locked != null || old.spots.isEmpty()) continue
        val now = after[old.id]
        val gone = now == null || now.said.isEmpty()
        if (if (now == null) old.said.isEmpty() else !differs(old, now)) continue
        for (spot in old.spots) when {
            !old.field.whole -> shared.getOrPut(spot) { linkedMapOf() }[old.field] = now?.said?.ifEmpty { null }
            gone -> work += ContentProviderOperation.newDelete(row(spot))
            else -> work += ContentProviderOperation.newUpdate(row(spot)).apply {
                if (now!!.said != old.said) withValue(now.field.column, now.said)
                if (now.type != old.type || now.label != old.label) withValue(Kinds.Phone.TYPE, now.type).withValue(Kinds.Phone.LABEL, now.label)
            }
        }
    }
    for ((spot, values) in shared) {
        val left = form.entries.any { e -> spot in e.spots && (if (e.field in values) values[e.field] != null else e.said.isNotEmpty()) }
        // A row that has nothing left at all goes. One that still holds a middle name or a department stays.
        work += if (!left && !spot.rest) ContentProviderOperation.newDelete(row(spot)) else ContentProviderOperation.newUpdate(row(spot)).apply {
            values.forEach { (field, text) -> withValue(field.column, text) }
            // Of several names the one that was just written is the one to show.
            if (several && values.keys.first().mime == Field.Given.mime) withValue(Data.IS_SUPER_PRIMARY, 1)
        }
    }
    for (now in entries) {
        if (now.said.isEmpty() || now.locked != null || now.spots.isNotEmpty()) continue
        val old = before[now.id]
        // A name that is only known from an app's own part is no change by itself.
        if (old == null || differs(old, now)) added += now
    }
    val target = form.home
    val fresh = target == null && (added.isNotEmpty() || picture?.bytes != null)
    val asks = mutableListOf<ContentProviderOperation.Builder>()
    val starts = mutableListOf<ContentProviderOperation.Builder>()
    if (fresh) starts += ContentProviderOperation.newInsert(RawContacts.CONTENT_URI).withValue(RawContacts.ACCOUNT_TYPE, shelf?.type).withValue(RawContacts.ACCOUNT_NAME, shelf?.name)
    // A new name is written whole, and a new part says who it is about, also when half of the name or all of it was left as it is.
    if (fresh || added.any { it.field.mime == Field.Given.mime }) for (e in entries) if (e.field.mime == Field.Given.mime && e.spots.isEmpty() && e.said.isNotEmpty() && e !in added) added += e
    // Counted once the questions are known, because the new part comes right after them.
    val inserts = mutableListOf<Pair<String, ContentValues>>()
    fun insert(mime: String, values: ContentValues) { inserts += mime to values }
    for ((mime, group) in added.filter { !it.field.whole }.groupBy { it.field.mime }) insert(mime, ContentValues().apply {
        group.forEach { put(it.field.column, it.said) }
        if (mime == Field.Company.mime) put(Kinds.Organization.TYPE, Kinds.Organization.TYPE_WORK)
        if (several && mime == Field.Given.mime) put(Data.IS_SUPER_PRIMARY, 1)
    })
    for (e in added.filter { it.field.whole }) insert(e.field.mime, ContentValues().apply {
        put(e.field.column, e.said)
        when (e.field) {
            Field.Birthday -> put(Kinds.Event.TYPE, Kinds.Event.TYPE_BIRTHDAY)
            Field.Nick -> put(Kinds.Nickname.TYPE, Kinds.Nickname.TYPE_DEFAULT)
            Field.Site -> put(Kinds.Website.TYPE, Kinds.Website.TYPE_OTHER)
            Field.Note -> {}
            else -> { put(Kinds.Phone.TYPE, e.type); put(Kinds.Phone.LABEL, e.label) }
        }
    })
    if (picture != null) {
        if (picture.bytes == null) form.pictures.forEach { work += ContentProviderOperation.newDelete(row(it)) }
        else {
            // The part whose picture is shown now gets the new one, so that no older picture stays in front of it.
            val spot = form.pictures.find { it.part == form.face } ?: form.pictures.find { it.part == target?.id }
            if (spot != null) work += ContentProviderOperation.newUpdate(row(spot)).withValue(Kinds.Photo.PHOTO, picture.bytes).withValue(Data.IS_SUPER_PRIMARY, 1)
            else insert(Kinds.Photo.CONTENT_ITEM_TYPE, ContentValues().apply { put(Kinds.Photo.PHOTO, picture.bytes); put(Data.IS_SUPER_PRIMARY, 1) })
        }
    }
    if (inserts.isNotEmpty() && target != null) touched += target.id
    for (id in touched) form.parts.find { it.id == id }?.let { part ->
        asks += ContentProviderOperation.newAssertQuery(RawContacts.CONTENT_URI).withSelection("${RawContacts._ID}=? AND ${RawContacts.DELETED}=0", arrayOf(id.toString()))
            .withValue(RawContacts.VERSION, part.version).withExpectedCount(1)
    }
    val born = asks.size
    for ((mime, values) in inserts) work += ContentProviderOperation.newInsert(Data.CONTENT_URI).withValues(values).withValue(Data.MIMETYPE, mime)
        .run { if (target != null) withValue(Data.RAW_CONTACT_ID, target.id) else withValueBackReference(Data.RAW_CONTACT_ID, born) }
    // The new part and the parts of the apps stay one person.
    if (fresh) form.parts.forEach { part ->
        work += ContentProviderOperation.newUpdate(AggregationExceptions.CONTENT_URI).withValue(AggregationExceptions.TYPE, AggregationExceptions.TYPE_KEEP_TOGETHER)
            .withValue(AggregationExceptions.RAW_CONTACT_ID1, part.id).withValueBackReference(AggregationExceptions.RAW_CONTACT_ID2, born)
    }
    if (work.isEmpty() && starts.isEmpty()) return arrayListOf()
    return (asks + starts + work).mapTo(arrayListOf()) { it.build() }
}

class DevicePen(private val context: Context) : Pen {
    private val resolver get() = context.contentResolver
    override fun allowed() = context.checkSelfPermission(Manifest.permission.WRITE_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** Account types whose own app carries changes back to where the contacts come from. */
    private fun uploads(): Set<String> = runCatching { ContentResolver.getSyncAdapterTypes().filter { it.authority == AUTHORITY && it.supportsUploading() }.mapTo(hashSetOf()) { it.accountType } }.getOrDefault(emptySet())

    override suspend fun read(key: String): Form? = withContext(Dispatchers.IO) {
        val uri = Contacts.lookupContact(resolver, key.toUri()) ?: return@withContext null
        val region = context.options.first().region
        val uploads = uploads()
        var name = ""; var lead: Long? = null; var photo: String? = null; var shown: Long? = null
        resolver.query(uri, arrayOf(Contacts.DISPLAY_NAME, Contacts.NAME_RAW_CONTACT_ID, Contacts.PHOTO_URI, Contacts.PHOTO_ID), null, null, null)?.use { c ->
            if (!c.moveToFirst()) return@withContext null
            name = c.getString(0).orEmpty(); lead = c.getLong(1); photo = c.getString(2); shown = if (c.isNull(3)) null else c.getLong(3)
        } ?: return@withContext null
        class Row(val part: Part, val id: Long, val mime: String, val data: List<String?>)
        val parts = linkedMapOf<Long, Part>()
        val rows = mutableListOf<Row>()
        val columns = (1..10).map { "data$it" }
        resolver.query(Uri.withAppendedPath(uri, Contacts.Entity.CONTENT_DIRECTORY), arrayOf(Contacts.Entity.RAW_CONTACT_ID, Contacts.Entity.DATA_ID, RawContacts.ACCOUNT_TYPE, RawContacts.ACCOUNT_NAME,
            RawContacts.DATA_SET, RawContacts.VERSION, Data.MIMETYPE) + columns, null, null, Contacts.Entity.RAW_CONTACT_ID + "," + Contacts.Entity.DATA_ID)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val part = parts.getOrPut(id) { Shelf(c.getString(2), c.getString(3)).let { Part(id, it, c.getInt(5), c.isNull(4) && it.writes(uploads)) } }
                val mime = c.getString(6) ?: continue
                // Nothing that is binary is read here, a picture stands in another column.
                rows += Row(part, c.getLong(1), mime, if (mime == Kinds.Photo.CONTENT_ITEM_TYPE) emptyList() else columns.indices.map { c.getString(7 + it) })
            }
        } ?: return@withContext null
        if (parts.isEmpty()) return@withContext null
        // What can be changed comes first, and of that the part that gives the contact its name.
        rows.sortBy { (if (it.part.writes) 0 else 2) + (if (it.part.id == lead) 0 else 1) }
        val entries = mutableListOf<Entry>()
        fun Field.at() = column.removePrefix("data").toInt() - 1
        for (field in Field.entries) {
            val own = rows.filter { it.mime == field.mime && (field != Field.Birthday || it.data[1] == Kinds.Event.TYPE_BIRTHDAY.toString()) }
            if (!field.whole) {
                val row = own.firstOrNull { it.part.writes } ?: own.firstOrNull()?.takeIf { field.mime == Field.Given.mime || it.data[field.at()] != null } ?: continue
                val mine = Field.entries.filter { it.mime == field.mime }.map { it.at() }
                // The display name and the type are made from the rest and are not somebody's own words.
                val known = mine + if (field.mime == Field.Given.mime) listOf(0) else listOf(1, 2)
                val rest = row.data.withIndex().any { (i, text) -> i !in known && i < 9 && !text.isNullOrBlank() }
                val text = row.data[field.at()].orEmpty()
                if (row.part.writes) entries += Entry(entries.size, field, text, spots = listOf(Cell(row.part.id, row.id, rest)))
                // The name of an app's part can be written anew in a part of ours, a company there cannot.
                else if (field.mime == Field.Given.mime) entries += Entry(entries.size, field, text)
                else if (text.isNotBlank()) entries += Entry(entries.size, field, text, locked = row.part.shelf)
                continue
            }
            own.filter { !it.data[field.at()].isNullOrBlank() }.groupBy { val text = it.data[field.at()]!!.trim(); if (field == Field.Phone) same(text, region) else text.lowercase() }.values.forEach { copies ->
                val first = copies.first()
                val type = if (field.kinds.isEmpty()) 0 else first.data[1]?.toIntOrNull() ?: field.kinds.last()
                entries += Entry(entries.size, field, first.data[field.at()]!!.trim(), type, if (field.kinds.isEmpty()) null else first.data[2],
                    copies.filter { it.part.writes }.map { Cell(it.part.id, it.id) }, first.part.shelf.takeIf { !first.part.writes })
            }
        }
        val pictures = rows.filter { it.mime == Kinds.Photo.CONTENT_ITEM_TYPE }
        Form(key, name, parts.values.toList(), entries, photo, pictures.filter { it.part.writes }.map { Cell(it.part.id, it.id) }, pictures.find { it.id == shown }?.part?.id, lead)
    }

    override suspend fun shelves(): List<Shelf> = withContext(Dispatchers.IO) {
        val uploads = uploads()
        val count = linkedMapOf<Shelf, Int>()
        resolver.query(RawContacts.CONTENT_URI, arrayOf(RawContacts.ACCOUNT_TYPE, RawContacts.ACCOUNT_NAME), "${RawContacts.DELETED}=0 AND ${RawContacts.DATA_SET} IS NULL", null, null)?.use { c ->
            while (c.moveToNext()) { val shelf = Shelf(c.getString(0), c.getString(1)); if (shelf.writes(uploads)) count[shelf] = (count[shelf] ?: 0) + 1 }
        }
        val own = if (Build.VERSION.SDK_INT >= 30) Shelf(RawContacts.getLocalAccountType(context), RawContacts.getLocalAccountName(context)) else Shelf(null, null)
        val chosen = try { favorite(own) } catch (_: RuntimeException) { null }
        // Without a choice of the phone, the place where most people already are.
        val all = (listOfNotNull(chosen?.takeIf { it.writes(uploads) || it == own }) + count.entries.sortedByDescending { it.value }.map { it.key } + own).distinct()
        // Since Android 16 nobody new can be kept on the phone alone while an account is its choice, so it is not offered then.
        if (Build.VERSION.SDK_INT < 36 || chosen == null || chosen.local(own)) all else all.filterNot { it.local(own) }
    }
    private fun Shelf.local(own: Shelf) = type == null || this == own || type == "vnd.sec.contact.phone" || type == "com.android.localphone"
    private fun favorite(own: Shelf): Shelf? = when {
        Build.VERSION.SDK_INT >= 36 -> RawContacts.DefaultAccount.getDefaultAccountForNewContacts(resolver).let { now ->
            when (now.state) {
                RawContacts.DefaultAccount.DefaultAccountAndState.DEFAULT_ACCOUNT_STATE_LOCAL -> own
                RawContacts.DefaultAccount.DefaultAccountAndState.DEFAULT_ACCOUNT_STATE_CLOUD -> now.account?.let { Shelf(it.type, it.name) }
                else -> null
            }
        }
        Build.VERSION.SDK_INT >= 33 -> @Suppress("DEPRECATION") ContactsContract.Settings.getDefaultAccount(resolver)?.let { Shelf(it.type, it.name) }
        else -> null
    }

    override suspend fun write(form: Form, entries: List<Entry>, picture: Picture?, shelf: Shelf?): Written = withContext(Dispatchers.IO + NonCancellable) {
        if (!allowed()) return@withContext Written.Refused
        try {
            val steps = steps(form, entries, picture, shelf ?: if (form.home == null) shelves().first() else null)
            if (steps.isEmpty()) return@withContext form.key?.let { Written.Saved(it) } ?: Written.Failed
            val done = resolver.applyBatch(AUTHORITY, steps)
            // The key is asked anew, because a contact that no account keeps elsewhere gets another one with another name.
            val part = done.firstNotNullOfOrNull { it.uri?.takeIf { u -> u.path?.startsWith("/raw_contacts/") == true } } ?: ContentUris.withAppendedId(RawContacts.CONTENT_URI, form.home!!.id)
            RawContacts.getContactLookupUri(resolver, part)?.let { Written.Saved(it.toString()) } ?: Written.Gone
        } catch (_: OperationApplicationException) {
            if (form.key == null) Written.Failed else if (Contacts.lookupContact(resolver, form.key.toUri()) == null) Written.Gone else Written.Changed
        } catch (_: SecurityException) { Written.Refused }
        catch (e: RuntimeException) { android.util.Log.w("DialFlow", "a contact could not be written: ${e.javaClass.simpleName}"); Written.Failed }
        catch (_: android.os.RemoteException) { Written.Failed }
    }

    override suspend fun delete(key: String): Written = withContext(Dispatchers.IO + NonCancellable) {
        if (!allowed()) return@withContext Written.Refused
        try {
            val now = Contacts.lookupContact(resolver, key.toUri()) ?: return@withContext Written.Gone
            if (resolver.delete(Contacts.getLookupUri(resolver, now) ?: now, null, null) > 0) Written.Saved(key) else Written.Failed
        } catch (_: SecurityException) { Written.Refused }
        catch (_: RuntimeException) { Written.Failed }
    }
}
