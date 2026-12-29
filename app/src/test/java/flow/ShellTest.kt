package flow

import org.junit.Test
import org.junit.Assert.*

class ShellTest {
    @Test fun translationParity() {
        fun keys(folder: String): Set<String> {
            val file = java.io.File("src/main/res/$folder/strings.xml")
            val nodes = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(file).getElementsByTagName("string")
            return (0 until nodes.length).map { nodes.item(it).attributes.getNamedItem("name").nodeValue }.toSet()
        }
        assertEquals(keys("values"), keys("values-iw"))
    }
    @Test fun favoritesFirst() {
        assertEquals(listOf(Page.Contacts, Page.Calls, Page.Favorites, Page.Keypad, Page.Settings), tabs)
        assertEquals(5, Page.entries.map { it.label }.distinct().size)
    }
}
