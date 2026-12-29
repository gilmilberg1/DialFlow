package flow

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.speech.RecognizerIntent
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.layer.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import kotlin.math.*

/** Free space a page keeps at its end so that its last row can be scrolled out from under the bottom bar. */
val LocalBottom = staticCompositionLocalOf { 0.dp }

private val quick = CubicBezierEasing(.2f, 0f, 0f, 1f)

/** Every touchable thing answers with the same small, soft step back. */
@Composable
fun Modifier.gives(source: InteractionSource, depth: Float = .94f): Modifier {
    val down by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (down) depth else 1f, spring(dampingRatio = .6f, stiffness = 700f), label = "press")
    return graphicsLayer { scaleX = scale; scaleY = scale }
}

@Composable
fun Modifier.tappable(label: String? = null, enabled: Boolean = true, depth: Float = .94f, role: Role = Role.Button, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    return gives(source, depth).clickable(source, null, enabled, role = role, onClick = onClick)
        .then(if (label == null) Modifier else Modifier.semantics { contentDescription = label })
}

fun Modifier.soft(elevation: Dp, shape: Shape, look: Look) =
    shadow(elevation, shape, ambientColor = look.shadow.copy(alpha = .30f), spotColor = look.shadow.copy(alpha = .38f))

/** Search field of the concept. The microphone sits at the start and the magnifier at the end, as in its images. */
@Composable
fun SearchBar(query: String, modifier: Modifier = Modifier, focus: Boolean = false, change: (String) -> Unit) {
    val look = LocalLook.current
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val request = remember { FocusRequester() }
    LaunchedEffect(focus) { if (focus) runCatching { request.requestFocus() } }
    // The phone's own speech screen records and listens. DialFlow only receives the text and asks for no permission.
    val ask = remember { Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM) }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK)
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(change)
    }
    val hears = remember { ask.resolveActivity(context.packageManager) != null }
    val hint = stringResource(R.string.search)
    BasicTextField(query, change, modifier.fillMaxWidth().focusRequester(request).semantics { contentDescription = hint }, singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = look.ink), cursorBrush = SolidColor(look.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() })) { inner ->
        Row(Modifier.heightIn(min = 42.dp).background(look.field, CircleShape)
            .border(1.dp, look.edge.copy(alpha = if (look.dark) .6f else .7f), CircleShape).padding(horizontal = 5.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (hears) SmallAction(Glyphs.mic, stringResource(R.string.speak)) { runCatching { speech.launch(ask) } }
            else Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                if (query.isEmpty()) Text(hint, Modifier.clearAndSetSemantics {}, color = look.muted, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                inner()
            }
            if (query.isEmpty()) Icon(Glyphs.search, null, Modifier.padding(horizontal = 11.dp).size(19.dp), tint = look.faint)
            else SmallAction(Glyphs.close, stringResource(R.string.close_search)) { change("") }
        }
    }
}

@Composable
private fun SmallAction(icon: ImageVector, label: String, onClick: () -> Unit) =
    Box(Modifier.size(41.dp).tappable(label, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(19.dp), tint = LocalLook.current.faint)
    }

/** Title row under the search field. */
@Composable
fun TitleRow(title: String, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        trailing()
    }
}

/** Quiet text action, such as "edit" beside the title. The icon comes first, as in the concept. */
@Composable
fun TextAction(text: String, icon: ImageVector? = null, strong: Boolean = false, onClick: () -> Unit) {
    val look = LocalLook.current
    val tint = if (strong) look.accent else look.soft
    Row(Modifier.heightIn(min = 48.dp).tappable(onClick = onClick).padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Icon(icon, null, Modifier.size(18.dp), tint = tint)
        Text(text, color = tint, fontSize = 15.sp, fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
    }
}

/** Choice chip. The visual is 36 dp inside a 48 dp touch target. */
@Composable
fun Pill(selected: Boolean, text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val look = LocalLook.current
    val source = remember { MutableInteractionSource() }
    val fill by animateColorAsState(if (selected) look.tone(Action.Chat).pale else look.card, tween(180), label = "fill")
    val ink by animateColorAsState(if (selected) look.accent else look.soft, tween(180), label = "ink")
    Box(modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).gives(source)
        .selectable(selected, source, null, role = Role.Tab, onClick = onClick), contentAlignment = Alignment.Center, propagateMinConstraints = true) {
        Row(Modifier.padding(vertical = 6.dp).background(fill, CircleShape)
            .border(1.dp, if (selected) look.mint.copy(alpha = .7f) else look.line, CircleShape).padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Text(text, color = ink, style = MaterialTheme.typography.labelLarge, fontSize = 14.sp, maxLines = 1)
        }
    }
}

@Composable
fun MainButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val look = LocalLook.current
    Box(modifier.heightIn(min = 48.dp).tappable(onClick = onClick).soft(6.dp, CircleShape, look).background(look.accent, CircleShape)
        .padding(horizontal = 26.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.titleMedium)
    }
}

/** Floating frosted card for a person's details and actions. The page behind it is blurred where Android can do that. */
@Composable
fun Sheet(dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) = Dialog(dismiss, DialogProperties(usePlatformDefaultWidth = false)) {
    val look = LocalLook.current
    val view = LocalView.current
    val arrive = remember { Animatable(0f) }
    LaunchedEffect(Unit) { arrive.animateTo(1f, spring(dampingRatio = .8f, stiffness = 350f)) }
    SideEffect {
        (view.parent as? DialogWindowProvider)?.window?.run {
            setDimAmount(if (look.dark) .5f else .22f)
            setWindowAnimations(0)
            if (Build.VERSION.SDK_INT >= 31) {
                addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                attributes = attributes.apply { blurBehindRadius = (16 * view.resources.displayMetrics.density).toInt() }
            }
        }
    }
    val shape = RoundedCornerShape(26.dp)
    Column(Modifier.padding(horizontal = 28.dp, vertical = 24.dp).widthIn(max = 380.dp).fillMaxWidth().graphicsLayer {
        alpha = (arrive.value * 1.6f).coerceIn(0f, 1f)
        scaleX = .88f + .12f * arrive.value
        scaleY = scaleX
    }.soft(16.dp, shape, look).background(if (look.dark) SolidColor(look.card)
        else Brush.verticalGradient(look.tone(Action.Chat).tip.let { listOf(it, look.card, it) }), shape)
        .border(1.dp, look.edge, shape)) {
        CompositionLocalProvider(LocalContentColor provides look.ink) { content() }
    }
}

/** Curve of the bar in dp, measured on the concept: a wide arc that is highest in the middle, with a round notch. */
class Arc(val width: Float, val bottom: Float, val labels: Boolean) {
    val height = (if (labels) 114f else 94f) + bottom
    private val reach = minOf(width, 520f)
    /** Centers of the five nodes from the left edge. The middle one is raised into the notch. */
    val nodes = listOf(-.4f, -.226f, 0f, .226f, .4f).mapIndexed { i, part ->
        val x = width / 2 + part * reach
        Offset(x, if (i == 2) CREST else CREST + 23f + .62f * (edge(x) - TOP))
    }
    /** Top edge of the surface at [x], without the notch. */
    fun edge(x: Float) = TOP + 21f * ((x - width / 2) / (width / 2)).pow(2)
    /** Where the selection glow is while it travels: [at] counts nodes and may lie between two of them. */
    fun along(at: Float): Offset {
        val i = at.toInt().coerceIn(0, nodes.lastIndex - 1)
        return lerp(nodes[i], nodes[i + 1], at - i)
    }
    companion object {
        const val TOP = 30f
        const val CREST = 44f
        const val NOTCH = 38f
        const val BIG = 30f
        const val SMALL = 21.5f
    }

    fun surface(notch: Boolean, dp: Float) = Path().apply {
        val c = width / 2
        moveTo(0f, (edge(0f) + 13f) * dp)
        quadraticTo(0f, (edge(0f) + 1.5f) * dp, 11f * dp, (edge(11f)) * dp)
        val steps = 24
        val gate = c - NOTCH - 25f
        fun run(from: Float, to: Float) { for (i in 1..steps) (from + (to - from) * i / steps).let { lineTo(it * dp, edge(it) * dp) } }
        if (notch) {
            run(11f, gate)
            val lip = edge(gate)
            // Shoulders ease into a circle around the raised node.
            val turn = Math.toRadians(20.0)
            val sx = NOTCH * cos(turn).toFloat(); val sy = NOTCH * sin(turn).toFloat()
            cubicTo((gate + 17f) * dp, (lip - 1.2f) * dp, (c - sx - 5f) * dp, (CREST - 6f) * dp, (c - sx) * dp, (CREST + sy) * dp)
            arcTo(Rect(Offset(c * dp, CREST * dp), NOTCH * dp), 160f, -140f, false)
            cubicTo((c + sx + 5f) * dp, (CREST - 6f) * dp, (width - gate - 17f) * dp, (lip - 1.2f) * dp, (width - gate) * dp, lip * dp)
            run(width - gate, width - 11f)
        } else run(11f, width - 11f)
        quadraticTo(width * dp, (edge(0f) + 1.5f) * dp, width * dp, (edge(0f) + 13f) * dp)
        lineTo(width * dp, height * dp); lineTo(0f, height * dp); close()
    }
}

/** Soft shadow outside [path] only, so it never dirties a translucent surface. */
fun DrawScope.halo(path: Path, skin: Color, color: Color, blur: Dp, dy: Dp = 0.dp) {
    if (Build.VERSION.SDK_INT < 28) return
    clipPath(path, ClipOp.Difference) {
        drawIntoCanvas { canvas ->
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            paint.color = skin.toArgb()
            paint.setShadowLayer(blur.toPx(), 0f, dy.toPx(), color.toArgb())
            canvas.nativeCanvas.drawPath(path.asAndroidPath(), paint)
        }
    }
}

val canBlur = Build.VERSION.SDK_INT >= 31

/** Height of the bar including the system navigation area under it. */
@Composable
fun rememberArc(width: Dp): Arc {
    val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().value.coerceAtLeast(12f)
    val labels = LocalConfiguration.current.screenHeightDp >= 480
    return remember(width, inset, labels) { Arc(width.value, inset, labels) }
}

/**
 * Curved bar of the concept with five items, right to left in Hebrew: contacts, calls, favorites in the raised middle,
 * keypad, settings. [page] behind it is blurred through [content], the recorded layer of the screen above.
 */
@Composable
fun BottomBar(page: Page, arc: Arc, content: GraphicsLayer?, modifier: Modifier = Modifier, go: (Page) -> Unit) {
    val look = LocalLook.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    fun place(p: Page) = if (rtl) tabs.lastIndex - p.ordinal else p.ordinal
    val spot by animateFloatAsState(place(page).toFloat(), tween(240, easing = quick), label = "indicator")
    val frost = rememberGraphicsLayer()
    val density = LocalDensity.current
    Box(modifier.fillMaxWidth().height(arc.height.dp).drawWithCache {
        val dp = density.density
        val front = arc.surface(true, dp)
        val back = arc.surface(false, dp)
        if (canBlur) frost.renderEffect = BlurEffect(18f * dp, 18f * dp, TileMode.Clamp)
        val area = IntSize(size.width.roundToInt(), size.height.roundToInt())
        val rim = Stroke(1.2.dp.toPx())
        onDrawBehind {
            halo(back, look.bar, look.shadow.copy(alpha = if (look.dark) .5f else .13f), 16.dp, (-3).dp)
            if (content != null && canBlur) {
                frost.record(density, layoutDirection, area) { translate(0f, size.height - content.size.height) { drawLayer(content) } }
                clipPath(back) { drawLayer(frost) }
            }
            val solid = if (content != null && canBlur) .68f else .97f
            // Only the dip gets the darker slice. Two layers over the page would make the surface opaque.
            clipPath(front, ClipOp.Difference) { drawPath(back, look.behind.copy(alpha = if (canBlur) .62f else .97f)) }
            drawPath(back, look.edge.copy(alpha = .75f), style = rim)
            // The selection is light in the notch, or under one of the side nodes. It travels along the curve.
            val at = arc.along(spot)
            val near = 1f - (abs(spot - 2f)).coerceAtMost(1f)
            fun glow(strength: Float) {
                val r = (34f + 8f * near) * dp
                // Sits a little lower than the raised node, so the light gathers at the bottom of the dip.
                val c = at * dp + Offset(0f, 10f * near * dp)
                drawCircle(Brush.radialGradient(0f to look.mint.copy(alpha = strength), .66f to look.mint.copy(alpha = strength),
                    .84f to look.mint.copy(alpha = strength * .45f), 1f to look.mint.copy(alpha = 0f), center = c, radius = r), r, c)
            }
            // In the middle the light fills only the notch, it does not shine onto the page above.
            clipPath(back) { glow(.55f * near) }
            drawPath(front, look.bar.copy(alpha = solid))
            clipPath(front) { glow(.06f * near + .48f * (1f - near)) }
            drawPath(front, look.edge, style = rim)
        }
    }) {
        // Touches on the surface stay with the bar instead of reaching the list under it.
        Box(Modifier.matchParentSize().padding(top = (Arc.TOP + 14f).dp).pointerInput(Unit) {})
        val scale = minOf(density.fontScale, 1.15f)
        CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
            Layout({ tabs.forEach { p -> BarItem(p, p == page, arc.labels, go) } }, Modifier.fillMaxSize().selectableGroup()) { items, limits ->
                val dp = density.density
                val slot = ((arc.nodes[1].x - arc.nodes[0].x) * dp).roundToInt()
                val placed = items.map { it.measure(Constraints(minWidth = slot, maxWidth = slot, maxHeight = limits.maxHeight)) }
                layout(limits.maxWidth, limits.maxHeight) {
                    placed.forEachIndexed { i, item ->
                        val p = tabs[i]
                        val node = arc.nodes[place(p)]
                        val r = if (p == Page.Favorites) Arc.BIG else Arc.SMALL
                        item.place((node.x * dp - slot / 2f).roundToInt(), ((node.y - r) * dp).roundToInt())
                    }
                }
            }
        }
    }
}

@Composable
private fun BarItem(page: Page, on: Boolean, label: Boolean, go: (Page) -> Unit) {
    val look = LocalLook.current
    val source = remember { MutableInteractionSource() }
    val big = page == Page.Favorites
    val tint by animateColorAsState(if (on) look.star else look.faint, tween(220), label = "tab")
    val text by animateColorAsState(if (on) look.ink else look.soft, tween(220), label = "label")
    val name = stringResource(page.label)
    Column(Modifier.selectable(on, source, null, role = Role.Tab) { go(page) }
        .then(if (label) Modifier else Modifier.semantics { contentDescription = name }), horizontalAlignment = Alignment.CenterHorizontally) {
        val size = if (big) 2 * Arc.BIG else 2 * Arc.SMALL
        Box(Modifier.gives(source).size(size.dp).soft(if (big) 6.dp else 4.dp, CircleShape, look)
            .background(look.node, CircleShape).border(1.2.dp, look.edge, CircleShape), contentAlignment = Alignment.Center) {
            Icon(when (page) {
                Page.Contacts -> Glyphs.account
                Page.Calls -> Glyphs.clock
                Page.Favorites -> Glyphs.star
                Page.Keypad -> Glyphs.keys
                Page.Settings -> Glyphs.gear
            }, null, Modifier.size(when { big -> 35.dp; page == Page.Keypad -> 21.dp; else -> 24.dp }), tint = tint)
        }
        if (label) Text(name, Modifier.padding(top = if (big) 11.dp else 5.dp), color = text, fontSize = 12.sp, lineHeight = 15.sp,
            fontWeight = FontWeight.Normal, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)
    }
}
