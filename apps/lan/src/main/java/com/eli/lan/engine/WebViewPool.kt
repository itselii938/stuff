package com.eli.lan.engine

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.eli.lan.data.repository.TabSessionStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

class WebViewPool(
    private val context: Context,
    private val sessionStorage: TabSessionStorage
) {
    private val pool = ConcurrentHashMap<String, WebView>()
    private val lruList = mutableListOf<String>()
    private val scope = CoroutineScope(Dispatchers.Main)

    @Synchronized
    fun getOrCreateWebView(
        tabId: String,
        isIncognito: Boolean,
        maxTabsInMemory: Int = 5,
        onCreated: ((WebView) -> Unit)? = null
    ): WebView {
        val existing = pool[tabId]
        if (existing != null) {
            touchTab(tabId)
            return existing
        }

        // Check if eviction is needed
        if (maxTabsInMemory > 0 && pool.size >= maxTabsInMemory) {
            evictOldest(excludeTabId = tabId)
        }

        val newWebView = WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )

            // Configure Profile (Incognito vs Default)
            ProfileManager.configureProfile(this, isIncognito)

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                setSupportMultipleWindows(true)
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                allowFileAccess = false
                allowContentAccess = true
                mediaPlaybackRequiresUserGesture = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                useWideViewPort = true
                loadWithOverviewMode = true
            }
        }

        // Restore persisted state if available
        if (!isIncognito) {
            scope.launch {
                sessionStorage.restoreTabState(tabId, newWebView)
            }
        }

        pool[tabId] = newWebView
        touchTab(tabId)
        onCreated?.invoke(newWebView)
        return newWebView
    }

    fun getWebView(tabId: String): WebView? {
        return pool[tabId]
    }

    @Synchronized
    fun touchTab(tabId: String) {
        lruList.remove(tabId)
        lruList.add(tabId)
    }

    @Synchronized
    fun evictOldest(excludeTabId: String) {
        val candidate = lruList.firstOrNull { it != excludeTabId } ?: return
        val webView = pool.remove(candidate) ?: return
        lruList.remove(candidate)

        scope.launch(Dispatchers.Main) {
            val bundle = Bundle()
            val saved = webView.saveState(bundle) != null
            if (saved) {
                withContext(Dispatchers.IO) {
                    sessionStorage.saveTabStateBundle(candidate, bundle)
                }
            }
            webView.stopLoading()
            webView.onPause()
            webView.destroy()
        }
    }

    @Synchronized
    fun destroyWebView(tabId: String) {
        lruList.remove(tabId)
        val webView = pool.remove(tabId)
        webView?.let {
            it.stopLoading()
            it.onPause()
            it.destroy()
        }
        scope.launch(Dispatchers.IO) {
            sessionStorage.deleteTabState(tabId)
        }
    }

    @Synchronized
    fun destroyAll() {
        lruList.clear()
        pool.values.forEach {
            it.stopLoading()
            it.onPause()
            it.destroy()
        }
        pool.clear()
    }

    fun applySettings(
        webView: WebView,
        forceDarkMode: Boolean,
        desktopMode: Boolean,
        javascriptEnabled: Boolean
    ) {
        webView.settings.apply {
            this.javaScriptEnabled = javascriptEnabled

            // Dark Mode via Algorithmic Darkening
            if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                WebSettingsCompat.setAlgorithmicDarkeningAllowed(this, forceDarkMode)
            }

            // User Agent & Desktop Mode
            if (desktopMode) {
                userAgentString = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"
                useWideViewPort = true
                loadWithOverviewMode = true
            } else {
                userAgentString = null // Default mobile user agent
                useWideViewPort = true
                loadWithOverviewMode = true
            }
        }
    }
}
