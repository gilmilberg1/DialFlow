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
    @Test fun oneNumberInTwoSpellingsIsOneNumber() {
        val lines = merge(listOf(Line("054-555-0101", "Mobile", chat = false), Line("0545550101", "Mobile"), Line("+972 54 555 0101", "Work", main = true)), "IL")
        assertEquals("054-555-0101", lines.single().raw)
        assertTrue(lines.single().chat && lines.single().main)
        val person = Person("k", "", null, lines)
        for (action in listOf(Action.Call, Action.Sms, Action.Chat)) assertEquals("054-555-0101", person.line(action, null)?.raw)
        // An answer stored under a spelling that now belongs to the merged line still counts.
        assertNotNull(person.preferred("0545550101"))
        assertEquals(2, merge(listOf(Line("054-555-0101", ""), Line("03-555-0101", "")), "IL").size)
        assertEquals("another country", 2, merge(listOf(Line("054-555-0101", ""), Line("+44 54 555 0101", "")), "IL").size)
        assertEquals(2, merge(listOf(Line("*2700", ""), Line("2700", "")), "IL").size)
    }
    @Test fun askedOnceThenRemembered() {
        val person = Person("k", "", null, listOf(Line("054-555-0101", "Mobile"), Line("03-555-0101", "Home", chat = false), Line("052-555-0102", "Work")))
        assertNull(person.line(Action.Call, null))
        for (action in listOf(Action.Call, Action.Sms, Action.Chat)) assertEquals("052-555-0102", person.line(action, "052-555-0102")?.raw)
        assertEquals("the same number, written anew", "052-555-0102", person.line(Action.Call, "+972525550102")?.raw)
        assertEquals("no WhatsApp there", "054-555-0101", person.line(Action.Chat, "03-555-0101")?.raw)
        // The chosen number left the contact: ask again. Asking on purpose stays.
        assertNull(person.line(Action.Call, "050-555-0109"))
        assertNull(person.line(Action.Call, ASK))
        val main = person.copy(lines = person.lines.map { it.copy(main = it.label == "Home") })
        assertEquals("the phone's own default", "03-555-0101", main.line(Action.Call, null)?.raw)
        assertNull(main.line(Action.Call, ASK))
        assertEquals("052-555-0102", main.line(Action.Call, "052-555-0102")?.raw)
    }
    @Test fun countriesAreFoundByNameAndCode() {
        val he = java.util.Locale.forLanguageTag("he")
        val all = countries("DE", he)
        assertEquals(listOf("DE", "IL", "US", "GB", "CA", "FR"), all.take(6).map { it.region })
        assertTrue(all.size > 200)
        assertEquals(all.size, all.map { it.region }.toSet().size)
        fun find(text: String) = all.filter { it.matches(text, he) }.map { it.region }
        assertTrue("IL" in find("+972"))
        assertTrue("IL" in find("israel"))
        assertEquals(listOf("GB"), find("gb"))
        assertTrue(find("33").contains("FR") && "IL" !in find("33"))
        assertEquals(972, all.first { it.region == "IL" }.code)
        assertEquals("\uD83C\uDDEE\uD83C\uDDF1", flag("il"))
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
