package com.blooket.td2.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.blooket.td2.bridge.BlooketJsBridge
import com.blooket.td2.bridge.JsScripts

object BlooketUrls {
    const val LOGIN_URL = "https://id.blooket.com/login"
    const val TARGET_SET_URL = "https://dashboard.blooket.com/set/673fa4d838aa224990209ef7"
    const val TARGET_SOLO_URL = "https://play.blooket.com/solo?id=673fa4d838aa224990209ef7"
    const val DASHBOARD_HOST = "dashboard.blooket.com"

    // Chrome Mobile User Agent without 'wv' or 'Version/4.0' so Google Sign-in and WebGL are never blocked
    const val CHROME_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BlooketWebView(
    initialUrl: String,
    bridge: BlooketJsBridge,
    onUrlChanged: (String) -> Unit,
    onWebViewCreated: (WebView) -> Unit,
    modifier: Modifier = Modifier
) {
    WebView.setWebContentsDebuggingEnabled(true)
    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                // Enforce hardware acceleration on the WebView for Phaser 3 WebGL rendering
                setLayerType(View.LAYER_TYPE_HARDWARE, null)
                setBackgroundColor(android.graphics.Color.parseColor("#0b0e14"))

                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    @Suppress("DEPRECATION")
                    databaseEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                    useWideViewPort = true
                    loadWithOverviewMode = true
                    layoutAlgorithm = WebSettings.LayoutAlgorithm.NORMAL
                    cacheMode = WebSettings.LOAD_DEFAULT
                    userAgentString = BlooketUrls.CHROME_USER_AGENT

                    // Allow mixed content so CDN assets/textures/audio never get blocked
                    mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                    allowFileAccess = true
                    allowContentAccess = true
                    loadsImagesAutomatically = true
                    blockNetworkImage = false
                    blockNetworkLoads = false

                    // SINGLE WINDOW MODE: Disabling multiple windows forces all links and window.open
                    // calls to load in the current hardware-accelerated WebView via shouldOverrideUrlLoading.
                    // This prevents blank popup dialogs, broken transport attachments, and white/black screen freezes.
                    setSupportMultipleWindows(false)
                    javaScriptCanOpenWindowsAutomatically = true

                    // Disable zoom controls for clean game canvas layout
                    displayZoomControls = false
                    builtInZoomControls = false
                    setSupportZoom(false)
                }

                val cookieManager = CookieManager.getInstance()
                cookieManager.setAcceptCookie(true)
                cookieManager.setAcceptThirdPartyCookies(this, true)
                cookieManager.flush()

                addJavascriptInterface(bridge, "AndroidBridge")

                webViewClient = object : WebViewClient() {
                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                        super.onPageStarted(view, url, favicon)
                        android.util.Log.d("TD2_WEB", "onPageStarted: $url")
                        url?.let { onUrlChanged(it) }
                        CookieManager.getInstance().flush()

                        // Inject window.open polyfill as early as possible so early scripts don't fail
                        view?.evaluateJavascript(JsScripts.EARLY_SHIM_JS, null)
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        android.util.Log.d("TD2_WEB", "onPageFinished: $url")
                        url?.let { onUrlChanged(it) }
                        CookieManager.getInstance().flush()

                        // Inject state poller and game detection
                        view?.evaluateJavascript(JsScripts.EARLY_SHIM_JS, null)
                        view?.evaluateJavascript(JsScripts.STATE_POLLER_JS, null)

                        // If user just logged in and landed on general dashboard, auto-navigate to target set
                        if (url != null && (url == "https://dashboard.blooket.com" || url == "https://dashboard.blooket.com/" || url == "https://dashboard.blooket.com/my-sets" || url == "https://dashboard.blooket.com/dashboard")) {
                            view?.loadUrl(BlooketUrls.TARGET_SET_URL)
                        }
                    }

                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val url = request?.url?.toString() ?: return false
                        val isForMain = request.isForMainFrame
                        android.util.Log.d("TD2_WEB", "shouldOverrideUrlLoading: $url (mainFrame=$isForMain)")

                        if (!isForMain) {
                            return false // Allow iframes, captchas, audio, etc. to load internally
                        }

                        if (!url.startsWith("http://") && !url.startsWith("https://")) {
                            return true // Ignore custom schemes
                        }

                        onUrlChanged(url)
                        return false // Let Chromium handle URL navigation inside the same WebView
                    }

                    override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                        super.onReceivedError(view, request, error)
                        if (request?.isForMainFrame == true) {
                            android.util.Log.e("TD2_WEB", "MainFrame Error: ${error?.description} (${error?.errorCode}) on ${request.url}")
                        }
                    }

                    override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, errorResponse: WebResourceResponse?) {
                        super.onReceivedHttpError(view, request, errorResponse)
                        if (request?.isForMainFrame == true) {
                            android.util.Log.e("TD2_WEB", "HTTP Error: ${errorResponse?.statusCode} on ${request.url}")
                        }
                    }

                    override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                        android.util.Log.e("TD2_WEB", "Render process crashed! Detail: didCrash=${detail?.didCrash()}")
                        view?.loadUrl(view.url ?: BlooketUrls.TARGET_SET_URL)
                        return true
                    }
                }

                webChromeClient = object : WebChromeClient() {
                    override fun onCreateWindow(
                        view: WebView?,
                        isDialog: Boolean,
                        isUserGesture: Boolean,
                        resultMsg: android.os.Message?
                    ): Boolean {
                        val href = view?.handler?.obtainMessage()
                        view?.requestFocusNodeHref(href)
                        val url = href?.data?.getString("url")
                        if (!url.isNullOrBlank()) {
                            view.loadUrl(url)
                            return true
                        }
                        return false
                    }

                    override fun onCloseWindow(window: WebView?) {}

                    override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                        consoleMessage?.let {
                            android.util.Log.d("TD2_CONSOLE", "[${it.messageLevel()}] ${it.message()} (${it.sourceId()}:${it.lineNumber()})")
                        }
                        return super.onConsoleMessage(consoleMessage)
                    }
                }

                loadUrl(initialUrl)
                onWebViewCreated(this)
            }
        },
        modifier = modifier
    )
}
