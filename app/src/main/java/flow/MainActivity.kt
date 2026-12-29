package flow

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.view.WindowCompat
import androidx.navigation.compose.*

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
                if (page == Page.Settings) PreferencesPanel(prefs, model.db) { model.arranging.value = true; go(Page.Favorites) }
                else ActionHost(model, prefs) { send -> People(model, page, prefs, send) }
            } }
        }
    }
}

enum class Page(val label: Int) {
    Favorites(R.string.favorites), Contacts(R.string.contacts), Keypad(R.string.keypad), Settings(R.string.settings)
}

val tabs = Page.entries.toList()

/** Lets a page move to another tab without knowing the navigation host. */
val LocalGo = staticCompositionLocalOf<(Page) -> Unit> { {} }

@Preview
@Composable
fun Shell(dark: Boolean = isSystemInDarkTheme(), body: @Composable (Page) -> Unit = {}) {
    FlowTheme(dark) {
        val nav = rememberNavController()
        val entry by nav.currentBackStackEntryAsState()
        val page = Page.valueOf(entry?.destination?.route ?: tabs.first().name)
        val go = remember(nav) { { target: Page ->
            nav.navigate(target.name) {
                popUpTo(tabs.first().name) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        } }
        val stage = rememberStage()
        SystemIcons(dark, stage)
        CompositionLocalProvider(LocalStage provides stage, LocalGo provides go) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().recede(stage)) {
                    Backdrop()
                    val density = LocalDensity.current
                    val typing = WindowInsets.ime.getBottom(density) > 0
                    val below = if (typing) WindowInsets.ime.asPaddingValues().calculateBottomPadding()
                        else BarHeight + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    NavHost(nav, tabs.first().name, Modifier.fillMaxSize().padding(bottom = below)
                        .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout)
                            .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
                        Page.entries.forEach { p -> composable(p.name) { body(p) } }
                    }
                    if (!typing) BottomBar(page, Modifier.align(Alignment.BottomCenter), go)
                }
                StageLayer(stage)
            }
        }
    }
}

@Composable
private fun SystemIcons(dark: Boolean, stage: Stage) {
    val light = dark || stage.session != null
    val view = LocalView.current
    val window = (LocalActivity.current ?: return).window
    SideEffect {
        WindowCompat.getInsetsController(window, view).run {
            isAppearanceLightStatusBars = !light
            isAppearanceLightNavigationBars = !light
        }
    }
}
