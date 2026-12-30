package flow

import android.Manifest
import android.annotation.SuppressLint
import android.content.*
import android.content.pm.PackageManager
import android.telecom.*
import android.telephony.TelephonyManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.*
import androidx.datastore.preferences.core.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

/** One SIM as the phone names it. [id] is what is stored for a person. */
data class Sim(val id: String, val name: String)

interface Sims {
    /** Two cards are in use. Needs no permission, so that nobody with one card ever hears of it. */
    fun two(): Boolean
    fun allowed(): Boolean
    fun list(): List<Sim>
}

class DeviceSims(private val context: Context) : Sims {
    override fun two(): Boolean {
        val phone = context.getSystemService(TelephonyManager::class.java) ?: return false
        @Suppress("DEPRECATION") val slots = if (android.os.Build.VERSION.SDK_INT >= 30) phone.activeModemCount else phone.phoneCount
        return (0 until slots).count { phone.getSimState(it) == TelephonyManager.SIM_STATE_READY } > 1
    }
    override fun allowed() = context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
    @SuppressLint("MissingPermission")
    override fun list(): List<Sim> {
        if (!allowed()) return emptyList()
        val telecom = context.getSystemService(TelecomManager::class.java) ?: return emptyList()
        return try {
            telecom.callCapablePhoneAccounts.mapNotNull { handle ->
                val account = telecom.getPhoneAccount(handle)?.takeIf { it.hasCapabilities(PhoneAccount.CAPABILITY_SIM_SUBSCRIPTION) } ?: return@mapNotNull null
                Sim(handle.componentName.flattenToString() + "|" + handle.id, account.label?.toString().orEmpty().ifBlank { handle.id })
            }
        } catch (_: RuntimeException) { emptyList() }
    }
}

/** The account to call with, or null when nothing was chosen or the card is no longer in the phone. */
fun Sims.handle(id: String?): PhoneAccountHandle? {
    if (id == null || list().none { it.id == id }) return null
    val owner = ComponentName.unflattenFromString(id.substringBefore('|')) ?: return null
    return PhoneAccountHandle(owner, id.substringAfter('|'))
}

private const val SIM = "sim:"
private fun simKey(person: String) = stringPreferencesKey(SIM + person)
suspend fun Context.simOf(person: String) = store.data.first()[simKey(person)]
suspend fun Context.keepSim(person: String, id: String?) { store.edit { if (id == null) it.remove(simKey(person)) else it[simKey(person)] = id } }

/** Android gives a contact a new key now and then. The chosen card follows the person. */
suspend fun Context.followSims(present: Set<String>, resolve: suspend (String) -> String?) {
    val lost = store.data.first().asMap().keys.map { it.name }.filter { it.startsWith(SIM) && it.removePrefix(SIM) !in present }
    for (name in lost) {
        val old = name.removePrefix(SIM)
        val next = resolve(old)?.takeIf { it != old } ?: continue
        store.edit { data -> data[simKey(old)]?.let { data[simKey(next)] = it }; data.remove(simKey(old)) }
    }
}

/** Which card calls this person. Shown only on a phone with two, and the phone asks for access only when this is touched. */
@Composable
fun SimRow(sims: Sims, person: Person) {
    if (!remember { sims.two() }) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var turn by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf(false) }
    val list = remember(turn) { sims.list() }
    val chosen by remember(person.key) { context.store.data.map { it[simKey(person.key)] } }.collectAsStateWithLifecycle(null)
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { turn++; open = it }
    val same = stringResource(R.string.sim_same)
    ChoiceRow(stringResource(R.string.sim), list.find { it.id == chosen }?.name ?: same) {
        if (sims.allowed()) { turn++; open = true } else ask.launch(Manifest.permission.READ_PHONE_STATE)
    }
    if (open) Tray(stringResource(R.string.sim), { open = false }, person.name) { leave ->
        (listOf(Sim("", same)) + list).forEach { sim ->
            Pick(sim.name, sim.id == (chosen?.takeIf { id -> list.any { it.id == id } } ?: ""), { Icon(if (sim.id.isEmpty()) Glyphs.receiver else Glyphs.card, null, Modifier.size(20.dp), tint = it) }) {
                scope.launch { context.keepSim(person.key, sim.id.ifEmpty { null }) }
                leave()
            }
        }
    }
}

@Composable
private fun ChoiceRow(title: String, value: String, act: () -> Unit) {
    val look = LocalLook.current
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).tappable(depth = .985f, onClick = act).padding(horizontal = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(value, color = look.soft, fontSize = 15.sp, maxLines = 1)
        Icon(Glyphs.onward, null, Modifier.size(15.dp).scale(if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f, 1f), tint = look.faint)
    }
}
