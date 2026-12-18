package com.eli.lan

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.eli.lan.data.db.LanDatabase
import com.eli.lan.ui.*
import com.eli.lan.ui.browser.BrowserScreen
import com.eli.lan.ui.theme.LanTheme
import kotlinx.coroutines.launch

enum class Screen {
    BROWSER,
    SETTINGS,
    HISTORY,
    BOOKMARKS,
    DOWNLOADS,
    TAB_SWITCHER
}

open class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.yilai.stuff.core.profiles.StuffProfileContext.wrap(newBase, "lan"))
    }

    private var intentState = mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        intentState.value = intent
        enableEdgeToEdge()
        setContent {
            LanTheme {
                intentState.value?.let { MainContent(it) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intentState.value = intent
    }
}

@Composable
fun MainContent(intent: Intent) {
    val context = LocalContext.current
    val settingsManager = remember { SettingsManager(context) }

    val tabViewModel: TabViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return TabViewModel(
                    context.applicationContext as android.app.Application,
                    settingsManager
                ) as T
            }
        }
    )

    var currentScreen by remember { mutableStateOf(Screen.BROWSER) }

    // Handle initial intent URL
    LaunchedEffect(intent) {
        val data = intent.dataString
        val extra = intent.getStringExtra("url")
        val url = data ?: extra
        if (url != null) {
            tabViewModel.addNewTab(url)
            currentScreen = Screen.BROWSER
        }
    }

    when (currentScreen) {
        Screen.BROWSER -> {
            BrowserScreen(
                tabViewModel = tabViewModel,
                settingsManager = settingsManager,
                onOpenSettings = { currentScreen = Screen.SETTINGS },
                onOpenHistory = { currentScreen = Screen.HISTORY },
                onOpenBookmarks = { currentScreen = Screen.BOOKMARKS },
                onOpenDownloads = { currentScreen = Screen.DOWNLOADS },
                onOpenTabSwitcher = { currentScreen = Screen.TAB_SWITCHER }
            )
        }
        Screen.SETTINGS -> {
            BackHandler { currentScreen = Screen.BROWSER }
            SettingsScreen(
                settingsManager = settingsManager,
                onBack = { currentScreen = Screen.BROWSER },
                onClearData = {
                    val coroutineScope = kotlinx.coroutines.MainScope()
                    coroutineScope.launch {
                        settingsManager.clearAllPreferences()
                        LanDatabase.getDatabase(context).historyDao().clearAll()
                        android.webkit.CookieManager.getInstance().removeAllCookies(null)
                        android.webkit.WebView(context).clearCache(true)
                    }
                },
                onOpenArchive = { archive ->
                    tabViewModel.openSavedArchive(archive)
                    currentScreen = Screen.BROWSER
                }
            )
        }
        Screen.HISTORY -> {
            BackHandler { currentScreen = Screen.BROWSER }
            HistoryScreen(
                historyDao = LanDatabase.getDatabase(context).historyDao(),
                onBack = { currentScreen = Screen.BROWSER },
                onNavigateToUrl = { url ->
                    tabViewModel.loadUrl(url)
                    currentScreen = Screen.BROWSER
                }
            )
        }
        Screen.BOOKMARKS -> {
            BackHandler { currentScreen = Screen.BROWSER }
            BookmarksScreen(
                onBack = { currentScreen = Screen.BROWSER },
                onNavigateToUrl = { url ->
                    tabViewModel.loadUrl(url)
                    currentScreen = Screen.BROWSER
                }
            )
        }
        Screen.DOWNLOADS -> {
            BackHandler { currentScreen = Screen.BROWSER }
            DownloadsScreen(
                onBack = { currentScreen = Screen.BROWSER }
            )
        }
        Screen.TAB_SWITCHER -> {
            BackHandler { currentScreen = Screen.BROWSER }
            TabSwitcherScreen(
                tabViewModel = tabViewModel,
                onBack = { currentScreen = Screen.BROWSER }
            )
        }
    }
}
