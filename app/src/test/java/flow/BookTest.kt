package flow

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config

class NumberTest {
    @Test fun preferenceMustMatch() {
        val a = Line("054-1234567", "A")
        val p = Person("1", "אבי Cohen", null, listOf(a, Line("2", "B")))
        assertNull(p.preferred(null))
        assertNull(p.preferred("3"))
        assertEquals(a, p.preferred(a.raw))
        assertTrue(p.matches("אבי CO"))
        assertTrue(p.matches("054123"))
    }
    @Test fun normalization() {
        assertNull(international("054-1234567","IL"))
        assertEquals("+972545556789", international("054-5556789","IL"))
        assertEquals("+14155552671", international("+1 415 555 2671","IL"))
        assertNull(international("*123#", "IL"))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BookTest {
    @Test fun reopen() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val name = "test.db"
        Book.open(app, name).let {
            val dao = it.library()
            assertEquals(3, dao.groups().first().size)
            dao.add(listOf("a","b","a"))
            dao.prefer("a","1")
            dao.join(Member("a",1))
            dao.reorder(listOf("b","a"))
            it.close()
        }
        Book.open(app, name).let {
            val dao = it.library()
            assertEquals(listOf(Star("b",0), Star("a",1,"1")), dao.stars().first())
            assertEquals(listOf(Member("a",1)), dao.members().first())
            dao.migrateKey(dao.find("a")!!, "c")
            assertEquals("c", dao.members().first().single().key)
            dao.remove("c")
            assertTrue(dao.members().first().isEmpty())
            it.close()
        }
    }
}
