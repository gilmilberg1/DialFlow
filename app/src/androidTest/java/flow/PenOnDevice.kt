package flow

import android.Manifest
import android.content.*
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract.*
import android.provider.ContactsContract.CommonDataKinds as Kinds
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.runner.RunWith

/**
 * Writes real contacts of an EMULATOR and compares every row of the phone's table before and after. Started only by
 * scripts/device-check.sh, never on a phone. Everyone in it is made up and is taken away again.
 */
@RunWith(AndroidJUnit4::class)
class PenOnDevice {
    private val test = InstrumentationRegistry.getInstrumentation()
    private val context get() = test.targetContext
    private val resolver get() = context.contentResolver
    private val pen by lazy { DevicePen(context) }
    private val born = mutableListOf<Long>()

    @Before fun only() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("pen") == "true")
        assumeTrue(Build.HARDWARE in listOf("ranchu", "goldfish"))
        for (p in listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)) test.uiAutomation.grantRuntimePermission(context.packageName, p)
    }
    @After fun clean() {
        val own = RawContacts.CONTENT_URI.buildUpon().appendQueryParameter(CALLER_IS_SYNCADAPTER, "true").build()
        born.forEach { resolver.delete(ContentUris.withAppendedId(own, it), null, null) }
    }

    private fun raw(type: String?, name: String?) = ContentUris.parseId(resolver.insert(RawContacts.CONTENT_URI, ContentValues().apply { put(RawContacts.ACCOUNT_TYPE, type); put(RawContacts.ACCOUNT_NAME, name) })!!).also { born += it }
    private fun row(raw: Long, mime: String, vararg values: Pair<String, Any?>) = ContentUris.parseId(resolver.insert(Data.CONTENT_URI, ContentValues().apply {
        put(Data.RAW_CONTACT_ID, raw); put(Data.MIMETYPE, mime)
        values.forEach { (k, v) -> when (v) { is Int -> put(k, v); is ByteArray -> put(k, v); else -> put(k, v as String?) } }
    })!!)
    private fun join(a: Long, b: Long) { resolver.update(AggregationExceptions.CONTENT_URI, ContentValues().apply {
        put(AggregationExceptions.TYPE, AggregationExceptions.TYPE_KEEP_TOGETHER); put(AggregationExceptions.RAW_CONTACT_ID1, a); put(AggregationExceptions.RAW_CONTACT_ID2, b) }, null, null) }
    private fun key(raw: Long) = RawContacts.getContactLookupUri(resolver, ContentUris.withAppendedId(RawContacts.CONTENT_URI, raw)).toString()
    private fun contact(raw: Long) = resolver.query(ContentUris.withAppendedId(RawContacts.CONTENT_URI, raw), arrayOf(RawContacts.CONTACT_ID), null, null, null)!!.use { it.moveToFirst(); it.getLong(0) }

    /** Every column of every row of these parts, by the number of the row. Marks of use and of sync are not anybody's words. */
    private fun rows(vararg raws: Long): Map<Long, Map<String, String?>> = resolver.query(Data.CONTENT_URI, null, "${Data.RAW_CONTACT_ID} IN (${raws.joinToString()})", null, null)!!.use { c ->
        buildMap { while (c.moveToNext()) put(c.getLong(c.getColumnIndexOrThrow(Data._ID)), c.columnNames.indices.filter { i -> c.getColumnName(i).let { it == "mimetype" || it == "raw_contact_id" || it == "data_version" || it.matches(Regex("data(_sync)?\\d+")) } }
            .associate { i -> c.getColumnName(i) to if (c.getType(i) == android.database.Cursor.FIELD_TYPE_BLOB) c.getBlob(i).contentHashCode().toString() else c.getString(i) }) }
    }
    private fun version(raw: Long) = resolver.query(ContentUris.withAppendedId(RawContacts.CONTENT_URI, raw), arrayOf(RawContacts.VERSION), null, null, null)!!.use { it.moveToFirst(); it.getInt(0) }
    private fun List<Entry>.of(f: Field, text: String? = null) = first { it.field == f && (text == null || it.text == text) }
    private fun List<Entry>.with(e: Entry, text: String) = map { if (it.id == e.id) it.copy(text = text) else it }
    private fun write(form: Form, entries: List<Entry>, picture: Picture? = null, shelf: Shelf? = null) = runBlocking { pen.write(form, entries, picture, shelf) }
    private fun read(key: String) = runBlocking { pen.read(key) }!!
    private fun jpeg(color: Int) = Bitmap.createBitmap(720, 720, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }.jpeg()

    private var google = 0L; private var chat = 0L
    private val mine = mutableMapOf<String, Long>()
    /** One person in two accounts, with many things that DialFlow does not show. */
    private fun joined(): String {
        google = raw("com.google", "someone@example.com"); chat = raw("com.whatsapp", "WhatsApp")
        fun own(name: String, mime: String, vararg values: Pair<String, Any?>) { mine[name] = row(google, mime, *values) }
        own("name", Field.Given.mime, "data2" to "דני", "data3" to "כהן", "data5" to "יוסף", "data7" to "dani")
        own("mobile", Field.Phone.mime, "data1" to "054-555-0171", "data2" to Kinds.Phone.TYPE_MOBILE)
        own("cabin", Field.Phone.mime, "data1" to "035550172", "data2" to Kinds.Phone.TYPE_CUSTOM, "data3" to "הצימר")
        own("mail", Field.Email.mime, "data1" to "dani@example.com", "data2" to Kinds.Email.TYPE_WORK)
        own("wedding", Field.Birthday.mime, "data1" to "2015-06-01", "data2" to Kinds.Event.TYPE_ANNIVERSARY)
        own("work", Field.Company.mime, "data1" to "מאפייה", "data2" to Kinds.Organization.TYPE_WORK, "data4" to "אופה", "data5" to "לילה")
        own("note", Field.Note.mime, "data1" to "אוהב קפה")
        own("relation", Kinds.Relation.CONTENT_ITEM_TYPE, "data1" to "רות", "data2" to Kinds.Relation.TYPE_MOTHER)
        own("other", "vnd.android.cursor.item/vnd.example.thing", "data1" to "a", "data9" to "b", "data15" to byteArrayOf(1, 2, 3))
        row(chat, Field.Given.mime, "data2" to "דני"); row(chat, Field.Phone.mime, "data1" to "+972545550171", "data2" to Kinds.Phone.TYPE_MOBILE)
        row(chat, "vnd.android.cursor.item/vnd.com.whatsapp.profile", "data1" to "972545550171@s.whatsapp.net", "data3" to "+972 54-555-0171")
        row(chat, Field.Email.mime, "data1" to "only.there@example.com", "data2" to Kinds.Email.TYPE_HOME)
        join(google, chat)
        assertEquals("one person", contact(google), contact(chat))
        return key(google)
    }

    @Test fun onlyWhatWasChangedIsWritten() {
        val form = read(joined()); val before = rows(google, chat); val stamp = version(chat)
        assertEquals("the same number in two spellings is one line", 2, form.entries.count { it.field == Field.Phone })
        assertEquals("what only the app has is locked", "com.whatsapp", form.entries.of(Field.Email, "only.there@example.com").locked?.type)
        var now = form.entries.with(form.entries.of(Field.Family), "לוי")
        now = now.with(now.of(Field.Phone, "035550172"), "035550179")
        now = now.with(now.of(Field.Job), "")
        now = now + Entry(1000, Field.Phone, " 0545550173 ") + Entry(1001, Field.Birthday, "1990-05-12") + Entry(1002, Field.Address, "הגפן 3\nחיפה") + Entry(1003, Field.Site, "")
        val done = write(form, now)
        assertTrue("$done", done is Written.Saved)
        val after = rows(google, chat)
        val changed = setOf("name", "cabin", "work").map { mine.getValue(it) }.toSet()
        for ((id, row) in before) if (id !in changed) assertEquals("row ${row["mimetype"]}", row, after[id])
        assertEquals("the app's part was not touched at all", stamp, version(chat))
        after.getValue(mine.getValue("name")).let { assertEquals("לוי", it["data3"]); assertEquals("דני", it["data2"]); assertEquals("a middle name stays", "יוסף", it["data5"]); assertEquals("dani", it["data7"]) }
        after.getValue(mine.getValue("cabin")).let { assertEquals("035550179", it["data1"]); assertEquals("its own label stays", "הצימר", it["data3"]); assertEquals("0", it["data2"]) }
        after.getValue(mine.getValue("work")).let { assertNull(it["data4"]); assertEquals("מאפייה", it["data1"]); assertEquals("לילה", it["data5"]) }
        val added = after.filterKeys { it !in before }.values
        assertEquals(3, added.size)
        assertTrue(added.all { it["raw_contact_id"] == google.toString() })
        assertEquals("0545550173", added.single { it["mimetype"] == Field.Phone.mime }["data1"])
        assertEquals("1990-05-12", added.single { it["mimetype"] == Field.Birthday.mime }.let { assertEquals("3", it["data2"]); it["data1"] })
        assertEquals("still one person", contact(google), contact(chat))
        read((done as Written.Saved).key).let { assertTrue("shown name: ${it.name}", "לוי" in it.name); assertEquals(3, it.entries.count { e -> e.field == Field.Phone }) }
        // Written again without a change, nothing happens.
        val again = read(done.key); val quiet = rows(google, chat)
        assertTrue(write(again, again.entries) is Written.Saved); assertEquals(quiet, rows(google, chat))
    }

    @Test fun someoneElseWroteMeanwhile() {
        val form = read(joined())
        resolver.update(ContentUris.withAppendedId(Data.CONTENT_URI, mine.getValue("note")), ContentValues().apply { put("data1", "אוהב תה") }, null, null)
        val before = rows(google, chat)
        val draft = Draft(form)
        draft.put(draft.entries.of(Field.Given).copy(text = "דניאל")); draft.put(draft.entries.of(Field.Phone, "054-555-0171").copy(text = "0545550188")); draft.add(Field.Nick, "דנדן")
        assertEquals(Written.Changed, write(draft.base, draft.lasting))
        assertEquals("nothing was written", before, rows(google, chat))
        draft.rebase(read(form.key!!))
        assertEquals("the other one's words are seen", "אוהב תה", draft.entries.of(Field.Note).text)
        assertTrue(write(draft.base, draft.lasting) is Written.Saved)
        val after = rows(google, chat)
        assertEquals("אוהב תה", after.getValue(mine.getValue("note"))["data1"]); assertEquals("דניאל", after.getValue(mine.getValue("name"))["data2"]); assertEquals("0545550188", after.getValue(mine.getValue("mobile"))["data1"])
        for ((id, row) in before) if (id != mine["name"] && id != mine["mobile"]) assertEquals(row, after[id])
    }

    @Test fun aPersonOnlyAnAppKnowsGetsAPartOfTheirOwn() {
        chat = raw("com.whatsapp", "WhatsApp")
        row(chat, Field.Given.mime, "data2" to "גלית", "data3" to "רז"); row(chat, Field.Phone.mime, "data1" to "+972545550174", "data2" to Kinds.Phone.TYPE_MOBILE)
        val form = read(key(chat)); val before = rows(chat)
        assertNull(form.home); assertEquals("com.whatsapp", form.entries.of(Field.Phone).locked?.type)
        val done = write(form, form.entries + Entry(1000, Field.Note, "שכנה"), Picture(jpeg(0xff3366aa.toInt())), Shelf(null, null))
        assertTrue("$done", done is Written.Saved)
        assertEquals("the app's rows are as they were", before, rows(chat))
        val now = read((done as Written.Saved).key)
        now.parts.forEach { if (it.id != chat) born += it.id }
        assertEquals(2, now.parts.size); assertNotNull(now.home); assertNotNull(now.photo)
        assertEquals("שכנה", now.entries.of(Field.Note).text); assertEquals("גלית", now.entries.of(Field.Given).text); assertEquals("רז", now.entries.of(Field.Family).text)
    }

    @Test fun aNewPersonAndTheirPicture() {
        val shelves = runBlocking { pen.shelves() }
        assertTrue(shelves.isNotEmpty()); assertTrue("$shelves", shelves.none { it.type == "com.whatsapp" })
        val draft = blank("נטע בר", "0545550175"); draft.add(Field.Email, "neta@example.com")
        val done = write(draft.base, draft.lasting, Picture(jpeg(0xffaa3333.toInt())), shelves.first())
        assertTrue("$done", done is Written.Saved)
        val form = read((done as Written.Saved).key); born += form.parts.map { it.id }
        assertEquals("נטע", form.entries.of(Field.Given).text); assertEquals("בר", form.entries.of(Field.Family).text); assertEquals("0545550175", form.entries.of(Field.Phone).text)
        fun color() = resolver.openInputStream(Uri.parse(read(form.key!!).photo))!!.use { android.graphics.BitmapFactory.decodeStream(it) }.let { assertEquals("a large picture", 720, it.width); it.getPixel(300, 300) }
        assertTrue(android.graphics.Color.red(color()) > 140)
        // Another picture takes the place of the first one, and it can go again.
        assertTrue(write(form, form.entries, Picture(jpeg(0xff3333aa.toInt()))) is Written.Saved)
        assertTrue(android.graphics.Color.blue(color()) > 140)
        val pictured = read(form.key!!); assertEquals(1, pictured.pictures.size)
        assertTrue(write(pictured, pictured.entries, Picture(null)) is Written.Saved); assertNull(read(form.key!!).photo)
        // A name of a contact that only the phone has is part of its key. The new key is told, and it leads to the same person.
        val last = read(form.key!!); val id = contact(born.last())
        val renamed = write(last, last.entries.with(last.entries.of(Field.Given), "נעמה"))
        assertTrue("$renamed", renamed is Written.Saved)
        assertEquals(id, ContentUris.parseId(Contacts.lookupContact(resolver, Uri.parse((renamed as Written.Saved).key))))
        // And someone who is deleted is gone, whole.
        assertTrue(runBlocking { pen.delete(renamed.key) } is Written.Saved)
        assertNull(runBlocking { pen.read(renamed.key) })
        assertEquals(Written.Gone, runBlocking { pen.delete(renamed.key) })
        assertEquals(Written.Gone, write(last, last.entries.with(last.entries.of(Field.Given), "אחר")))
    }
}
