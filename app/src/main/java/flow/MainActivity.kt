package flow

import android.os.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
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
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.*
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.*
import androidx.core.view.WindowCompat
import androidx.navigation.NavBackStackEntry
import androidx.navigation.compose.*
import kotlinx.coroutines.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val model by viewModels<Model>()
        setContent {
            LifecycleResumeEffect(model) {
                model.refresh()
                onPauseOrDispose { model.stop() }
            }
            val options by remember { this@MainActivity.options }.collectAsStateWithLifecycle(null)
            options?.let { prefs -> Shell(dark = when (prefs.theme) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }) { page ->
                val go = LocalGo.current
                if (page == Page.Settings) PreferencesPanel(prefs, model) { model.arranging.value = true; go(Page.Favorites) }
                else ActionHost(model, prefs) { send -> if (page == Page.Calls) Recents(model, send) else People(model, page, prefs, send) }
            } }
        }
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

private val glide = CubicBezierEasing(.2f, 0f, 0f, 1f)

@Preview
@Composable
fun Shell(dark: Boolean = isSystemInDarkTheme(), body: @Composable (Page) -> Unit = {}) {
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
        val nav = rememberNavController()
        val entry by nav.currentBackStackEntryAsState()
        val page = Page.valueOf(entry?.destination?.route ?: Page.Favorites.name)
        val go = remember(nav) { { target: Page ->
            nav.navigate(target.name) {
                popUpTo(Page.Favorites.name) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        } }
        val stage = rememberStage()
        val density = LocalDensity.current
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val behind = rememberGraphicsLayer()
        val veil = remember { mutableIntStateOf(0) }
        val far by animateFloatAsState(if (veil.intValue > 0) 1f else 0f, tween(260), label = "far")
        SystemIcons(light = shown)
        CompositionLocalProvider(LocalStage provides stage, LocalGo provides go, LocalVeil provides veil) {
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
                        // A page enters from the side its item has in the bar and pushes the old one a little further.
                        fun side(from: NavBackStackEntry, to: NavBackStackEntry): Int {
                            val forward = Page.valueOf(to.destination.route!!) > Page.valueOf(from.destination.route!!)
                            return if (forward != rtl) 1 else -1
                        }
                        NavHost(nav, Page.Favorites.name, Modifier.fillMaxSize().padding(bottom = keyboard)
                            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout)
                                .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
                            enterTransition = { slideInHorizontally(tween(320, easing = glide)) { it / 5 * side(initialState, targetState) } + fadeIn(tween(200, 50)) },
                            exitTransition = { slideOutHorizontally(tween(260, easing = glide)) { -it / 7 * side(initialState, targetState) } + fadeOut(tween(110)) }) {
                            Page.entries.forEach { p -> composable(p.name) { body(p) } }
                        }
                    }
                }
                if (!typing) BottomBar(page, arc, behind, Modifier.align(Alignment.BottomCenter), go)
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
