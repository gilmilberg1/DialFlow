package flow

import android.content.ContentProviderOperation
import android.os.Build
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Fills an emulator with the synthetic people used by scripts/device-check.sh. Skipped unless that script asks for
 * it, and never runs on a phone. The app itself has no permission to write contacts, the shell lends it here.
 */
@RunWith(AndroidJUnit4::class)
class SeedContacts {
    private class Fake(val name: String, val face: Int?, val star: Boolean = false)

    @Test fun seed() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("seed") == "true")
        assumeTrue(Build.HARDWARE in listOf("ranchu", "goldfish"))
        val test = InstrumentationRegistry.getInstrumentation()
        val names = listOf("נועה", "אמא", "אבא", "מאיה", "איתי", "עומר", "דניאל", "אורי", "גיא")
        // The people of the concept images in one emulator, so that the same moment can be compared like for like.
        val cast = listOf("אבא" to "cast0", "יעל" to "cast6", "נועה" to "cast1", "שירה" to "mock2", "אמא" to "cast2", "עומר" to "mock6", "דניאל" to "cast3",
            "רועי" to "cast4", "מיכל" to "cast5", "גיא" to "cast3", "דנה" to "mock0", "אורי" to "cast4")
        val concept = InstrumentationRegistry.getArguments().getString("cast") == "true"
        val people = if (concept) cast.mapIndexed { i, (name, _) -> Fake(name, i, true) } else names.mapIndexed { i, name -> Fake(name, i, true) } + listOf(
            Fake("אביגיל", null), Fake("אבנר", 7), Fake("אחיה", 5), Fake("אלון", 8), Fake("אמיר", 4), Fake("אריאל", 6),
            Fake("בועז", 8), Fake("גלית לוי", 1), Fake("דנה", 0), Fake("Alex", 4), Fake("Dana Cohen", null))
        test.uiAutomation.adoptShellPermissionIdentity()
        try {
            people.forEachIndexed { i, person ->
                fun data(type: String) = ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(ContactsContract.Data.MIMETYPE, type)
                val rows = arrayListOf(
                    ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                        .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                        .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
                        .withValue(ContactsContract.RawContacts.STARRED, if (person.star) 1 else 0).build(),
                    data(StructuredName.CONTENT_ITEM_TYPE).withValue(StructuredName.DISPLAY_NAME, person.name).build(),
                    // 555-01xx style numbers that reach nobody.
                    data(Phone.CONTENT_ITEM_TYPE).withValue(Phone.NUMBER, "05455501" + i.toString().padStart(2, '0'))
                        .withValue(Phone.TYPE, Phone.TYPE_MOBILE).build())
                // The row that WhatsApp adds to a contact it knows. One person of the cast has none.
                if (InstrumentationRegistry.getArguments().getString("chat") == "true" && person.name != "נועה")
                    rows += data("vnd.android.cursor.item/vnd.com.whatsapp.profile")
                        .withValue(ContactsContract.Data.DATA1, "9725455501" + i.toString().padStart(2, '0') + "@s.whatsapp.net").build()
                person.face?.let { face ->
                    val bytes = test.context.assets.open((if (concept) cast[face].second else "mock$face") + ".jpg").use { it.readBytes() }
                    rows += data(Photo.CONTENT_ITEM_TYPE).withValue(Photo.PHOTO, bytes).build()
                }
                test.targetContext.contentResolver.applyBatch(ContactsContract.AUTHORITY, rows)
            }
        } finally { test.uiAutomation.dropShellPermissionIdentity() }
    }
}
