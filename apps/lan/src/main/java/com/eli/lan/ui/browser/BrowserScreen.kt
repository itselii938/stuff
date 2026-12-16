package com.eli.lan.ui.browser

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.eli.lan.SearchEngine
import com.eli.lan.SettingsManager
import com.eli.lan.ui.BrowserWebView
import com.eli.lan.ui.JsDialogState
import com.eli.lan.ui.TabViewModel
import com.eli.lan.ui.home.StartPage

@Composable
fun BrowserScreen(
    tabViewModel: TabViewModel,
    settingsManager: SettingsManager,
    onOpenSettings: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenTabSwitcher: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val currentSearchEngine by settingsManager.searchEngineFlow.collectAsState(initial = SearchEngine.GOOGLE)

    val currentTab = tabViewModel.currentTab
    val selectedIndex = tabViewModel.selectedTabIndex.intValue
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    var hitTestResult by remember { mutableStateOf<WebView.HitTestResult?>(null) }

    // File Chooser Activity Launcher
    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
        tabViewModel.filePathCallback?.onReceiveValue(uris)
        tabViewModel.filePathCallback = null
    }

    // Capture tab thumbnail before opening tab switcher
    val openTabSwitcherWithCapture = {
        activity?.window?.let { tabViewModel.captureActiveTabThumbnail(it) }
        onOpenTabSwitcher()
    }

    // Handle Back Press
    BackHandler(enabled = currentTab != null) {
        val webView = currentTab?.let { tabViewModel.webViewPool.getWebView(it.id) }
        if (tabViewModel.isFindInPageActive.value) {
            tabViewModel.clearFindInPage()
        } else if (webView?.canGoBack() == true) {
            webView.goBack()
        } else if (tabViewModel.tabs.size > 1) {
            tabViewModel.closeTab(selectedIndex)
        } else if (currentTab?.url != "lan://home") {
            tabViewModel.loadUrl("lan://home")
        } else {
            activity?.finish()
        }
    }

    com.yilai.stuff.core.StuffGlassHost(
        modifier = Modifier.fillMaxSize(),
        overlay = {
            if (tabViewModel.isFindInPageActive.value) {
                Box(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
                    FindInPageBar(tabViewModel = tabViewModel)
                }
            } else if (currentTab == null || currentTab.url == "lan://home" || currentTab.url.isBlank()) {
                com.yilai.stuff.kit.StuffMiniAppHeader(
                    title = "Browser",
                    modifier = Modifier.align(Alignment.TopCenter),
                    actions = {
                        com.yilai.stuff.core.StuffGlassIconButton(
                            icon = Icons.Rounded.Settings,
                            contentDescription = "Browser settings",
                            onClick = onOpenSettings
                        )
                    }
                )
            }

            if (currentTab == null || (currentTab.url != "lan://home" && currentTab.url.isNotBlank())) {
                Box(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                    OmniboxBar(
                        tab = currentTab,
                        tabCount = tabViewModel.tabs.size,
                        searchEngine = currentSearchEngine,
                        tabViewModel = tabViewModel,
                        onNavigate = { url -> tabViewModel.loadUrl(url) },
                        onOpenTabSwitcher = openTabSwitcherWithCapture,
                        onOpenBookmarks = onOpenBookmarks,
                        onOpenHistory = onOpenHistory,
                        onOpenDownloads = onOpenDownloads,
                        onOpenSettings = onOpenSettings,
                        onSaveOffline = {
                            val webView = currentTab?.let { tabViewModel.webViewPool.getWebView(it.id) }
                            if (webView != null && currentTab != null) {
                                tabViewModel.archiveManager.savePageArchive(webView, currentTab.title) { file ->
                                    if (file != null) {
                                        Toast.makeText(context, "Page saved offline", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(context, "Failed to save page", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        },
                        onFindInPage = { tabViewModel.isFindInPageActive.value = true }
                    )
                }
            }
        }
    ) { sourceModifier ->
        Box(modifier = sourceModifier.fillMaxSize()) {
            if (currentTab != null) {
                if (currentTab.url == "lan://home" || currentTab.url.isBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = topInset + 56.dp)
                    ) {
                        StartPage(
                            tabViewModel = tabViewModel,
                            onNavigate = { url -> tabViewModel.loadUrl(url) },
                            onFocusSearch = {}
                        )
                    }
                } else {
                    BrowserWebView(
                        tab = currentTab,
                        tabIndex = selectedIndex,
                        tabViewModel = tabViewModel,
                        onShowFileChooser = { callback, params ->
                            tabViewModel.filePathCallback = callback
                            try {
                                val intent = params?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                                    type = "*/*"
                                }
                                fileChooserLauncher.launch(intent)
                                true
                            } catch (e: Exception) {
                                tabViewModel.filePathCallback = null
                                false
                            }
                        },
                        onOpenContextMenu = { result ->
                            hitTestResult = result
                        }
                    )
                }
            }
        }
    }

    // Fullscreen Video Overlay
    tabViewModel.fullscreenCustomView.value?.let { customView ->
        FullscreenVideoOverlay(
            customView = customView,
            onExit = { tabViewModel.exitFullscreen() }
        )
    }

    // Context Menu Bottom Sheet
    hitTestResult?.let { result ->
        ContextMenuSheet(
            hitResult = result,
            tabViewModel = tabViewModel,
            onDismiss = { hitTestResult = null }
        )
    }

    // Native JS Dialogs (Alert, Confirm, Prompt)
    tabViewModel.activeJsDialog.value?.let { dialog ->
        when (dialog) {
            is JsDialogState.Alert -> {
                AlertDialog(
                    onDismissRequest = dialog.onConfirm,
                    title = { Text("JavaScript Alert") },
                    text = { Text(dialog.message) },
                    confirmButton = {
                        TextButton(onClick = dialog.onConfirm) { Text("OK") }
                    }
                )
            }
            is JsDialogState.Confirm -> {
                AlertDialog(
                    onDismissRequest = dialog.onCancel,
                    title = { Text("JavaScript Confirm") },
                    text = { Text(dialog.message) },
                    confirmButton = {
                        TextButton(onClick = dialog.onConfirm) { Text("OK") }
                    },
                    dismissButton = {
                        TextButton(onClick = dialog.onCancel) { Text("Cancel") }
                    }
                )
            }
            is JsDialogState.Prompt -> {
                var input by remember { mutableStateOf(dialog.defaultValue) }
                AlertDialog(
                    onDismissRequest = dialog.onCancel,
                    title = { Text("JavaScript Prompt") },
                    text = {
                        Column {
                            Text(dialog.message)
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = input,
                                onValueChange = { input = it },
                                singleLine = true
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { dialog.onConfirm(input) }) { Text("OK") }
                    },
                    dismissButton = {
                        TextButton(onClick = dialog.onCancel) { Text("Cancel") }
                    }
                )
            }
        }
    }
}
