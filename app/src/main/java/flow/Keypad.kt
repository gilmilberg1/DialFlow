package flow

import android.content.ClipboardManager
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*

private val letters = listOf("", "", "ABC אבג", "DEF דהו", "GHI זחט", "JKL יכל", "MNO מנס", "PQRS עפצ", "TUV קרש", "WXYZ ת")
private val codes = buildMap<Char, Char> {
    letters.forEachIndexed { i, chars -> chars.filter(Char::isLetter).forEach { put(it, i.digitToChar()) } }
    "ךםןףץ".zip("כמנפצ").forEach { (end, normal) -> put(end, getValue(normal)) }
}
fun t9(name: String) = buildString { name.uppercase().forEach { ch -> codes[ch]?.let { append(it) } } }

@Composable
fun Keypad(people: List<Person>, open: (Person) -> Unit, stranger: (String) -> Unit = {}, history: History? = null, send: (Action, Person?, String?) -> Unit) {
    var digits by rememberSaveable { mutableStateOf("") }
    Handed.Number { digits = it }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val vibrate = LocalVibrate.current
    fun tick() { if (vibrate) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    // With the input it answers, so that nothing is said about a number before it was looked up.
    val answer by produceState("" to emptyList<Person>(), digits, people) {
        val input = digits
        value = "" to emptyList()
        if (input.isNotEmpty()) {
            delay(120)
            value = input to withContext(Dispatchers.Default) {
                people.filter { p -> input in t9(p.name) || p.lines.any { input in it.raw.filter { c -> c in "+*#" || c.isDigit() } } }
            }
        }
    }
    val matches = answer.second
    val mail = stringResource(R.string.voicemail)
    val unknown = answer.first == digits && matches.isEmpty() && digits.count(Char::isDigit) >= 7
    val look = LocalLook.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > maxHeight
        val short = maxHeight < 560.dp
        val key = if (short) 56.dp else 68.dp
        val results: @Composable (Modifier) -> Unit = { mod ->
            LazyColumn(mod.padding(horizontal = 12.dp)) {
                items(matches, key = { it.key }) { p -> Box(Modifier.animateItem()) { ListRow(p.name, open = { open(p) }, face = { Avatar(p) }, swipe = swipe(p.chats) { send(it, p, null) }) { travel ->
                    RoundCall(p.name, travel) { send(Action.Call, p, null) }
                } } }
                if (unknown) item("unknown") { Box(Modifier.animateItem().fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TextAction(stringResource(R.string.save_number), Glyphs.enrol) { stranger(digits) }
                } }
            }
        }
        val pad: @Composable (Modifier) -> Unit = { mod ->
            Column(mod.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = LocalBottom.current + 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (short) 6.dp else 10.dp)) {
                Row(Modifier.widthIn(max = 380.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextAction(stringResource(R.string.paste)) {
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        val text = clipboard?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                        if (text.matches(Regex("[+0-9*# ().-]+"))) digits = text.filter { it.isDigit() || it in "+*#" }.take(64)
                    }
                    Text("\u200e$digits", Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        style = MaterialTheme.typography.headlineMedium, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    val erase = stringResource(R.string.erase)
                    Box(Modifier.size(48.dp).gives(source).combinedClickable(source, null, role = Role.Button, onLongClickLabel = stringResource(R.string.erase_all),
                        onLongClick = { digits = "" }) { tick(); digits = digits.dropLast(1) }.semantics { contentDescription = erase }, contentAlignment = Alignment.Center) {
                        Icon(Glyphs.erase, null, Modifier.size(24.dp), tint = look.muted)
                    }
                }
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    "123456789*0#".chunked(3).forEach { row ->
                        Row(Modifier.widthIn(max = 330.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            row.forEach { c ->
                                val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                                Column(Modifier.size(key).firm().gives(source, .92f).soft(3.dp, CircleShape, look).background(look.card, CircleShape)
                                    .border(1.2.dp, look.edge, CircleShape).combinedClickable(source, null,
                                    onLongClickLabel = if (c == '1') mail else null,
                                    onLongClick = when (c) { '0' -> ({ if (digits.isEmpty()) digits = "+" }); '1' -> ({ send(Action.Call, null, VOICEMAIL) }); else -> null },
                                    onClick = { tick(); if (digits.length < 64) digits += c }),
                                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                    Text(c.toString(), style = MaterialTheme.typography.headlineSmall, lineHeight = 28.sp)
                                    if (c == '1') Icon(Glyphs.tape, null, Modifier.height(11.dp).requiredSize(15.dp), tint = look.muted)
                                    else Text(if (c == '0') "+" else letters.getOrNull(c.digitToIntOrNull() ?: -1).orEmpty(),
                                        color = look.muted, fontSize = 9.sp, lineHeight = 11.sp, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }
                // Without a number the button brings back the last one that was dialed. It never calls by itself.
                val again = digits.isEmpty() && history?.allowed() == true
                val ready = again || digits.any(Char::isDigit)
                val label = stringResource(R.string.call)
                val tone = look.tone(Action.Chat)
                Box(Modifier.size(key).firm().tappable(label, ready) {
                    if (!again) send(Action.Call, null, digits)
                    else scope.launch {
                        val last = try { history!!.load().firstOrNull { it.kind == Kind.Out }?.number } catch (_: RuntimeException) { null }
                        if (digits.isEmpty() && last != null) digits = last.filter { it.isDigit() || it in "+*#" }.take(64)
                    }
                }.soft(6.dp, CircleShape, look)
                    .background(Brush.verticalGradient(listOf(tone.top, tone.low)), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Glyphs.phone, null, Modifier.size(28.dp), tint = Color.White.copy(alpha = if (ready) 1f else .75f))
                }
            }
        }
        if (wide) Row { results(Modifier.weight(1f)); pad(Modifier.weight(1f)) }
        else Column {
            Spacer(Modifier.height(12.dp))
            TitleRow(stringResource(R.string.keypad))
            results(Modifier.weight(1f))
            pad(Modifier.fillMaxWidth().heightIn(max = this@BoxWithConstraints.maxHeight - 60.dp))
        }
    }
}
