package flow

import android.content.ClipboardManager
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.*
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
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > maxHeight
        val results: @Composable (Modifier) -> Unit = { mod ->
            LazyColumn(mod) {
                items(matches, key = { it.key }) { p ->
                    ListItem({ Text(p.name) }, Modifier.clickable { open(p) }, leadingContent = { Avatar(p, Modifier.size(48.dp)) })
                }
            }
        }
        val pad: @Composable (Modifier) -> Unit = { mod ->
            Column(mod.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton({
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        val text = clipboard?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                        if (text.matches(Regex("[+0-9*# ().-]+"))) digits = text.filter { it.isDigit() || it in "+*#" }.take(64)
                    }) { Text(stringResource(R.string.paste)) }
                    Text("\u200e$digits", Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        style = MaterialTheme.typography.headlineSmall, maxLines = 1)
                    IconButton({ digits = digits.dropLast(1) }) { Icon(Icons.Default.Close, stringResource(R.string.erase)) }
                }
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    "123456789*0#".chunked(3).forEach { row ->
                        Row(Modifier.widthIn(max = 360.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            row.forEach { c ->
                                Column(Modifier.width(84.dp).heightIn(min = 56.dp).clip(CircleShape).combinedClickable(
                                    onLongClick = if (c == '0') ({ if (digits.isEmpty()) digits = "+" }) else null,
                                    onClick = { if (digits.length < 64) digits += c }),
                                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                    Text(c.toString(), style = MaterialTheme.typography.headlineSmall)
                                    Text(if (c == '0') "+" else letters.getOrNull(c.digitToIntOrNull() ?: -1).orEmpty(),
                                        style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
                Button({ call(digits) }, enabled = digits.any(Char::isDigit), shape = CircleShape, modifier = Modifier.size(64.dp),
                    contentPadding = PaddingValues(0.dp)) { Icon(Icons.Default.Phone, stringResource(R.string.call)) }
            }
        }
        if (wide) Row { results(Modifier.weight(1f)); pad(Modifier.weight(1f)) }
        else Column { results(Modifier.weight(1f)); pad(Modifier.fillMaxWidth().heightIn(max = this@BoxWithConstraints.maxHeight)) }
    }
}
