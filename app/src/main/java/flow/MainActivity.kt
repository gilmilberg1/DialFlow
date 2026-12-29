package flow

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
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
                if (page == Page.Settings) PreferencesPanel(prefs, model.db)
                else ActionHost(model, prefs) { send -> People(model, page, prefs, send) }
            } }
        }
    }
}

enum class Page(val label: Int) {
    Favorites(R.string.favorites), Contacts(R.string.contacts), Keypad(R.string.keypad), Settings(R.string.settings)
}

val tabs = Page.entries.take(3)

@Preview
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Shell(dark: Boolean = isSystemInDarkTheme(), body: @Composable (Page) -> Unit = {}) {
    val colors = if (dark) darkColorScheme(
        primary = Color(0xff81dbb4), secondaryContainer = Color(0xff204a3e),
        onSecondaryContainer = Color(0xffbdffe2), background = Color(0xff101613), surface = Color(0xff101613)
    ) else lightColorScheme(
        primary = Color(0xff00694e), secondaryContainer = Color(0xffcef4e3),
        onSecondaryContainer = Color(0xff004832), background = Color(0xfffffdf8), surface = Color(0xfffffdf8)
    )
    MaterialTheme(colorScheme = colors) {
        val nav = rememberNavController()
        val entry by nav.currentBackStackEntryAsState()
        val page = Page.valueOf(entry?.destination?.route ?: tabs.first().name)
        Scaffold(topBar = {
            TopAppBar(title = { Text(stringResource(page.label), style = MaterialTheme.typography.headlineMedium) },
                navigationIcon = {
                    if (page == Page.Settings) IconButton({ nav.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                }, actions = {
                    if (page != Page.Settings) IconButton({ nav.navigate(Page.Settings.name) { launchSingleTop = true } }) {
                        Icon(Icons.Default.Settings, stringResource(R.string.settings))
                    }
                })
        }, bottomBar = {
            if (page != Page.Settings) NavigationBar(containerColor = colors.surface) {
                tabs.forEachIndexed { i, tab ->
                    NavigationBarItem(page == tab, {
                        nav.navigate(tab.name) {
                            popUpTo(tabs.first().name) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }, { Icon(listOf(Icons.Default.Star, Icons.Default.Person, Icons.Default.Phone)[i], null) },
                        label = { Text(stringResource(tab.label)) })
                }
            }
        }) { padding ->
            NavHost(nav, tabs.first().name, Modifier.padding(padding).imePadding()) {
                Page.entries.forEach { p -> composable(p.name) { body(p) } }
            }
        }
    }
}
