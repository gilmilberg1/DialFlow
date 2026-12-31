package flow

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import android.content.Intent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class QuickRepliesTest {
    @Test fun savedPersonalReplyOverridesChangingDefaultUntilRemoved() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        suspend fun reply(key: String?) = app.replies.first().replyFor(key, "Built-in")
        assertEquals("Built-in", reply(null))
        app.saveReply(null, " Default ")
        app.saveReply("A", "Personal")
        app.saveReply(null, "Changed")
        assertEquals("Personal", reply("A"))
        assertEquals("Changed", reply("B"))
        assertEquals("Changed", reply(null))
        app.saveReply("A", "  ")
        assertEquals("Changed", reply("A"))
        app.saveReply(null, "")
        assertEquals("Built-in", reply("A"))
    }

    @Test fun draftsPreserveTextAndOrdinaryMessagesStayBlank() {
        val text = "אחזור בקרוב & + #? % 🙂"
        val url = "https://wa.me/972501234567"
        assertEquals(text, chatDraft(url, text).getQueryParameter("text"))
        assertEquals(url, chatDraft(url, null).toString())
        val sms = smsDraft("0501234567", text)
        assertEquals(Intent.ACTION_SENDTO, sms.action)
        assertEquals("0501234567", sms.data?.schemeSpecificPart)
        assertEquals(text, sms.getStringExtra("sms_body"))
        assertFalse(smsDraft("0501234567", null).hasExtra("sms_body"))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "iw-rIL-w384dp-h832dp-mdpi")
class ReplySettingsTest {
    @get:org.junit.Rule val ui = createComposeRule()

    @Test fun editAndRemoveAnOverride() {
        val app = RuntimeEnvironment.getApplication()
        val person = Person("A", "דנה", null, listOf(Line("0501234567", "")))
        ui.setContent { FlowTheme(false) { ReplySettings(listOf(person)) {} } }
        fun waitFor(text: String) {
            ui.waitUntil(8000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        }
        waitFor(person.name)
        ui.onNodeWithText(person.name).performClick()
        ui.onNode(hasSetTextAction()).performTextInput("אחזור בערב")
        ui.onNodeWithText(app.getString(R.string.save)).performClick()
        waitFor(app.getString(R.string.reply_default))
        assertEquals("אחזור בערב", runBlocking { app.replies.first()[replyKey(person.key)] })
        ui.onNodeWithText(person.name).performClick()
        ui.onNodeWithText(app.getString(R.string.reply_reset)).performClick()
        waitFor(app.getString(R.string.reply_default))
        assertNull(runBlocking { app.replies.first()[replyKey(person.key)] })
    }
}
