package flow

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import kotlin.math.*
import kotlinx.coroutines.launch

/** The way out of whatever is being written. The back gesture, a touch beside the card and its closing sign all ask here first. */
@Stable
class Gate { var out: (() -> Unit)? by mutableStateOf(null) }

/** Parts of a page that has just opened come one after the other. */
@Composable
internal fun Modifier.arrives(place: Int): Modifier {
    val come = remember { Animatable(0f) }
    LaunchedEffect(Unit) { come.animateTo(1f, tween(340, 90 + place * 45, FastOutSlowInEasing)) }
    return graphicsLayer { alpha = come.value; translationY = 14.dp.toPx() * (1 - come.value) }
}

/** The outline of a field. It begins in the middle of the upper edge, so that light can run down both sides at once. */
private fun rim(size: Size, r: Float) = Path().apply {
    val w = size.width; val h = size.height
    moveTo(w / 2, 0f); lineTo(w - r, 0f)
    arcTo(Rect(w - 2 * r, 0f, w, 2 * r), -90f, 90f, false); lineTo(w, h - r)
    arcTo(Rect(w - 2 * r, h - 2 * r, w, h), 0f, 90f, false); lineTo(r, h)
    arcTo(Rect(0f, h - 2 * r, 2 * r, h), 90f, 90f, false); lineTo(0f, r)
    arcTo(Rect(0f, 0f, 2 * r, 2 * r), 180f, 90f, false); close()
}

/** Glass to write on. [lit] from 0 to 1 draws a green line around it and lets it glow, [flash] is the short gleam of something that has just come in. */
@Composable
internal fun Modifier.glassField(lit: () -> Float, flash: () -> Float, corner: Dp): Modifier {
    val look = LocalLook.current
    return soft(3.dp, RoundedCornerShape(corner), look).drawWithCache {
        val r = min(corner.toPx(), size.minDimension / 2)
        val path = rim(size, r)
        val measure = PathMeasure().apply { setPath(path, false) }
        val ground = if (look.dark) look.field else Color.White
        onDrawBehind {
            val t = lit().coerceIn(0f, 1f); val f = flash()
            for (i in 1..4) {
                val out = i * 1.5.dp.toPx()
                drawRoundRect(look.leaf, Offset(-out, -out), Size(size.width + 2 * out, size.height + 2 * out), androidx.compose.ui.geometry.CornerRadius(r + out), alpha = .055f * t + .07f * f)
            }
            drawPath(path, ground)
            if (f > 0f) drawPath(path, look.chosen, alpha = .55f * f)
            drawPath(path, look.track, style = Stroke(1.dp.toPx()))
            if (t > 0f) {
                val half = measure.length / 2 * t
                val line = Path()
                measure.getSegment(0f, half, line, true)
                measure.getSegment(measure.length - half, measure.length, line, true)
                drawPath(line, look.leaf, style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round))
            }
        }
    }
}

/** A ready text. Mint spreads through the chosen one. */
@Composable
private fun Ready(text: String, on: Boolean, modifier: Modifier, choose: () -> Unit) {
    val look = LocalLook.current
    val source = remember { MutableInteractionSource() }
    val t by animateFloatAsState(if (on) 1f else 0f, spring(.86f, 240f), label = "ready")
    Box(modifier.heightIn(min = 48.dp).padding(vertical = 3.dp).gives(source, .97f).selectable(on, source, null, role = Role.RadioButton, onClick = choose), contentAlignment = Alignment.Center) {
        val shape = RoundedCornerShape(20.dp)
        Text(text, Modifier.soft(2.dp, shape, look).clip(shape).background(if (look.dark) look.field else Color.White).drawBehind {
            if (t > .01f) drawCircle(if (look.dark) look.chosen else lerp(look.chosen, Color.White, .3f), size.width * t.coerceAtLeast(0f), alpha = (t * 2).coerceIn(0f, 1f))
        }.border(1.dp, look.edge, shape).padding(horizontal = 16.dp, vertical = 9.dp), color = lerp(look.ink, look.leafInk, t.coerceIn(0f, 1f)), fontSize = 15.sp, lineHeight = 20.sp)
    }
}

/** "To" before a name. A name in other letters stands apart from the Hebrew one that leads to it. */
internal fun toName(name: String) = if (name.firstOrNull()?.let { it in '\u05d0'..'\u05ea' } == true) name else "\u05be$name"

@Composable
internal fun messageTitle(name: String?) = if (name == null) stringResource(R.string.reply_default)
    else stringResource(R.string.reply_for, if (LocalConfiguration.current.locales[0].language in listOf("iw", "he")) toName(name) else name)

/** Save and cancel. Whoever leaves with something unsaved is asked right here, and the second touch means it. */
@Composable
internal fun Footer(full: Boolean, sealed: Boolean, asking: Boolean, modifier: Modifier = Modifier, words: String? = null, bad: Boolean = false, yes: Int = R.string.save, fill: Color = LocalLook.current.leaf,
                    settings: Boolean = false, after: () -> Unit, leave: () -> Unit, save: () -> Unit) {
    val look = LocalLook.current
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        // The words stay readable while their place closes.
        var last by remember { mutableStateOf("") }
        if (words != null) last = words
        AnimatedVisibility(words != null, enter = expandVertically(spring(.85f, 380f)) + fadeIn(tween(200, 60)), exit = shrinkVertically(spring(1f, 420f)) + fadeOut(tween(100))) {
            Column(Modifier.padding(bottom = if (settings) 2.dp else 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                AnimatedContent(last, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(100)) }, label = "words") {
                    Text(it, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, color = if (bad) look.danger else look.ink, fontSize = 15.5.sp, lineHeight = 21.sp, textAlign = TextAlign.Center)
                }
                val context = LocalContext.current
                if (settings) TextAction(stringResource(R.string.app_settings)) { context.launchSafe(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null))) }
            }
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
            Pour(stringResource(yes), Modifier.weight(1f).fillMaxHeight(), full, sealed, fill, after, save)
            val source = remember { MutableInteractionSource() }
            val words = stringResource(if (asking) R.string.leave_unsaved else R.string.cancel)
            Box(Modifier.weight(1f).fillMaxHeight().heightIn(min = 52.dp).gives(source, .97f).border(1.dp, look.track, RoundedCornerShape(26.dp))
                .clip(RoundedCornerShape(26.dp)).clickable(source, null, !sealed, role = Role.Button, onClick = leave).padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                AnimatedContent(words, transitionSpec = { (fadeIn(tween(200, 60)) + slideInVertically(tween(260)) { it / 2 }) togetherWith (fadeOut(tween(110)) + slideOutVertically(tween(200)) { -it / 2 }) }, label = "leave") {
                    Text(it, color = look.soft, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/**
 * What a caller is told when the call is declined with a message. [own] is the personal text, null when the default [inherit] stands.
 * Nothing is written before the save button. [paper] goes to the sheet of glass, for the way it comes from and returns to.
 */
@Composable
internal fun MessageEditor(own: String?, inherit: String, label: String, gate: Gate, modifier: Modifier = Modifier, paper: Modifier = Modifier, lead: (@Composable () -> Unit)? = null,
                           done: () -> Unit, write: suspend (String) -> Unit) {
    val look = LocalLook.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val before = remember { own.orEmpty() }
    var draft by rememberSaveable { mutableStateOf(before) }
    var busy by remember { mutableStateOf(false) }
    var sealed by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    val changed = draft.trim() != before.trim()
    val flash = remember { Animatable(0f) }
    fun put(text: String, pour: Boolean) {
        if (busy) return
        busy = true; asking = false; failed = false; focus.clearFocus()
        scope.launch {
            try { write(text); if (pour) sealed = true else done() }
            catch (_: java.io.IOException) { failed = true; busy = false }
        }
    }
    fun leave() { if (busy) return; if (changed && !asking) { asking = true; focus.clearFocus() } else done() }
    // A lambda, because references to a local function count as equal and the first one would stay, with what it knew then.
    val out by rememberUpdatedState({ leave() })
    DisposableEffect(gate) { val mine = { out() }; gate.out = mine; onDispose { if (gate.out === mine) gate.out = null } }
    Column(modifier.padding(horizontal = 18.dp)) {
        Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState())) {
            lead?.invoke()
            val source = remember { MutableInteractionSource() }
            val focused by source.collectIsFocusedAsState()
            val lit by animateFloatAsState(if (focused || asking) 1f else 0f, tween(520, easing = FastOutSlowInEasing), label = "lit")
            BasicTextField(draft, { if (it.length <= 300 && it != draft) { draft = it; asking = false } }, Modifier.padding(6.dp).fillMaxWidth().semantics { contentDescription = label }, enabled = !busy,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = look.ink, fontSize = 18.sp, lineHeight = 26.sp), cursorBrush = SolidColor(look.leaf), interactionSource = source) { inner ->
                Column(paper.fillMaxWidth().glassField({ lit }, { flash.value }, 22.dp).padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 10.dp)) {
                    Box(Modifier.fillMaxWidth().heightIn(min = 62.dp)) {
                        if (draft.isEmpty()) Text(inherit, Modifier.clearAndSetSemantics {}, color = look.muted, fontSize = 18.sp, lineHeight = 26.sp)
                        inner()
                    }
                    // Without a text of their own people hear the default, and the field says so.
                    AnimatedContent(draft.isEmpty(), Modifier.align(Alignment.End).padding(top = 4.dp), { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }, label = "count") { none ->
                        Text(if (none) stringResource(R.string.reply_inherited) else "\u2066${draft.length} / 300\u2069", color = look.muted, fontSize = 13.sp, lineHeight = 17.sp)
                    }
                }
            }
            Box(Modifier.arrives(1)) { Section(stringResource(R.string.reply_ready), 8.dp) }
            listOf(R.string.reply_1, R.string.reply_2, R.string.reply_3, R.string.reply_4).forEachIndexed { i, id ->
                val text = stringResource(id)
                Ready(text, draft == text, Modifier.padding(horizontal = 6.dp).arrives(i + 2)) {
                    if (busy) return@Ready
                    draft = text; asking = false
                    scope.launch { flash.snapTo(1f); flash.animateTo(0f, tween(700, easing = LinearOutSlowInEasing)) }
                }
            }
            AnimatedVisibility(own != null && !busy, Modifier.align(Alignment.CenterHorizontally), exit = fadeOut()) { TextAction(stringResource(R.string.reply_reset), Glyphs.again) { put("", false) } }
            Spacer(Modifier.height(10.dp))
        }
        Footer(changed && draft.isNotBlank(), sealed, asking, Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 18.dp),
            stringResource(if (failed) R.string.reply_failed else R.string.unsaved).takeIf { failed || asking }, failed, after = done, leave = { leave() }) { put(draft, true) }
    }
}

/** A person's message in their card. A text of their own lies on mint, the default one only shows through. */
@Composable
internal fun MessageRow(name: String, own: String?, inherit: String, paper: Modifier, open: () -> Unit) {
    val look = LocalLook.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val t by animateFloatAsState(if (own != null) 1f else 0f, tween(420), label = "own")
    val press by animateFloatAsState(if (pressed) 1f else 0f, label = "row")
    val shape = RoundedCornerShape(22.dp)
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).then(paper).gives(source, .985f).clip(shape).drawBehind {
        drawRect(look.pressed, alpha = press)
        drawRect(look.chosen, alpha = (if (look.dark) .45f else .36f) * t)
    }.clickable(source, null, role = Role.Button, onClick = open).padding(horizontal = 6.dp, vertical = 10.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).soft(2.dp, CircleShape, look).background(look.node, CircleShape).border(1.dp, look.edge, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Glyphs.bubble, null, Modifier.size(20.dp), tint = look.tone(Action.Sms).ink)
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
            Text(messageTitle(name), style = MaterialTheme.typography.bodyLarge)
            AnimatedContent(own ?: inherit, transitionSpec = { (fadeIn(tween(260, 80)) + slideInVertically(tween(300)) { it / 3 }) togetherWith fadeOut(tween(120)) }, label = "text") {
                Text(it, color = look.muted, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text(stringResource(if (own != null) R.string.reply_personal else R.string.reply_inherited), color = lerp(look.muted, look.leafInk, t), fontSize = 13.sp, lineHeight = 18.sp)
        }
        Icon(Glyphs.onward, null, Modifier.padding(end = 8.dp).size(15.dp).scale(if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f, 1f), tint = look.faint)
    }
}
