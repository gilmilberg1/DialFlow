package flow

import android.os.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.*
import androidx.core.view.WindowCompat
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.map
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.math.sign

/**
 * What is really started. The name MainActivity belongs to a door in the manifest, see [AppIcon], which is shut when another
 * icon was chosen. So everything inside the app goes to Home.
 */
class Home : MainActivity()

open class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) Handed.take(intent)
        val model by viewModels<Model>()
        setContent {
            LifecycleResumeEffect(model) {
                model.refresh()
                onPauseOrDispose { model.stop() }
            }
            val options by remember { this@MainActivity.options }.collectAsStateWithLifecycle(null)
            // Calls count as seen here once the calls page showed them. The phone's own mark belongs to its default dialer.
            val log = rememberLog(model.history)
            val scope = rememberCoroutineScope()
            val seen by remember { store.data.map { it[SEEN] ?: 0L } }.collectAsStateWithLifecycle(null)
            fun look() { scope.launch { store.edit { it[SEEN] = System.currentTimeMillis() } } }
            // What was missed before this could be counted is old news.
            LaunchedEffect(log.allowed, seen) { if (log.allowed && seen == 0L) look() }
            val missed = seen?.takeIf { it > 0 }?.let { since -> remember(log.each, since) { waiting(log.each, since) } } ?: 0
            options?.let { prefs -> Shell(wave = prefs.wave, missed = missed, dark = when (prefs.theme) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }) { page ->
                val go = LocalGo.current
                val here = LocalHere.current
                if (here) Handed.Lead(page, go)
                if (here && page != Page.Settings) FloatDoor(false)
                if (page == Page.Settings) PreferencesPanel(prefs, model) { model.arranging.value = true; go(Page.Favorites) }
                else CompositionLocalProvider(LocalLog provides log) {
                    if (here && page == Page.Calls && missed > 0) LaunchedEffect(log.each) { look() }
                    ActionHost(model, prefs) { send -> if (page == Page.Calls) Recents(model, send) else People(model, page, prefs, send) }
                }
            } }
            options?.let { CallReturn(when (it.theme) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }) }
        }
    }
    override fun onNewIntent(intent: android.content.Intent) { super.onNewIntent(intent); Handed.take(intent) }
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) AppIcon.settle(applicationContext)
    }
}

/** In the order of the bottom bar, from the start of the reading direction. Favorites is the raised middle and the first page. */
enum class Page(val label: Int) {
    Contacts(R.string.contacts), Calls(R.string.calls), Favorites(R.string.favorites), Keypad(R.string.keypad), Settings(R.string.settings)
}

val tabs = Page.entries.toList()

/** Lets a page move to another tab without knowing the navigation host. */
val LocalGo = staticCompositionLocalOf<(Page) -> Unit> { {} }

/** How many sheets lie over the page. The page behind them loses its focus softly. */
val LocalVeil = staticCompositionLocalOf<MutableIntState> { mutableIntStateOf(0) }

@Preview
@Composable
fun Shell(dark: Boolean = isSystemInDarkTheme(), missed: Int = 0, wave: Boolean = false, body: @Composable (Page) -> Unit = {}) {
    // Day and night dissolve into each other: the last picture of the old one fades over the new one.
    val whole = rememberGraphicsLayer()
    var shown by remember { mutableStateOf(dark) }
    var last by remember { mutableStateOf<ImageBitmap?>(null) }
    val old = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(dark) {
        if (dark == shown) return@LaunchedEffect
        // The picture is an extra. A phone that is slow to give one, or cannot, still changes its theme at once.
        val picture = CompletableDeferred<ImageBitmap?>()
        val taking = scope.launch { picture.complete(try { whole.toImageBitmap() } catch (_: RuntimeException) { null }) }
        last = withTimeoutOrNull(200) { picture.await() }
        taking.cancel()
        old.snapTo(1f)
        shown = dark
        old.animateTo(0f, tween(360))
        last = null
    }
    FlowTheme(shown) {
        var page by rememberSaveable { mutableStateOf(Page.Favorites) }
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        fun place(p: Page) = if (rtl) tabs.lastIndex - p.ordinal else p.ordinal
        val strip = remember(rtl) { Strip(place(page), tabs.lastIndex) }
        // The other screens are made one by one once the first one stands, so that a drag finds its neighbour finished.
        val ready = remember { mutableStateListOf(page) }
        LaunchedEffect(Unit) {
            delay(450)
            tabs.sortedBy { abs(it.ordinal - page.ordinal) }.forEach { if (it !in ready) { ready.add(it); delay(90) } }
        }
        val focus = LocalFocusManager.current
        val beside = { focus.clearFocus(); tabs.forEach { if (it !in ready) ready.add(it) } }
        val go = remember(strip) { { target: Page ->
            beside()
            page = target
            strip.glide(scope, place(target))
        } }
        fun drop(target: Int, flick: Float = 0f) {
            page = tabs[if (rtl) tabs.lastIndex - target else target]
            strip.glide(scope, target, flick)
        }
        val stage = rememberStage()
        val density = LocalDensity.current
        val behind = rememberGraphicsLayer()
        val veil = remember { mutableIntStateOf(0) }
        val far by animateFloatAsState(if (veil.intValue > 0) 1f else 0f, tween(260), label = "far")
        SystemIcons(light = shown)
        CompositionLocalProvider(LocalStage provides stage, LocalGo provides go, LocalVeil provides veil, LocalSigns provides rememberSigns(), LocalStrip provides strip) {
            // Back leads to the favorites, and the strip already leans that way while the finger is still deciding.
            PredictiveBackHandler(page != Page.Favorites) { leaning ->
                val from = strip.at
                try {
                    leaning.collect { beside(); strip.hold(); strip.pull(from + (place(Page.Favorites) - from).sign * .16f * it.progress) }
                    go(Page.Favorites)
                } catch (stop: CancellationException) { strip.glide(scope, place(page)); throw stop }
            }
            BoxWithConstraints(Modifier.fillMaxSize().drawWithContent {
                whole.record { this@drawWithContent.drawContent() }
                drawLayer(whole)
                last?.let { drawImage(it, alpha = old.value) }
            }.graphicsLayer {
                val blur = 3.5.dp.toPx() * far
                renderEffect = if (Build.VERSION.SDK_INT >= 31 && blur > .2f) BlurEffect(blur, blur, TileMode.Clamp) else null
            }) {
                val arc = rememberArc(maxWidth)
                val typing = WindowInsets.ime.getBottom(density) > 0
                val keyboard = if (typing) WindowInsets.ime.asPaddingValues().calculateBottomPadding() else 0.dp
                // The page is recorded once, so the bar can show a blurred copy of what scrolls under it.
                Box(Modifier.fillMaxSize().drawWithContent {
                    behind.record { this@drawWithContent.drawContent() }
                    drawLayer(behind)
                }.background(LocalLook.current.canvas)) {
                    CompositionLocalProvider(LocalBottom provides if (typing) 12.dp else (arc.height - 26f).dp) {
                        val sides = WindowInsets.systemGestures
                        val direction = LocalLayoutDirection.current
                        Box(Modifier.fillMaxSize().pointerInput(strip) {
                            slides(strip, { sides.getLeft(this, direction).toFloat()..(size.width - sides.getRight(this, direction)).toFloat() },
                                { stage.lifted || veil.intValue > 0 }, beside) { flick -> drop(strip.aim(flick), flick) }
                        }.padding(bottom = keyboard).windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout)
                            .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
                            for (p in tabs) if (p in ready) key(p) { Screen(strip, place(p), p == page) { body(p) } }
                        }
                    }
                }
                if (!typing) BottomBar(page, arc, behind, Modifier.align(Alignment.BottomCenter), missed, strip, beside, { drop(it) }, wave, go)
                StageLayer(stage)
            }
        }
    }
}

@Composable
private fun SystemIcons(light: Boolean) {
    val view = LocalView.current
    val window = (LocalActivity.current ?: return).window
    SideEffect {
        WindowCompat.getInsetsController(window, view).run {
            isAppearanceLightStatusBars = !light
            isAppearanceLightNavigationBars = !light
        }
    }
}
