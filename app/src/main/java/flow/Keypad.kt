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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
fun Keypad(people: List<Person>, open: (Person) -> Unit, call: (String) -> Unit) {
    var digits by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    val matches by produceState(emptyList<Person>(), digits, people) {
        val input = digits
        value = emptyList()
        if (input.isNotEmpty()) {
            delay(120)
            value = withContext(Dispatchers.Default) {
                people.filter { p -> input in t9(p.name) || p.lines.any { input in it.raw.filter { c -> c in "+*#" || c.isDigit() } } }
            }
        }
    }
    val look = LocalLook.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > maxHeight
        val short = maxHeight < 560.dp
        val key = if (short) 58.dp else 72.dp
        val results: @Composable (Modifier) -> Unit = { mod ->
            LazyColumn(mod.padding(horizontal = 16.dp)) {
                items(matches, key = { it.key }) { p ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(16.dp)).clickable { open(p) }.padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Portrait(p, Modifier.size(46.dp), ring = 1.6.dp)
                        Text(p.name, Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    }
                }
            }
        }
        val pad: @Composable (Modifier) -> Unit = { mod ->
            Column(mod.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 34.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (short) 6.dp else 10.dp)) {
                Row(Modifier.widthIn(max = 380.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton({
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        val text = clipboard?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                        if (text.matches(Regex("[+0-9*# ().-]+"))) digits = text.filter { it.isDigit() || it in "+*#" }.take(64)
                    }) { Text(stringResource(R.string.paste)) }
                    Text("\u200e$digits", Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        style = MaterialTheme.typography.headlineMedium, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    GlyphButton(Glyphs.erase, stringResource(R.string.erase)) { digits = digits.dropLast(1) }
                }
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    "123456789*0#".chunked(3).forEach { row ->
                        Row(Modifier.widthIn(max = 330.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            row.forEach { c ->
                                Column(Modifier.size(key).soft(3.dp, CircleShape, look).background(look.chip, CircleShape)
                                    .border(1.dp, look.barEdge, CircleShape).clip(CircleShape).combinedClickable(
                                    onLongClick = if (c == '0') ({ if (digits.isEmpty()) digits = "+" }) else null,
                                    onClick = { if (digits.length < 64) digits += c }),
                                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                    Text(c.toString(), style = MaterialTheme.typography.headlineSmall, lineHeight = 28.sp)
                                    Text(if (c == '0') "+" else letters.getOrNull(c.digitToIntOrNull() ?: -1).orEmpty(),
                                        color = look.muted, fontSize = 9.sp, lineHeight = 11.sp, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }
                val ready = digits.any(Char::isDigit)
                val label = stringResource(R.string.call)
                Box(Modifier.size(key).soft(6.dp, CircleShape, look).background(Gold.fill, CircleShape).clip(CircleShape)
                    .clickable(enabled = ready, role = Role.Button) { call(digits) }.semantics { contentDescription = label },
                    contentAlignment = Alignment.Center) {
                    Icon(Glyphs.phone, null, Modifier.size(28.dp), tint = Color.White.copy(alpha = if (ready) 1f else .6f))
                }
            }
        }
        if (wide) Row { results(Modifier.weight(1f)); pad(Modifier.weight(1f)) }
        else Column {
            Header { Title(stringResource(R.string.keypad)) }
            results(Modifier.weight(1f))
            pad(Modifier.fillMaxWidth().heightIn(max = this@BoxWithConstraints.maxHeight - 60.dp))
        }
    }
}
