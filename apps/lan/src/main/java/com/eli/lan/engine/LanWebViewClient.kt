package com.eli.lan.engine

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.webkit.*
import androidx.webkit.WebViewFeature
import com.eli.lan.engine.shield.AdBlockEngine
import com.eli.lan.engine.shield.CosmeticFilterScript
import java.io.ByteArrayInputStream

class LanWebViewClient(
    private val context: Context,
    private val adBlockEngine: AdBlockEngine,
    private val isAdBlockEnabled: () -> Boolean,
    private val onStateChanged: (canGoBack: Boolean, canGoForward: Boolean, url: String?, title: String?) -> Unit,
    private val onPageStarted: (url: String?) -> Unit,
    private val onPageFinished: (url: String?) -> Unit,
    private val onAdBlocked: () -> Unit,
    private val onErrorReceived: (isMainFrame: Boolean, description: String?) -> Unit,
    private val onSslErrorReceived: (SslErrorHandler?, SslError?) -> Unit
) : WebViewClient() {

    @Volatile
    private var currentPageHost: String? = null

    override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?
    ): WebResourceResponse? {
        val url = request?.url?.toString() ?: return super.shouldInterceptRequest(view, request)

        if (isAdBlockEnabled()) {
            val pageHost = currentPageHost
            if (adBlockEngine.isBlocked(url, pageHost)) {
                onAdBlocked()
                return WebResourceResponse(
                    "text/plain",
                    "utf-8",
                    204,
                    "No Content",
                    emptyMap(),
                    ByteArrayInputStream(ByteArray(0))
                )
            }
        }

        return super.shouldInterceptRequest(view, request)
    }

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val uri = request?.url ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false

        // Standard web schemes stay in WebView
        if (scheme == "http" || scheme == "https" || scheme == "file" || scheme == "about" || scheme == "lan") {
            if (request.isForMainFrame) {
                currentPageHost = uri.host
            }
            return false
        }

        // Handle external protocols (tel, mailto, sms, intent, etc.)
        try {
            val intent = if (scheme == "intent") {
                Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
            } else {
                Intent(Intent.ACTION_VIEW, uri)
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            return true
        } catch (e: Exception) {
            e.printStackTrace()
            return true
        }
    }

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        currentPageHost = url?.let { Uri.parse(it).host }
        onPageStarted(url)
        onStateChanged(view?.canGoBack() ?: false, view?.canGoForward() ?: false, url, view?.title)

        if (isAdBlockEnabled()) {
            view?.evaluateJavascript(CosmeticFilterScript.SCRIPT, null)
        }
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        currentPageHost = url?.let { Uri.parse(it).host }
        onPageFinished(url)
        onStateChanged(view?.canGoBack() ?: false, view?.canGoForward() ?: false, url, view?.title)

        if (isAdBlockEnabled()) {
            view?.evaluateJavascript(CosmeticFilterScript.SCRIPT, null)
        }
    }

    override fun onReceivedError(
        view: WebView?,
        request: WebResourceRequest?,
        error: WebResourceError?
    ) {
        super.onReceivedError(view, request, error)
        val isMainFrame = request?.isForMainFrame ?: true
        val desc = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            error?.description?.toString()
        } else {
            "Network error"
        }
        onErrorReceived(isMainFrame, desc)
    }

    override fun onReceivedSslError(
        view: WebView?,
        handler: SslErrorHandler?,
        error: SslError?
    ) {
        onSslErrorReceived(handler, error)
    }
}
