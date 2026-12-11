package com.eli.hotspot

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper

/**
 * Copies a wifi password but only borrows the clipboard: whatever the user had copied before is
 * put back after a minute. If they copy something else in the meantime we leave it alone.
 */
object ClipboardGuard {

    private const val RESTORE_DELAY_MS = 60_000L

    private val handler = Handler(Looper.getMainLooper())
    private var pendingRestore: Runnable? = null
    private var listener: ClipboardManager.OnPrimaryClipChangedListener? = null

    fun copyPassword(context: Context, label: String, password: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cancelPending(cm)

        val previous = runCatching { cm.primaryClip }.getOrNull()
        cm.setPrimaryClip(ClipData.newPlainText(label, password))

        // Our own set fires the listener once; any later change means the user copied something
        // new and the restore must not clobber it.
        var ownChange = true
        val l = ClipboardManager.OnPrimaryClipChangedListener {
            if (ownChange) {
                ownChange = false
            } else {
                cancelPending(cm)
            }
        }
        listener = l
        cm.addPrimaryClipChangedListener(l)

        val restore = Runnable {
            runCatching {
                if (previous != null && previous.itemCount > 0) {
                    cm.setPrimaryClip(previous)
                } else {
                    cm.setPrimaryClip(ClipData.newPlainText("", ""))
                }
            }
            cancelPending(cm)
        }
        pendingRestore = restore
        handler.postDelayed(restore, RESTORE_DELAY_MS)
    }

    private fun cancelPending(cm: ClipboardManager) {
        pendingRestore?.let { handler.removeCallbacks(it) }
        pendingRestore = null
        listener?.let { runCatching { cm.removePrimaryClipChangedListener(it) } }
        listener = null
    }
}