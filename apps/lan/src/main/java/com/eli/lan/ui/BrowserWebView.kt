package com.eli.lan.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.viewinterop.AndroidView
import com.eli.lan.engine.LanWebChromeClient
import com.eli.lan.engine.LanWebViewClient
import com.eli.lan.engine.download.BlobDownloadInterface
import com.eli.lan.models.TabModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
fun BrowserWebView(
    tab: TabModel,
    tabIndex: Int,
    tabViewModel: TabViewModel,
    onShowFileChooser: ((ValueCallback<Array<Uri>>?, WebChromeClient.FileChooserParams?) -> Boolean)? = null,
    onOpenContextMenu: ((WebView.HitTestResult) -> Unit)? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val settingsManager = tabViewModel.settingsManager

    val forceDarkMode by settingsManager.forceDarkModeFlow.collectAsState(initial = false)
    val adBlockEnabled by settingsManager.adBlockEnabledFlow.collectAsState(initial = true)
    val javascriptEnabled by settingsManager.javascriptEnabledFlow.collectAsState(initial = true)

    val webView = remember(tab.id) {
        tabViewModel.webViewPool.getOrCreateWebView(
            tabId = tab.id,
            isIncognito = tab.isIncognito,
            onCreated = { wv ->
                // Add Blob Download Interface
                wv.addJavascriptInterface(BlobDownloadInterface(context), "LanBlobBridge")

                // Download Listener
                wv.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                    if (url.startsWith("blob:")) {
                        val js = """
                            (function() {
                                var xhr = new XMLHttpRequest();
                                xhr.open('GET', '$url', true);
                                xhr.responseType = 'blob';
                                xhr.onload = function(e) {
                                    if (this.status === 200) {
                                        var blob = this.response;
                                        var reader = new FileReader();
                                        reader.readAsDataURL(blob);
                                        reader.onloadend = function() {
                                            window.LanBlobBridge.getBase64FromBlobData(reader.result, '$mimeType', null);
                                        };
                                    }
                                };
                                xhr.send();
                            })();
                        """.trimIndent()
                        wv.evaluateJavascript(js, null)
                    } else {
                        tabViewModel.downloadManager.startDownload(url, userAgent, contentDisposition, mimeType)
                    }
                }
            }
        ).apply {
            webChromeClient = LanWebChromeClient(
                onProgressUpdate = { progress ->
                    tabViewModel.updateTab(tabIndex) {
                        it.copy(
                            progress = progress,
                            isLoading = progress < 100
                        )
                    }
                },
                onTitleReceived = { title ->
                    tabViewModel.updateTab(tabIndex) { it.copy(title = title) }
                },
                onIconReceived = { icon ->
                    tabViewModel.updateTab(tabIndex) { it.copy(favicon = icon) }
                },
                onShowCustomViewCallback = { view, callback ->
                    tabViewModel.setFullscreenCustomView(view, callback)
                },
                onHideCustomViewCallback = {
                    tabViewModel.exitFullscreen()
                },
                onFileChooserCallback = onShowFileChooser,
                onNewTabRequested = { url ->
                    tabViewModel.addNewTab(url, tab.isIncognito)
                },
                onJsAlertRequested = { message, result ->
                    tabViewModel.activeJsDialog.value = JsDialogState.Alert(message) {
                        result.confirm()
                        tabViewModel.activeJsDialog.value = null
                    }
                    true
                },
                onJsConfirmRequested = { message, result ->
                    tabViewModel.activeJsDialog.value = JsDialogState.Confirm(
                        message = message,
                        onConfirm = {
                            result.confirm()
                            tabViewModel.activeJsDialog.value = null
                        },
                        onCancel = {
                            result.cancel()
                            tabViewModel.activeJsDialog.value = null
                        }
                    )
                    true
                },
                onJsPromptRequested = { message, defaultValue, result ->
                    tabViewModel.activeJsDialog.value = JsDialogState.Prompt(
                        message = message,
                        defaultValue = defaultValue,
                        onConfirm = { input ->
                            result.confirm(input)
                            tabViewModel.activeJsDialog.value = null
                        },
                        onCancel = {
                            result.cancel()
                            tabViewModel.activeJsDialog.value = null
                        }
                    )
                    true
                }
            )

            webViewClient = LanWebViewClient(
                context = context,
                adBlockEngine = tabViewModel.adBlockEngine,
                isAdBlockEnabled = { adBlockEnabled },
                onStateChanged = { canBack, canFwd, currentUrl, currentTitle ->
                    tabViewModel.updateTab(tabIndex) {
                        it.copy(
                            canGoBack = canBack,
                            canGoForward = canFwd,
                            url = currentUrl ?: it.url,
                            title = currentTitle ?: it.title
                        )
                    }
                },
                onPageStarted = { url ->
                    tabViewModel.updateTab(tabIndex) {
                        it.copy(
                            url = url ?: it.url,
                            isLoading = true,
                            progress = 10
                        )
                    }
                },
                onPageFinished = { url ->
                    tabViewModel.updateTab(tabIndex) {
                        it.copy(
                            url = url ?: it.url,
                            isLoading = false,
                            progress = 100
                        )
                    }
                },
                onAdBlocked = {
                    coroutineScope.launch {
                        settingsManager.incrementAdBlockCount(1L)
                    }
                },
                onErrorReceived = { isMainFrame, desc ->
                    if (isMainFrame) {
                        // Managed error
                    }
                },
                onSslErrorReceived = { handler, error ->
                    // Default safe behavior: cancel on SSL error
                    handler?.cancel()
                }
            )

            setOnLongClickListener {
                val hitResult = this.hitTestResult
                if (hitResult.type != WebView.HitTestResult.UNKNOWN_TYPE) {
                    onOpenContextMenu?.invoke(hitResult)
                    true
                } else {
                    false
                }
            }
        }
    }

    // Reactively update settings (Dark mode, JS, Desktop)
    LaunchedEffect(forceDarkMode, tab.isDesktopMode, javascriptEnabled) {
        tabViewModel.webViewPool.applySettings(
            webView = webView,
            forceDarkMode = forceDarkMode,
            desktopMode = tab.isDesktopMode,
            javascriptEnabled = javascriptEnabled
        )
    }

    // Trigger URL load if not yet loaded
    LaunchedEffect(tab.url) {
        if (tab.url.isNotBlank() && tab.url != "lan://home" && !tab.url.startsWith("lan://")) {
            webView.settings.allowFileAccess = tabViewModel.archiveManager.isArchiveUri(tab.url)
            if (webView.url != tab.url) {
                webView.loadUrl(tab.url)
            }
        }
    }

    AndroidView(
        factory = { webView },
        modifier = Modifier.fillMaxSize()
    )
}
