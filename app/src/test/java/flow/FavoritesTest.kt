package flow

import android.Manifest
import android.content.*
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.time.Duration

class FixtureProvider : ContentProvider() {
    var starred = setOf(1)
    var present = setOf(1, 2)
    var revision = 1L
    var filtered = false
    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): MatrixCursor {
        require(uri == Phone.CONTENT_URI)
        val columns = requireNotNull(projection)
        require(ContactsContract.Contacts.STARRED in columns)
        val onlyStars = selection == "starred=1"
        if (onlyStars) filtered = true
        val cursor = MatrixCursor(columns)
        for (id in present) {
            if (onlyStars && id !in starred) continue
            for (number in listOf("123", "123", "456")) {
                val data = mapOf(Phone.CONTACT_ID to id, Phone.LOOKUP_KEY to "fixture$id",
                    Phone.DISPLAY_NAME to "Person $id", Phone.PHOTO_THUMBNAIL_URI to "content://photos/$id",
                    Phone.NUMBER to number, Phone.TYPE to Phone.TYPE_HOME,
                    ContactsContract.Contacts.STARRED to if (id in starred) 1 else 0,
                    ContactsContract.Contacts.CONTACT_LAST_UPDATED_TIMESTAMP to revision)
                cursor.addRow(columns.map { data[it] })
            }
        }
        return cursor
    }
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri = error("Read only")
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int = error("Read only")
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?): Int = error("Read only")
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@LooperMode(LooperMode.Mode.PAUSED)
class FavoritesTest {
    private val app get() = RuntimeEnvironment.getApplication()

    private fun awaitSnapshot(condition: () -> Boolean) {
        val main = Shadows.shadowOf(android.os.Looper.getMainLooper())
        repeat(300) {
            main.idleFor(Duration.ofMillis(50))
            if (condition()) return
            Thread.sleep(10)
        }
        fail("Snapshot did not converge")
    }

    @Test fun providerFirstGrantAndChange() {
        val provider = Robolectric.setupContentProvider(FixtureProvider::class.java, ContactsContract.AUTHORITY)
        val book = Book.open(app, "provider.db")
        val dao = book.library()
        val model = Model(app, DeviceDirectory(app), dao)
        try {
            Shadows.shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
            model.refresh()
            awaitSnapshot { model.address.value.people.size == 2 }
            assertTrue(provider.filtered)
            val first = model.address.value.people.first()
            assertEquals(listOf(first.key), runBlocking { dao.stars().first().map { it.key } })
            assertEquals("Person 1",first.name)
            assertEquals(2, first.lines.size)
            assertNull(first.preferred(null))
            provider.starred = setOf(2)
            provider.revision++
            app.contentResolver.notifyChange(Phone.CONTENT_URI, null)
            awaitSnapshot { model.address.value.people.firstOrNull()?.revision == 2L }
            val refreshed = model.address.value.people
            assertEquals(first.photo, refreshed.first().photo)
            assertEquals(refreshed.last().key, runBlocking { dao.stars().first().single().key })
            provider.starred = emptySet()
            model.refresh()
            awaitSnapshot { model.address.value.people.none { it.starred } }
            assertTrue(runBlocking { dao.stars().first().isEmpty() })
        } finally { model.stop(); book.close() }
    }

    @Test fun reconcileAcrossRestart() = runBlocking {
        val book = Book.open(app, "restart.db")
        val dao = book.library()
        dao.add(listOf("local"))
        val keys = linkedSetOf("a","b","local")
        dao.reconcile(keys, keys)
        dao.reorder(listOf("b","local","a"))
        dao.join(Member("a",1))
        dao.prefer("a","123")
        book.close()
        val reopened = Book.open(app,"restart.db")
        val db = reopened.library()
        try {
            fun order() = runBlocking { db.stars().first().map { it.key } }
            assertEquals(listOf("b","local","a"),order())
            repeat(2) { db.reconcile(keys + "c", keys + "c") }
            assertEquals(listOf("b","local","a","c"),order())
            db.reconcile(emptySet(), null)
            assertEquals(4,order().size)
            db.reconcile(setOf("a"),setOf("a","b","local"))
            assertEquals(listOf("local","a"),order())
            db.reconcile(emptySet(),emptySet())
            assertTrue(order().isEmpty())
            db.reconcile(keys,keys)
            assertEquals(listOf("b","local","a"),order())
            assertEquals("123",db.find("a")?.preferred)
            // The number of someone who is no favorite is kept without making them one.
            db.remember("z", "456")
            db.reconcile(keys, keys + "z")
            assertEquals(listOf("b","local","a"),order())
            assertEquals(mapOf("a" to "123", "z" to "456"), db.answers().first().associate { it.key to it.preferred })
            db.add(listOf("z"))
            assertEquals(listOf("b","local","a","z"),order())
            assertEquals("456",db.find("z")?.preferred)
            db.remove("z")
            assertEquals(Member("a",1),db.members().first().single())
            db.unfavorite("a",true)
            db.reconcile(keys,keys)
            assertFalse("a" in order())
            db.add(listOf("a"))
            assertEquals(3,order().size)
        } finally { reopened.close() }
    }

    @Test fun upgradeKeepsLocalPins() = runBlocking {
        val name = "upgrade.db"
        app.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use {
            val schema = org.json.JSONObject(java.io.File("schemas/flow.Book/1.json").readText())
                .getJSONObject("database").getJSONArray("entities")
            for (i in 0 until schema.length()) {
                val entity = schema.getJSONObject(i)
                it.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}",entity.getString("tableName")))
            }
            it.execSQL("INSERT INTO Star VALUES ('pin',4,'123')")
            it.version = 1
        }
        val book = Book.open(app,name)
        try {
            book.library().reconcile(emptySet(),setOf("pin"))
            assertEquals(Star("pin",4,"123"),book.library().stars().first().single())
        } finally { book.close() }
    }
}
