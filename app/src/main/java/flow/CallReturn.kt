package flow

import android.content.Intent
import android.provider.CallLog
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow

/** What other apps hand to the phone app: a number for the keypad, or the wish to see the calls. Nothing is ever dialed by it. */
object Handed {
    private val number = MutableStateFlow<String?>(null)
    private val page = MutableStateFlow<Page?>(null)
    fun take(intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_DIAL -> page.value = Page.Keypad
            Intent.ACTION_VIEW -> page.value = if (intent.type == CallLog.Calls.CONTENT_TYPE) Page.Calls else if (intent.data?.scheme == "tel") Page.Keypad else return
            else -> return
        }
        if (page.value == Page.Keypad) number.value = digitsOf(intent.data?.takeIf { it.scheme == "tel" }?.schemeSpecificPart.orEmpty())
        // Taken once. Turning the phone must not bring the number back.
        intent.action = Intent.ACTION_MAIN
    }
    fun digitsOf(raw: String) = raw.filter { it.isDigit() || it in "+*#" }.take(64)

    /** Moves to the page that was asked for. */
    @android.annotation.SuppressLint("MissingPermission") // Android allows the call to the phone app, and only the phone app gets here.
    @Composable
    fun Lead(shown: Page, go: (Page) -> Unit) {
        val wish by page.collectAsStateWithLifecycle()
        LaunchedEffect(wish) { wish?.let { if (it != shown) go(it); page.value = null } }
        // Looking at the calls takes the phone's note about missed ones away. Only the phone app may do that.
        val context = LocalContext.current
        if (shown == Page.Calls) LaunchedEffect(Unit) { try { if (PhoneRole(context).ours()) context.getSystemService(android.telecom.TelecomManager::class.java)?.cancelMissedCallsNotification() } catch (_: RuntimeException) {} }
    }
    @Composable
    fun Number(fill: (String) -> Unit) {
        val given by number.collectAsStateWithLifecycle()
        LaunchedEffect(given) { given?.let { if (it.isNotEmpty()) fill(it); number.value = null } }
    }
}

/** A quiet capsule over every page while a call runs, the way back to its screen. */
@Composable
fun CallReturn(dark: Boolean) {
    val board by Desk.board.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var kept by remember { mutableStateOf<Leg?>(null) }
    board.front?.takeIf { it.state.live }?.let { kept = it }
    FlowTheme(dark) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars), contentAlignment = Alignment.TopCenter) {
            AnimatedVisibility(board.live, enter = slideInVertically(spring(.8f, 380f)) { -it * 2 } + fadeIn(), exit = slideOutVertically(tween(220)) { -it * 2 } + fadeOut(tween(200))) {
                val leg = kept ?: return@AnimatedVisibility
                val look = LocalLook.current
                val held = leg.state == LegState.Held
                val label = stringResource(R.string.back_to_call)
                Row(Modifier.padding(top = 4.dp, bottom = 10.dp).tappable(label) { context.startActivity(CallNotice.screen(context)) }.soft(8.dp, CircleShape, look)
                    .background(if (held) (if (dark) NightCall else DayCall).amber else look.leaf, CircleShape).padding(horizontal = 18.dp, vertical = 9.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                    Icon(if (held) CallGlyphs.pause else CallGlyphs.handset, null, Modifier.size(17.dp), tint = androidx.compose.ui.graphics.Color.White)
                    Text(context.nameOf(leg), Modifier.widthIn(max = 170.dp), color = androidx.compose.ui.graphics.Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (leg.since > 0) Text(running(leg.since, System::currentTimeMillis), color = androidx.compose.ui.graphics.Color.White.copy(alpha = .9f), fontSize = 14.sp)
                }
            }
        }
    }
}
