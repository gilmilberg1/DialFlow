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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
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
            Column(Modifier.pointerInput(step) { detectTapGestures { reach((it.x - inset) / step) } }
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
fun Field(value: String, label: String, modifier: Modifier = Modifier, hint: String = "", icon: ImageVector? = null, change: (String) -> Unit) {
    val look = LocalLook.current
    val shape = RoundedCornerShape(12.dp)
    BasicTextField(value, change, modifier.fillMaxWidth().semantics { contentDescription = label }, singleLine = true,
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
