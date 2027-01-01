package com.yilai.minios.sideload

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import com.yilai.stuff.core.StuffImmersionStore
import com.yilai.stuff.core.StuffLiveCapsule
import com.yilai.stuff.core.StuffLiveCapsuleStore
import com.yilai.stuff.core.StuffThemeRoot
import com.yilai.stuff.core.profiles.StuffProfileContext
import com.yilai.stuff.core.sideload.StuffSideloadSlots
import com.yilai.stuff.core.stuffImmerse
import com.yilai.stuff.kit.StuffMiniAppHeader
import java.io.File
import java.net.URLConnection

open class SideloadHostActivity : ComponentActivity() {
    private var activeWebView: WebView? = null

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(StuffProfileContext.wrap(newBase, null))
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appId = intent.getStringExtra(StuffSideloadSlots.EXTRA_APP_ID).orEmpty()
        val appName = intent.getStringExtra(StuffSideloadSlots.EXTRA_APP_NAME).orEmpty().ifBlank { "Sideloaded App" }
        val rootPath = intent.getStringExtra(StuffSideloadSlots.EXTRA_ROOT_DIR).orEmpty()
        val entry = intent.getStringExtra(StuffSideloadSlots.EXTRA_ENTRY).orEmpty().ifBlank { "index.html" }
        val caps = intent.getStringArrayListExtra(StuffSideloadSlots.EXTRA_CAPS)?.toSet().orEmpty()
        val rootDir = File(rootPath)
        val canonicalRoot = runCatching { rootDir.canonicalPath }.getOrDefault("")
        StuffImmersionStore.load(this)

        setContent {
            StuffThemeRoot {
                val background = MaterialTheme.colorScheme.background
                // A plain Column, not StuffMiniAppScreen: that one is a LazyColumn, and a WebView
                // inside a scrollable Compose parent drops its compositor tiles while the finger is
                // down (bands of the page go blank until the drag ends).
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(background)
                        .navigationBarsPadding()
                        .imePadding()
                ) {
                    StuffMiniAppHeader(
                        title = appName,
                        subtitle = "Sandboxed sideload",
                        onBack = { finish() }
                    )
                    AndroidView(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                setBackgroundColor(background.toArgb())
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = false
                                    allowFileAccess = false
                                    allowContentAccess = false
                                    @Suppress("DEPRECATION")
                                    allowFileAccessFromFileURLs = false
                                    @Suppress("DEPRECATION")
                                    allowUniversalAccessFromFileURLs = false
                                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                }
                                val bridge = StuffSideloadJsBridge(this@SideloadHostActivity, appId, appName, caps)
                                bridge.attachView(this)
                                activeWebView = this
                                addJavascriptInterface(bridge, StuffSideloadBootstrap.BRIDGE_NAME)
                                webViewClient = object : WebViewClient() {
                                    override fun shouldInterceptRequest(
                                        view: WebView,
                                        request: WebResourceRequest
                                    ): WebResourceResponse? {
                                        val uri = request.url
                                        if (uri.scheme != "https" || uri.host != "stuff.local") {
                                            return WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), "".byteInputStream())
                                        }
                                        val rel = uri.path?.trimStart('/').orEmpty().ifBlank { entry }
                                        if (canonicalRoot.isBlank()) {
                                            return WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), "".byteInputStream())
                                        }
                                        val file = File(rootDir, rel)
                                        val canonical = runCatching { file.canonicalPath }.getOrDefault("")
                                        if (!canonical.startsWith(canonicalRoot + File.separator) || !file.exists() || !file.isFile) {
                                            return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), "".byteInputStream())
                                        }
                                        val mime = guessMime(file.name)
                                        val headers = mapOf(
                                            "Content-Security-Policy" to "default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:;",
                                            "Cache-Control" to "no-store"
                                        )
                                        val stream = if (StuffSideloadBootstrap.servesHtml(mime)) {
                                            val html = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
                                                ?: return WebResourceResponse("text/plain", "utf-8", 500, "Unreadable", emptyMap(), "".byteInputStream())
                                            StuffSideloadBootstrap.inject(html).byteInputStream()
                                        } else {
                                            file.inputStream()
                                        }
                                        return WebResourceResponse(mime, "utf-8", 200, "OK", headers, stream)
                                    }
                                }
                                loadUrl("https://stuff.local/$entry")
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        activeWebView?.let { wv ->
            runCatching {
                wv.removeJavascriptInterface(StuffSideloadBootstrap.BRIDGE_NAME)
                wv.stopLoading()
                wv.destroy()
            }
        }
        activeWebView = null
        super.onDestroy()
    }

    private fun guessMime(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "html", "htm" -> "text/html"
            "js", "mjs" -> "application/javascript"
            "css" -> "text/css"
            "json" -> "application/json"
            "svg" -> "image/svg+xml"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                ?: URLConnection.guessContentTypeFromName(name)
                ?: "application/octet-stream"
        }
    }
}

private class StuffSideloadJsBridge(
    private val activity: ComponentActivity,
    private val appId: String,
    private val appName: String,
    private val capabilities: Set<String>
) {
    private var webView: WebView? = null
    private val prefs = activity.getSharedPreferences("sideload_kv_$appId", Context.MODE_PRIVATE)

    fun attachView(view: WebView) {
        webView = view
    }

    @JavascriptInterface
    fun getTheme(): String {
        if ("theme" !in capabilities) return "denied"
        val night = activity.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK
        return if (night == android.content.res.Configuration.UI_MODE_NIGHT_YES) "dark" else "light"
    }

    @JavascriptInterface
    fun haptic() {
        if ("haptics" !in capabilities) return
        activity.runOnUiThread {
            webView?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
    }

    @JavascriptInterface
    fun storageGet(key: String): String? {
        if ("storage" !in capabilities) return null
        return prefs.getString(key, null)
    }

    @JavascriptInterface
    fun storageSet(key: String, value: String): Boolean {
        if ("storage" !in capabilities) return false
        prefs.edit().putString(key, value).apply()
        return true
    }

    @JavascriptInterface
    fun copyText(text: String): Boolean {
        if ("clipboard" !in capabilities) return false
        val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        activity.runOnUiThread {
            runCatching { cm.setPrimaryClip(ClipData.newPlainText(appName, text)) }
        }
        return true
    }

    @JavascriptInterface
    fun immerse(text: String): String {
        if ("immersion" !in capabilities) return text
        return stuffImmerse(text)
    }

    @JavascriptInterface
    fun postCapsule(title: String, subtitle: String): Boolean {
        if ("capsule" !in capabilities) return false
        StuffLiveCapsuleStore.upsert(
            activity,
            StuffLiveCapsule(
                id = "sideload_$appId",
                appId = appId,
                title = title.take(60),
                subtitle = subtitle.take(90),
                priority = 10
            )
        )
        return true
    }
}
