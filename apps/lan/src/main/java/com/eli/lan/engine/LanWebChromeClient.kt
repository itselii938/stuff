package com.eli.lan.engine

import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.view.View
import android.webkit.*

class LanWebChromeClient(
    private val onProgressUpdate: (Int) -> Unit,
    private val onTitleReceived: (String) -> Unit,
    private val onIconReceived: (Bitmap) -> Unit,
    private val onShowCustomViewCallback: ((View, WebChromeClient.CustomViewCallback) -> Unit)? = null,
    private val onHideCustomViewCallback: (() -> Unit)? = null,
    private val onFileChooserCallback: ((ValueCallback<Array<Uri>>?, WebChromeClient.FileChooserParams?) -> Boolean)? = null,
    private val onNewTabRequested: ((String) -> Unit)? = null,
    private val onJsAlertRequested: ((String, JsResult) -> Boolean)? = null,
    private val onJsConfirmRequested: ((String, JsResult) -> Boolean)? = null,
    private val onJsPromptRequested: ((String, String, JsPromptResult) -> Boolean)? = null
) : WebChromeClient() {

    override fun onProgressChanged(view: WebView?, newProgress: Int) {
        super.onProgressChanged(view, newProgress)
        onProgressUpdate(newProgress)
    }

    override fun onReceivedTitle(view: WebView?, title: String?) {
        super.onReceivedTitle(view, title)
        title?.let { onTitleReceived(it) }
    }

    override fun onReceivedIcon(view: WebView?, icon: Bitmap?) {
        super.onReceivedIcon(view, icon)
        icon?.let { onIconReceived(it) }
    }

    override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
        if (view != null && callback != null && onShowCustomViewCallback != null) {
            onShowCustomViewCallback.invoke(view, callback)
        } else {
            super.onShowCustomView(view, callback)
        }
    }

    override fun onHideCustomView() {
        if (onHideCustomViewCallback != null) {
            onHideCustomViewCallback.invoke()
        } else {
            super.onHideCustomView()
        }
    }

    override fun onShowFileChooser(
        webView: WebView?,
        filePathCallback: ValueCallback<Array<Uri>>?,
        fileChooserParams: FileChooserParams?
    ): Boolean {
        return onFileChooserCallback?.invoke(filePathCallback, fileChooserParams)
            ?: super.onShowFileChooser(webView, filePathCallback, fileChooserParams)
    }

    override fun onCreateWindow(
        view: WebView?,
        isDialog: Boolean,
        isUserGesture: Boolean,
        resultMsg: Message?
    ): Boolean {
        val hitTestResult = view?.hitTestResult
        val data = hitTestResult?.extra
        if (!data.isNullOrBlank()) {
            onNewTabRequested?.invoke(data)
            return false
        }
        val tempWebView = WebView(view?.context ?: return false)
        var destroyed = false
        tempWebView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val targetUrl = request?.url?.toString()
                if (!targetUrl.isNullOrBlank()) {
                    onNewTabRequested?.invoke(targetUrl)
                }
                if (!destroyed) {
                    destroyed = true
                    view?.post { view.destroy() }
                }
                return true
            }
        }
        val transport = resultMsg?.obj as? WebView.WebViewTransport
        transport?.webView = tempWebView
        resultMsg?.sendToTarget()
        return true
    }

    override fun onGeolocationPermissionsShowPrompt(
        origin: String?,
        callback: GeolocationPermissions.Callback?
    ) {
        callback?.invoke(origin, false, false)
    }

    override fun onPermissionRequest(request: PermissionRequest?) {
        request?.deny()
    }

    override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
        if (message != null && result != null && onJsAlertRequested != null) {
            return onJsAlertRequested.invoke(message, result)
        }
        return super.onJsAlert(view, url, message, result)
    }

    override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
        if (message != null && result != null && onJsConfirmRequested != null) {
            return onJsConfirmRequested.invoke(message, result)
        }
        return super.onJsConfirm(view, url, message, result)
    }

    override fun onJsPrompt(
        view: WebView?,
        url: String?,
        message: String?,
        defaultValue: String?,
        result: JsPromptResult?
    ): Boolean {
        if (message != null && result != null && onJsPromptRequested != null) {
            return onJsPromptRequested.invoke(message, defaultValue ?: "", result)
        }
        return super.onJsPrompt(view, url, message, defaultValue, result)
    }
}
