package com.yilai.ai.worker

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Brief transparent activity used by AI Worker to acquire window focus on Android 10+
 * so background `clipboard_get` and `clipboard_set` requests succeed cleanly when
 * `SYSTEM_ALERT_WINDOW` (Background Activity Launch exemption) is granted.
 */
class ClipboardTrampolineActivity : Activity() {

    private var handled = false
    private var reqId: String = ""
    private var mode: String = "get"
    private var textToCopy: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        reqId = intent.getStringExtra(EXTRA_REQ_ID).orEmpty()
        mode = intent.getStringExtra(EXTRA_MODE).orEmpty()
        textToCopy = intent.getStringExtra(EXTRA_TEXT).orEmpty()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || handled) return
        handled = true
        val cm = getSystemService(ClipboardManager::class.java)
        val result = runCatching {
            if (cm == null) {
                "Clipboard service unavailable."
            } else if (mode == "set") {
                cm.setPrimaryClip(ClipData.newPlainText("ShallowSeek", textToCopy))
                "Copied ${textToCopy.length} char(s) to clipboard."
            } else {
                val clip = cm.primaryClip
                val txt = if (clip != null && clip.itemCount > 0) {
                    clip.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
                } else ""
                if (txt.isEmpty()) "(clipboard is empty)" else "Clipboard (${txt.length} chars):\n${txt.take(4000)}"
            }
        }.getOrElse { "Clipboard error: ${it.message}" }

        pending[reqId]?.complete(result)
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    override fun onDestroy() {
        pending[reqId]?.complete("Clipboard window closed before gaining focus.")
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_REQ_ID = "req_id"
        private const val EXTRA_MODE = "mode"
        private const val EXTRA_TEXT = "text"
        private val pending = ConcurrentHashMap<String, CompletableDeferred<String>>()

        suspend fun runClipboardOp(context: Context, mode: String, text: String = ""): String {
            if (!Settings.canDrawOverlays(context)) {
                return "Android blocks background clipboard access unless AI Worker has 'Display over other apps' (Overlay) permission. Open AI Worker -> Grant Display Over Other Apps."
            }
            val reqId = UUID.randomUUID().toString()
            val deferred = CompletableDeferred<String>()
            pending[reqId] = deferred
            return try {
                val intent = Intent(context, ClipboardTrampolineActivity::class.java).apply {
                    putExtra(EXTRA_REQ_ID, reqId)
                    putExtra(EXTRA_MODE, mode)
                    putExtra(EXTRA_TEXT, text)
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_NO_ANIMATION or
                            Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                    )
                }
                context.startActivity(intent)
                withTimeoutOrNull(2_500L) { deferred.await() }
                    ?: "Timed out waiting for clipboard focus (screen may be locked or restricted)."
            } catch (t: Throwable) {
                "Clipboard error: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                pending.remove(reqId)
            }
        }
    }
}
