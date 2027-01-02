package flow

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Controls of docs/design/settings. Small to large always runs from left to right, also on a right to left page,
 * as the images draw it.
 */
class Choice(val text: String, val icon: ImageVector? = null)

/** One of a few. The mint field slides to the chosen one. */
@Composable
fun Segments(label: String, items: List<Choice>, selected: Int, modifier: Modifier = Modifier, choose: (Int) -> Unit) {
    val look = LocalLook.current
    val page = LocalLayoutDirection.current
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(modifier.heightIn(min = 48.dp).selectableGroup().semantics { contentDescription = label }, contentAlignment = Alignment.CenterStart) {
            val step = (maxWidth - 6.dp) / items.size
            val at by animateFloatAsState(selected.toFloat(), spring(dampingRatio = .86f, stiffness = 520f), label = "choice")
            Box(Modifier.fillMaxWidth().height(30.dp).background(look.field, CircleShape))
            // Between two that are not chosen stands a hairline.
            for (i in 1 until items.size) Box(Modifier.offset(x = 3.dp + step * i).size(1.dp, 14.dp).graphicsLayer {
                alpha = (minOf(kotlin.math.abs(at - i), kotlin.math.abs(at - i + 1)) - .3f).coerceIn(0f, .7f) / .7f
            }.background(look.track))
            Box(Modifier.offset { IntOffset((3.dp.toPx() + step.toPx() * at).roundToInt(), 0) }.size(step, 25.dp)
                .soft(3.dp, CircleShape, look).background(if (look.dark) look.chosen else lerp(look.chosen, Color.White, .3f), CircleShape))
            Row(Modifier.padding(horizontal = 3.dp)) {
                items.forEachIndexed { i, item ->
                    val ink by animateColorAsState(if (i == selected) look.leafInk else look.soft, tween(180), label = "ink")
                    val source = remember { MutableInteractionSource() }
                    CompositionLocalProvider(LocalLayoutDirection provides page) {
                        Row(Modifier.width(step).height(48.dp).gives(source).selectable(i == selected, source, null, role = Role.RadioButton) { choose(i) },
                            Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                            item.icon?.let { Icon(it, null, Modifier.size(16.dp), tint = ink) }
                            Text(item.text, color = ink, fontSize = if (item.icon == null) 15.sp else 13.sp, maxLines = 1, softWrap = false,
                                fontWeight = if (i == selected) FontWeight.Medium else FontWeight.Normal)
                        }
                    }
                }
            }
        }
    }
}

/** Three stops. The thumb follows the finger, ticks at each stop it passes and settles on the nearest one. */
@Composable
fun Stops(label: String, items: List<String>, selected: Int, vibrate: Boolean, modifier: Modifier = Modifier, choose: (Int) -> Unit) {
    val look = LocalLook.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val last = items.lastIndex
    val at = remember { Animatable(selected.toFloat()) }
    var held by remember { mutableStateOf(false) }
    var near by remember { mutableIntStateOf(selected) }
    val pick by rememberUpdatedState(choose)
    val swell by animateFloatAsState(if (held) 1.22f else 1f, spring(dampingRatio = .6f, stiffness = 600f), label = "thumb")
    LaunchedEffect(selected, held) { if (!held) { near = selected; at.animateTo(selected.toFloat(), spring(dampingRatio = .8f, stiffness = 420f)) } }
    fun reach(value: Float) {
        val next = value.roundToInt().coerceIn(0, last)
        if (next == near) return
        near = next
        if (vibrate) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        pick(next)
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        val inset = with(LocalDensity.current) { 10.dp.toPx() }
        BoxWithConstraints(modifier.semantics(mergeDescendants = true) {
            contentDescription = label
            stateDescription = items[selected]
            progressBarRangeInfo = ProgressBarRangeInfo(selected.toFloat(), 0f..last.toFloat(), last - 1)
            setProgress { value -> pick(value.roundToInt().coerceIn(0, last)); true }
        }) {
            val step = (constraints.maxWidth - 2 * inset) / last
            Column(Modifier.keeps().pointerInput(step) { detectTapGestures { reach((it.x - inset) / step) } }
                .draggable(rememberDraggableState { delta ->
                    val to = (at.value + delta / step).coerceIn(0f, last.toFloat())
                    scope.launch { at.snapTo(to) }
                    reach(to)
                }, Orientation.Horizontal, onDragStarted = { held = true }, onDragStopped = { held = false })) {
                Canvas(Modifier.fillMaxWidth().height(30.dp)) {
                    val y = size.height / 2 + 3.dp.toPx()
                    val x = inset + step * at.value
                    drawLine(look.track, Offset(inset, y), Offset(size.width - inset, y), 3.4.dp.toPx(), StrokeCap.Round)
                    drawLine(look.leaf, Offset(inset, y), Offset(x, y), 3.6.dp.toPx(), StrokeCap.Round)
                    for (i in 0..last) drawCircle(if (i <= at.value + .01f) look.leaf else look.track, 4.dp.toPx(), Offset(inset + step * i, y))
                    val r = 8.6.dp.toPx() * swell
                    drawCircle(Brush.radialGradient(listOf(look.shadow.copy(alpha = .26f), Color.Transparent), Offset(x, y + 1.dp.toPx()), r * 1.75f), r * 1.75f, Offset(x, y + 1.dp.toPx()))
                    drawCircle(look.card, r + 2.dp.toPx(), Offset(x, y))
                    drawCircle(look.leaf, r, Offset(x, y))
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp).clearAndSetSemantics {}, Arrangement.SpaceBetween) {
                    items.forEachIndexed { i, text ->
                        val ink by animateColorAsState(if (i == near) look.ink else look.muted, tween(180), label = "stop")
                        Text(text, Modifier.weight(1f), color = ink, fontSize = 12.5.sp, lineHeight = 16.sp, maxLines = 1,
                            textAlign = when (i) { 0 -> TextAlign.Left; last -> TextAlign.Right; else -> TextAlign.Center })
                    }
                }
            }
        }
    }
}

/** On is to the right with green, off to the left, on both page directions, as drawn. */
@Composable
fun Toggle(on: Boolean) {
    val look = LocalLook.current
    val at by animateFloatAsState(if (on) 1f else 0f, tween(200, easing = FastOutSlowInEasing), label = "thumb")
    val fill by animateColorAsState(if (on) look.leaf else look.track, tween(200), label = "track")
    Canvas(Modifier.size(43.dp, 27.dp)) {
        val r = size.height / 2
        drawRoundRect(fill, cornerRadius = androidx.compose.ui.geometry.CornerRadius(r))
        val c = Offset(r + (size.width - 2 * r) * at, r)
        drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = .22f), Color.Transparent), c + Offset(0f, 1.dp.toPx()), r), r, c + Offset(0f, 1.dp.toPx()))
        drawCircle(Color.White, r - 2.2.dp.toPx(), c)
    }
}

/** The surface of a liquid that fills [size] up to [level], with waves of [high]. */
private fun sea(size: Size, level: Float, high: Float, phase: Float) = Path().apply {
    val y = size.height + high - (size.height + 2 * high) * level
    moveTo(0f, size.height); lineTo(0f, y + high * kotlin.math.sin(phase))
    for (i in 1..28) { val u = i / 28f; lineTo(size.width * u, y + high * (.75f * kotlin.math.sin(phase + u * 7f) + .25f * kotlin.math.sin(u * 15f - phase * 1.6f))) }
    lineTo(size.width, size.height); close()
}

/**
 * A button of glass. Green liquid rises in it as soon as there is something to do, and only then it can be pressed.
 * Once the work is [sealed] a deeper liquid follows, a check mark is written, and [after] goes on from there.
 */
@Composable
fun Pour(text: String, modifier: Modifier = Modifier, full: Boolean = true, sealed: Boolean = false, fill: Color = LocalLook.current.leaf, after: () -> Unit = {}, onClick: () -> Unit) {
    val look = LocalLook.current
    val level by animateFloatAsState(if (full) 1f else 0f, spring(.78f, 130f), label = "level")
    val seal = remember { Animatable(0f) }
    val swing = remember { Animatable(1f) }
    val then by rememberUpdatedState(after)
    LaunchedEffect(full, sealed) { swing.snapTo(0f); swing.animateTo(1f, tween(1200, easing = LinearOutSlowInEasing)) }
    LaunchedEffect(sealed) { if (sealed) { seal.animateTo(1f, tween(560, easing = FastOutSlowInEasing)); then() } else seal.snapTo(0f) }
    fun DrawScope.waves() = 5.dp.toPx() * (1f - swing.value) + 1.dp.toPx()
    val shape = RoundedCornerShape(26.dp)
    Box(modifier.heightIn(min = 52.dp).tappable(enabled = full && !sealed, depth = .97f, onClick = onClick)
        // The name belongs to the button. Its two drawn copies take turns in being transparent, and what is transparent is not read out.
        .semantics { this.text = androidx.compose.ui.text.AnnotatedString(text) }.soft(if (full) 5.dp else 1.dp, shape, look).clip(shape)
        .background(if (look.dark) look.field else Color.White).drawBehind {
            val phase = swing.value * 9f
            drawRect(look.chosen, alpha = .28f)
            if (level > .005f) drawPath(sea(size, level, waves(), phase), Brush.verticalGradient(listOf(lerp(fill, Color.White, .12f), fill)))
            if (seal.value > 0f) drawPath(sea(size, seal.value, waves(), phase + 2f), lerp(fill, Color.Black, .24f))
            // A few bubbles rise with the liquid and are gone with its waves.
            if (level > .2f) for (i in 0..4) {
                val a = (swing.value * 1.4f + i * .21f) % 1f
                drawCircle(Color.White, (1.3f + i % 3 * .6f).dp.toPx(), Offset(size.width * (.14f + .18f * i), size.height * (1f - a)), alpha = .55f * (1f - swing.value) * kotlin.math.sin(Math.PI.toFloat() * a))
            }
        }.border(1.dp, lerp(look.track, fill, level.coerceIn(0f, 1f)), shape), contentAlignment = Alignment.Center) {
        val words: @Composable (Color, Modifier) -> Unit = { color, m -> Text(text, m.graphicsLayer { alpha = (1f - seal.value * 3f).coerceIn(0f, 1f) }.padding(horizontal = 12.dp, vertical = 8.dp), color = color, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center) }
        words(look.muted, Modifier.clearAndSetSemantics {}.graphicsLayer { alpha = 1f - level.coerceIn(0f, 1f) })
        // The same words in white, seen only through the liquid.
        Box(Modifier.matchParentSize().clearAndSetSemantics {}.drawWithContent { clipPath(sea(size, level, waves(), swing.value * 9f)) { this@drawWithContent.drawContent() } }, contentAlignment = Alignment.Center) { words(Color.White, Modifier) }
        Canvas(Modifier.size(28.dp)) { checked(center, size.minDimension / 2, ((seal.value - .35f) / .6f).coerceIn(0f, 1f), Color.White) }
    }
}

/** Rectangular button of the sheets. */
@Composable
fun Block(text: String, modifier: Modifier = Modifier, fill: Color? = null, enabled: Boolean = true, onClick: () -> Unit) {
    val look = LocalLook.current
    val shape = RoundedCornerShape(12.dp)
    val shade by animateFloatAsState(if (enabled) 1f else .4f, label = "enabled")
    Box(modifier.heightIn(min = 48.dp).tappable(enabled = enabled, depth = .97f, onClick = onClick).graphicsLayer { alpha = shade }
        .then(if (fill == null) Modifier.border(1.dp, look.faint.copy(alpha = .75f), shape) else Modifier.background(fill, shape))
        .padding(horizontal = 14.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
        Text(text, color = if (fill == null) look.soft else Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    }
}

/** Single line field of the sheets. */
@Composable
fun Field(value: String, label: String, modifier: Modifier = Modifier, hint: String = "", icon: ImageVector? = null, lines: Int = 1, change: (String) -> Unit) {
    val look = LocalLook.current
    val shape = RoundedCornerShape(12.dp)
    BasicTextField(value, change, modifier.fillMaxWidth().semantics { contentDescription = label }, singleLine = lines == 1, maxLines = lines,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = look.ink, fontSize = 18.sp), cursorBrush = SolidColor(look.leaf)) { inner ->
        Row(Modifier.heightIn(min = 48.dp).background(if (look.dark) look.field else Color.White, shape).border(1.dp, look.track, shape)
            .padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            icon?.let { Icon(it, null, Modifier.size(19.dp), tint = look.faint) }
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) Text(hint, Modifier.clearAndSetSemantics {}, color = look.muted, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                inner()
            }
        }
    }
}

/** One row of a sheet's list. The chosen one lies on mint and carries a check mark. */
@Composable
fun Pick(text: String, selected: Boolean, leading: @Composable (Color) -> Unit, below: String? = null, onClick: () -> Unit) {
    val look = LocalLook.current
    val source = remember { MutableInteractionSource() }
    val fill by animateColorAsState(if (selected) look.chosen else look.chosen.copy(alpha = 0f), tween(180), label = "pick")
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).gives(source, .98f).background(fill, RoundedCornerShape(12.dp))
        .selectable(selected, source, null, role = Role.RadioButton, onClick = onClick).padding(horizontal = 14.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Box(Modifier.width(26.dp), contentAlignment = Alignment.Center) { leading(if (selected) look.leafInk else look.soft) }
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(text, color = if (selected) look.leafInk else look.ink, fontSize = 18.sp)
            if (below != null) Text(below, color = look.muted, fontSize = 14.sp, lineHeight = 18.sp)
        }
        if (selected) Icon(Glyphs.check, null, Modifier.size(20.dp), tint = look.leafInk)
    }
}

/** Sheet that rises from the bottom. The page behind it blurs where Android can do that. [content] gets the way out. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Tray(title: String, dismiss: () -> Unit, note: String? = null, centered: Boolean = false, content: @Composable ColumnScope.(leave: () -> Unit) -> Unit) {
    val look = LocalLook.current
    val veil = LocalVeil.current
    val scope = rememberCoroutineScope()
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val here = state.targetValue != SheetValue.Hidden
    DisposableEffect(here) {
        if (here) veil.intValue++
        onDispose { if (here) veil.intValue-- }
    }
    ModalBottomSheet(dismiss, sheetState = state, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), containerColor = look.card, contentColor = look.ink,
        tonalElevation = 0.dp, scrimColor = Color.Black.copy(alpha = if (look.dark) .5f else .16f),
        dragHandle = { Box(Modifier.padding(top = 9.dp, bottom = 12.dp).size(42.dp, 5.dp).background(look.track, CircleShape)) }) {
        Column(Modifier.padding(horizontal = 18.dp).padding(bottom = 18.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp).padding(bottom = 12.dp), if (centered) Arrangement.Center else Arrangement.Start, Alignment.CenterVertically) {
                Text(title, Modifier.semantics { heading() }, fontSize = 23.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold)
                if (note != null) Text(note, Modifier.weight(1f).padding(start = 10.dp), color = look.muted, fontSize = 14.sp, textAlign = TextAlign.End)
            }
            content { scope.launch { state.hide() }.invokeOnCompletion { dismiss() } }
        }
    }
}

/** The check mark of [Mark] and [Tag], drawn as far as [t] says. */
private fun DrawScope.checked(center: Offset, r: Float, t: Float, color: Color) {
    if (t <= 0f) return
    val a = Offset(center.x - r * .42f, center.y + r * .04f)
    val b = Offset(center.x - r * .10f, center.y + r * .34f)
    val c = Offset(center.x + r * .46f, center.y - r * .32f)
    val stroke = 1.7.dp.toPx()
    val first = (t / .35f).coerceAtMost(1f)
    drawLine(color, a, androidx.compose.ui.geometry.lerp(a, b, first), stroke, StrokeCap.Round)
    if (t > .35f) drawLine(color, b, androidx.compose.ui.geometry.lerp(b, c, (t - .35f) / .65f), stroke, StrokeCap.Round)
}

/** Chosen or not: a bubble of glass that fills with mint from its middle while the check mark is written. */
@Composable
fun Mark(on: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val look = LocalLook.current
    val t by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = .62f, stiffness = 420f), label = "mark")
    Canvas(modifier.size(24.dp).graphicsLayer { alpha = if (enabled) 1f else .5f }) {
        val r = size.minDimension / 2 - 1.dp.toPx()
        drawCircle(if (look.dark) look.field else Color.White, r)
        drawCircle(lerp(look.track, look.leaf, t.coerceIn(0f, 1f)), r, style = Stroke(1.2.dp.toPx()))
        if (t > .01f) drawCircle(if (look.dark) look.chosen else lerp(look.chosen, Color.White, .2f), (r - 2.dp.toPx()) * t.coerceAtMost(1.1f), alpha = t.coerceIn(0f, 1f))
        checked(center, r, t.coerceIn(0f, 1f), look.leafInk)
    }
}

/** A group a person may belong to: a small capsule. Mint spreads through it from the check mark. */
@Composable
fun Tag(text: String, on: Boolean, toggle: (Boolean) -> Unit) {
    val look = LocalLook.current
    val source = remember { MutableInteractionSource() }
    val t by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = .86f, stiffness = 240f), label = "tag")
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(Modifier.heightIn(min = 48.dp).gives(source).toggleable(on, source, null, role = Role.Checkbox, onValueChange = toggle), contentAlignment = Alignment.Center) {
        Row(Modifier.heightIn(min = 38.dp).soft(2.dp, CircleShape, look).clip(CircleShape).background(if (look.dark) look.field else Color.White).drawBehind {
            val from = Offset(if (rtl) size.width - 19.dp.toPx() else 19.dp.toPx(), size.height / 2)
            if (t > .01f) drawCircle(if (look.dark) look.chosen else lerp(look.chosen, Color.White, .3f), size.width * t.coerceAtLeast(0f), from, alpha = (t * 3).coerceIn(0f, 1f))
        }.border(1.dp, look.edge, CircleShape).padding(start = 10.dp, end = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Canvas(Modifier.size(18.dp)) {
                drawCircle(lerp(look.track, look.leafInk, t.coerceIn(0f, 1f)), size.minDimension / 2 - 1.dp.toPx(), style = Stroke(1.2.dp.toPx()))
                checked(center, size.minDimension / 2 - 1.dp.toPx(), t.coerceIn(0f, 1f), look.leafInk)
            }
            Text(text, color = lerp(look.ink, look.leafInk, t.coerceIn(0f, 1f)), fontSize = 15.sp, maxLines = 1)
        }
    }
}
