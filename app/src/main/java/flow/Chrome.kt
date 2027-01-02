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
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import kotlin.math.*

/** Free space a page keeps at its end so that its last row can be scrolled out from under the bottom bar. */
val LocalBottom = staticCompositionLocalOf { 0.dp }

/** Every touchable thing answers with the same small, soft step back. */
@Composable
fun Modifier.gives(source: InteractionSource, depth: Float = .94f): Modifier {
    val down by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (down) depth else 1f, spring(dampingRatio = .6f, stiffness = 700f), label = "press")
    return graphicsLayer { scaleX = scale; scaleY = scale }
}

@Composable
fun Modifier.tappable(label: String? = null, enabled: Boolean = true, depth: Float = .94f, role: Role = Role.Button, hold: Pair<String, () -> Unit>? = null, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    return gives(source, depth).combinedClickable(source, null, enabled, role = role, onLongClickLabel = hold?.first, onLongClick = hold?.second, onClick = onClick)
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
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Sheet(dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
  // A dialog hears the back gesture before the keyboard does. Back closes the keyboard first, like everywhere on the phone.
  val typing = remember { mutableStateOf<(() -> Unit)?>(null) }
  // Keys that are typed in the card can hand the search field of the page behind it the focus, and the keyboard would rise
  // over the page as soon as the card is gone. Whoever closes a card sees the page.
  val behind = LocalFocusManager.current
  DisposableEffect(behind) { behind.clearFocus(); onDispose { behind.clearFocus() } }
  Dialog({ typing.value?.invoke() ?: dismiss() }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    val focus = LocalFocusManager.current
    val keys = WindowInsets.isImeVisible
    SideEffect { typing.value = if (keys) ({ focus.clearFocus() }) else null }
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
    val out by rememberUpdatedState(dismiss)
    // The window takes the whole screen and the card stands in what the keyboard leaves of it.
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { out() } }.safeDrawingPadding(), contentAlignment = Alignment.Center) {
    Column(Modifier.padding(horizontal = 28.dp, vertical = 10.dp).widthIn(max = 380.dp).fillMaxWidth().graphicsLayer {
        alpha = (arrive.value * 1.6f).coerceIn(0f, 1f)
        scaleX = .88f + .12f * arrive.value
        scaleY = scaleX
    }.soft(16.dp, shape, look).background(if (look.dark) SolidColor(look.card)
        else Brush.verticalGradient(look.tone(Action.Chat).tip.let { listOf(it, look.card, it) }), shape)
        .border(1.dp, look.edge, shape).pointerInput(Unit) { detectTapGestures {} }) {
        CompositionLocalProvider(LocalContentColor provides look.ink) { content() }
    }
    }
  }
}

/**
 * Curve of the bar in dp, measured on the concept: a wide arc that is highest in the middle, with a round dip.
 * The dip belongs to the selection, not to the middle. It can stand anywhere along the curve.
 */
class Arc(val width: Float, val bottom: Float, val labels: Boolean) {
    val height = (if (labels) 114f else 94f) + bottom
    private val reach = minOf(width, 520f)
    /** Centers of the five nodes from the left edge. The outer ones leave the dip room for its shoulder at the screen edge. */
    val nodes = listOf(-.365f, -.1825f, 0f, .1825f, .365f).map { width / 2 + it * reach }
    fun edge(x: Float) = TOP
    fun rest(x: Float) = 32f
    /** The dip at [at], which counts nodes and may lie between two of them. It is slightly shallower on its way. */
    fun dip(at: Float): Dip {
        val i = floor(at).toInt().coerceIn(0, nodes.lastIndex - 1)
        val x = nodes[i] + (nodes[i + 1] - nodes[i]) * (at - i)
        val between = (abs(at - at.roundToInt()) * 2).coerceIn(0f, 1f)
        val depth = 1f - SHALLOW * between * between * (3 - 2 * between)
        return Dip(x, edge(x) + RIDE - (1f - depth) * NOTCH, depth)
    }
    class Dip(val x: Float, val y: Float, val depth: Float)

    companion object {
        const val TOP = 30f
        const val RIDE = 5f
        const val NOTCH = 38f
        const val BIG = 30f
        const val SMALL = 21.5f
        const val SHALLOW = .12f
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

/** Both surfaces follow the continuous physical page position, including interrupted swipes. */
@Composable
fun BottomBar(page: Page, arc: Arc, content: GraphicsLayer?, modifier: Modifier = Modifier, missed: Int = 0, strip: Strip? = null, begin: () -> Unit = {},
              drop: (Int) -> Unit = {}, wave: Boolean = false, go: (Page) -> Unit) {
    val look = LocalLook.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    fun place(p: Page) = if (rtl) tabs.lastIndex - p.ordinal else p.ordinal
    val own = animateFloatAsState(place(page).toFloat(), liquid, label = "dip")
    fun spot() = strip?.at ?: own.value
    val style = animateFloatAsState(if (wave) 1f else 0f, tween(300), label = "navigation")
    val pearl = ImageBitmap.imageResource(R.drawable.nav_pearl)
    val dropArt = ImageBitmap.imageResource(R.drawable.nav_drop)
    val crest = ImageBitmap.imageResource(R.drawable.nav_wave)
    val frost = rememberGraphicsLayer()
    val density = LocalDensity.current
    val taken = if (strip == null) Modifier else Modifier.pointerInput(strip, arc) {
        leads(strip, { x -> ((x / density.density - arc.nodes[0]) / (arc.nodes[1] - arc.nodes[0])).coerceIn(0f, tabs.lastIndex.toFloat()) }, begin, drop)
    }
    Box(modifier.fillMaxWidth().height(arc.height.dp).then(taken).drawWithCache {
        val dp = density.density
        if (canBlur) frost.renderEffect = BlurEffect(18f * dp, 18f * dp, TileMode.Clamp)
        val area = IntSize(size.width.roundToInt(), size.height.roundToInt())
        val art = NavigationArt(pearl, dropArt, crest, size.width, arc, look)
        onDrawBehind {
            val dip = arc.dip(spot().coerceIn(-.04f, tabs.lastIndex + .04f))
            val blur = content != null && canBlur && style.value < 1f
            if (blur) frost.record(density, layoutDirection, area) {
                translate(0f, size.height - content!!.size.height) { drawLayer(content) }
            }
            with(art) { paintBar(dip, style.value) { if (blur) drawLayer(frost) } }
        }
    }) {
        // Touches on the surface stay with the bar instead of reaching the list under it.
        Box(Modifier.matchParentSize().padding(top = (Arc.TOP + 14f).dp).pointerInput(Unit) {})
        val scale = minOf(density.fontScale, 1.15f)
        CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
            Layout({
                tabs.forEach { p -> BarItem(p, p == page, { abs(spot() - place(p)) }, arc.rest(arc.nodes[place(p)]), arc.labels, if (p == Page.Calls) missed else 0, go) }
                Lens(::spot, ::place)
            }, Modifier.fillMaxSize().selectableGroup()) { items, limits ->
                val dp = density.density
                val slot = ((arc.nodes[1] - arc.nodes[0]) * dp).roundToInt()
                val tops = tabs.map { (8f * dp).roundToInt() }
                val placed = items.dropLast(1).mapIndexed { i, item -> item.measure(Constraints.fixed(slot, (limits.maxHeight - tops[i]).coerceAtLeast(0))) }
                val lens = items.last().measure(Constraints())
                layout(limits.maxWidth, limits.maxHeight) {
                    placed.forEachIndexed { i, item -> item.place((arc.nodes[place(tabs[i])] * dp - slot / 2f).roundToInt(), tops[i]) }
                    val dip = arc.dip(spot().coerceIn(-.04f, tabs.lastIndex + .04f))
                    lens.placeWithLayer((dip.x * dp - lens.width / 2f).roundToInt(), (dip.y * dp - lens.height / 2f).roundToInt())
                }
            }
        }
    }
}

private fun Page.icon() = when (this) {
    Page.Contacts -> Glyphs.account
    Page.Calls -> Glyphs.clock
    Page.Favorites -> Glyphs.star
    Page.Keypad -> Glyphs.keys
    Page.Settings -> Glyphs.gear
}
/** Side of the icon in the large circle, in dp. In a small one it is proportionally smaller. */
private val Page.glyph get() = when (this) { Page.Favorites -> 35f; Page.Keypad -> 29f; else -> 33f }
private fun soften(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

/** The large circle in the dip. It works like a lens: whatever it passes shows in it, large and green. */
@Composable
private fun Lens(spot: () -> Float, place: (Page) -> Int) {
    val look = LocalLook.current
    val icons = tabs.associateWith { rememberVectorPainter(it.icon()) }
    Box(Modifier.testTag("lens").size((2 * Arc.BIG).dp).clip(CircleShape)
        .drawBehind {
            for ((page, icon) in icons) {
                val off = place(page) - spot()
                val shown = 1f - soften((abs(off) - .12f) / .45f)
                if (shown < .01f) continue
                val side = page.glyph * density * (1f - .22f * abs(off))
                translate((size.width - side) / 2 + off * 34f * density, (size.height - side) / 2) {
                    with(icon) { draw(Size(side, side), shown, ColorFilter.tint(look.accent)) }
                }
            }
        })
}

/** One item: a small grey circle resting [rest] dp under the surface and a label. [far] is the dip's distance in items. */
@Composable
private fun BarItem(page: Page, on: Boolean, far: () -> Float, rest: Float, label: Boolean, missed: Int, go: (Page) -> Unit) {
    val look = LocalLook.current
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val press by animateFloatAsState(if (down) 1f else 0f, tween(140), label = "shade")
    val name = stringResource(page.label)
    val icon = rememberVectorPainter(page.icon())
    fun back() = soften((far() - .28f) / .6f)
    val waiting = if (missed > 0) pluralStringResource(R.plurals.missed_calls, missed, missed) else null
    // The mark drops in with a small spring and leaves the same way, still showing its last number.
    val drop by animateFloatAsState(if (missed > 0) 1f else 0f, if (missed > 0) spring(dampingRatio = .5f, stiffness = 380f) else tween(220), label = "mark")
    val last = remember { intArrayOf(missed) }
    if (missed > 0) last[0] = missed
    val marked = missed > 0 || drop > .01f
    Layout({
        Box(Modifier.graphicsLayer {
            val b = back()
            alpha = b
            scaleX = .62f + .38f * b
            scaleY = scaleX
        }.testTag("node-${page.name}").gives(source).size((2 * Arc.SMALL).dp)
            .drawBehind {
                val side = page.glyph * density * Arc.SMALL / Arc.BIG
                translate((size.width - side) / 2, (size.height - side) / 2) { with(icon) { draw(Size(side, side), colorFilter = ColorFilter.tint(look.soft)) } }
                if (press > .01f) drawCircle(Color.Black, alpha = .05f * press)
            })
        if (label) BasicText(name, style = LocalTextStyle.current.merge(TextStyle(fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Normal)),
            maxLines = 1, softWrap = false, overflow = TextOverflow.Visible, color = { lerp(look.ink, look.soft, soften(far())) })
        // Missed calls that nobody has looked at. The mark melts into the lens together with its circle.
        if (marked) Box(Modifier.graphicsLayer { alpha = back() * drop.coerceIn(0f, 1f); scaleX = (.5f + .5f * back()) * (.3f + .7f * drop); scaleY = scaleX }.clearAndSetSemantics { testTag = "missed" }
            .defaultMinSize(17.dp, 17.dp).background(look.missed, CircleShape).border(1.2.dp, look.edge, CircleShape).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
            Text(last[0].let { if (it > 9) "9\u207a" else "$it" }, color = if (look.dark) look.canvas else Color.White, fontSize = 10.sp, lineHeight = 12.sp, maxLines = 1, softWrap = false)
        }
    }, Modifier.selectable(on, source, null, role = Role.Tab) { go(page) }.then(if (waiting == null) Modifier else Modifier.semantics { stateDescription = waiting })
        .then(if (label) Modifier else Modifier.semantics { contentDescription = name })) { parts, limits ->
        val placed = parts.map { it.measure(Constraints()) }
        layout(limits.maxWidth, limits.maxHeight) {
            val up = 1f - soften(far())
            fun mix(a: Float, b: Float) = (a + (b - a) * up).dp.roundToPx()
            placed[0].place((limits.maxWidth - placed[0].width) / 2, mix(rest + 22f, rest + 14f) - placed[0].height / 2)
            if (marked) placed.last().let { it.placeRelative(limits.maxWidth / 2 + 7.dp.roundToPx(), mix(rest + 22f, rest + 14f) - Arc.SMALL.dp.roundToPx() - 3.dp.roundToPx()) }
            if (label) placed[1].let { it.place((limits.maxWidth - it.width) / 2, 72.dp.roundToPx()) }
        }
    }
}
