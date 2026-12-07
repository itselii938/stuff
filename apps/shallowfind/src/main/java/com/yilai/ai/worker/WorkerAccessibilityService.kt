package com.yilai.ai.worker

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream

/**
 * Full on-device screen inspector and controller via Android AccessibilityService:
 * - `ui_tree`: dumps current screen interactive/readable elements & bounds
 * - `ui_tap`: taps an element matching text/desc/viewId or raw `x,y` coordinates
 * - `ui_type`: focuses an editable input field and enters text
 * - `ui_scroll`: scrolls forward/backward/left/right
 * - `ui_action`: Back, Home, Recents, Notifications, Quick Settings, Lock Screen
 * - `captureScreenshot`: captures a live JPEG screenshot (API 30+) without user prompt
 */
class WorkerAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Active inspection is demand-driven when requested by the AI
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    fun getUiTree(): String {
        val root = rootInActiveWindow ?: return "No active window content available."
        val pkg = root.packageName?.toString().orEmpty()
        val lines = mutableListOf<String>()
        if (pkg.isNotEmpty()) {
            lines.add("Active app: $pkg")
        }
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 18 || lines.size >= 110) return
            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val viewId = node.viewIdResourceName?.substringAfterLast("/")?.trim().orEmpty()
            val flags = buildList {
                if (node.isClickable) add("click")
                if (node.isEditable) add("edit")
                if (node.isScrollable) add("scroll")
                if (node.isCheckable) add(if (node.isChecked) "checked" else "unchecked")
                if (node.isFocused) add("focused")
            }
            if (text.isNotEmpty() || desc.isNotEmpty() || flags.isNotEmpty()) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                val indent = "  ".repeat((depth / 2).coerceAtMost(6))
                val label = buildString {
                    if (text.isNotEmpty()) append("\"").append(text.take(80)).append("\"")
                    if (desc.isNotEmpty() && desc != text) {
                        if (isNotEmpty()) append(" ")
                        append("desc=\"").append(desc.take(60)).append("\"")
                    }
                    if (viewId.isNotEmpty()) {
                        if (isNotEmpty()) append(" ")
                        append("#").append(viewId)
                    }
                    if (flags.isNotEmpty()) {
                        if (isNotEmpty()) append(" ")
                        append("[").append(flags.joinToString(",")).append("]")
                    }
                    append(" @(").append(rect.centerX()).append(",").append(rect.centerY()).append(")")
                }
                lines.add("$indent- $label")
            }
            for (i in 0 until node.childCount) {
                if (lines.size >= 110) break
                walk(node.getChild(i), depth + 1)
            }
        }
        walk(root, 0)
        return lines.joinToString("\n").take(6000)
    }

    suspend fun tap(target: String): String {
        val trimmed = target.trim()
        if (trimmed.isEmpty()) return "Specify text, view ID, or 'x,y' coordinates to tap."
        val coordRegex = Regex("""^\s*(\d+)\s*[,xX\s]\s*(\d+)\s*$""")
        val cm = coordRegex.find(trimmed)
        if (cm != null) {
            val x = cm.groupValues[1].toFloat()
            val y = cm.groupValues[2].toFloat()
            val ok = performTapGesture(x, y)
            return if (ok) "Tapped coordinates (${x.toInt()}, ${y.toInt()})." else "Tap gesture failed at (${x.toInt()}, ${y.toInt()})."
        }

        val root = rootInActiveWindow ?: return "No active window to search."
        val query = trimmed.lowercase()
        val match = findBestNode(root) { node ->
            val t = node.text?.toString()?.lowercase().orEmpty()
            val d = node.contentDescription?.toString()?.lowercase().orEmpty()
            val v = node.viewIdResourceName?.lowercase().orEmpty()
            t == query || d == query || t.contains(query) || d.contains(query) || v.endsWith(query)
        } ?: return "Could not find UI element matching '$trimmed'."

        var targetNode: AccessibilityNodeInfo? = match
        while (targetNode != null && !targetNode.isClickable) {
            targetNode = targetNode.parent
        }
        if (targetNode != null && targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            val label = (match.text ?: match.contentDescription ?: trimmed).toString()
            return "Tapped \"$label\"."
        }
        val rect = Rect()
        match.getBoundsInScreen(rect)
        val ok = performTapGesture(rect.centerX().toFloat(), rect.centerY().toFloat())
        return if (ok) {
            "Tapped \"$trimmed\" at (${rect.centerX()}, ${rect.centerY()})."
        } else {
            "Failed to tap \"$trimmed\"."
        }
    }

    fun typeText(arg: String): String {
        val root = rootInActiveWindow ?: return "No active window to type into."
        val parts = if (arg.contains("|")) arg.split("|", limit = 2).map { it.trim() } else listOf("", arg.trim())
        val fieldQuery = if (parts.size == 2) parts[0].lowercase() else ""
        val value = if (parts.size == 2) parts[1] else parts[0]

        val editNode = if (fieldQuery.isNotEmpty()) {
            findBestNode(root) { node ->
                node.isEditable && (
                    node.text?.toString()?.lowercase()?.contains(fieldQuery) == true ||
                        node.hintText?.toString()?.lowercase()?.contains(fieldQuery) == true ||
                        node.contentDescription?.toString()?.lowercase()?.contains(fieldQuery) == true ||
                        node.viewIdResourceName?.lowercase()?.contains(fieldQuery) == true
                    )
            } ?: findBestNode(root) { it.isEditable }
        } else {
            root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }
                ?: findBestNode(root) { it.isEditable }
        } ?: return "No editable text field found on the current screen."

        editNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }
        return if (editNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            "Typed ${value.length} char(s) into input field."
        } else {
            "Could not set text in input field."
        }
    }

    suspend fun scroll(direction: String): String {
        val dir = direction.trim().lowercase().ifEmpty { "down" }
        val root = rootInActiveWindow
        val metrics = resources.displayMetrics
        val w = metrics.widthPixels.toFloat()
        val h = metrics.heightPixels.toFloat()
        val (sx, sy, ex, ey) = when (dir) {
            "up", "top", "backward" -> listOf(w * 0.5f, h * 0.30f, w * 0.5f, h * 0.78f)
            "left" -> listOf(w * 0.25f, h * 0.5f, w * 0.80f, h * 0.5f)
            "right" -> listOf(w * 0.80f, h * 0.5f, w * 0.20f, h * 0.5f)
            else -> listOf(w * 0.5f, h * 0.75f, w * 0.5f, h * 0.25f)
        }
        val swipeOk = performSwipeGesture(sx, sy, ex, ey, 280L)
        if (swipeOk) return "Scrolled $dir."
        val scrollable = root?.let { findBestNode(it) { n -> n.isScrollable } }
        if (scrollable != null) {
            val action = if (dir == "up" || dir == "left") {
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            } else {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            }
            if (scrollable.performAction(action)) return "Scrolled $dir."
        }
        return "Could not scroll $dir."
    }

    fun performGlobal(actionName: String): String {
        val lower = actionName.trim().lowercase()
        val code = when (lower) {
            "back" -> GLOBAL_ACTION_BACK
            "home" -> GLOBAL_ACTION_HOME
            "recents", "recent", "overview", "apps" -> GLOBAL_ACTION_RECENTS
            "notifications", "notification_shade", "shade" -> GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings", "qs" -> GLOBAL_ACTION_QUICK_SETTINGS
            "power", "power_dialog" -> GLOBAL_ACTION_POWER_DIALOG
            "lock", "lock_screen", "sleep" -> GLOBAL_ACTION_LOCK_SCREEN
            "screenshot" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) GLOBAL_ACTION_TAKE_SCREENSHOT else return "Need Android 9+"
            else -> return "Unknown ui_action '$actionName'. Use back, home, recents, notifications, quick_settings, lock_screen, or screenshot."
        }
        val ok = performGlobalAction(code)
        return if (ok) "Executed system UI action: $lower." else "System UI action '$lower' failed."
    }

    suspend fun captureJpegBytes(): ByteArray? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val deferred = CompletableDeferred<ByteArray?>()
        takeScreenshot(
            Display.DEFAULT_DISPLAY,
            mainExecutor,
            object : TakeScreenshotCallback {
                override fun onSuccess(screenshot: ScreenshotResult) {
                    val bytes = runCatching {
                        val hw = screenshot.hardwareBuffer
                        val bmp = Bitmap.wrapHardwareBuffer(hw, screenshot.colorSpace)
                        hw.close()
                        if (bmp == null) return@runCatching null
                        val sw = bmp.copy(Bitmap.Config.ARGB_8888, false)
                        bmp.recycle()
                        val out = ByteArrayOutputStream()
                        sw.compress(Bitmap.CompressFormat.JPEG, 82, out)
                        sw.recycle()
                        out.toByteArray()
                    }.getOrNull()
                    deferred.complete(bytes)
                }

                override fun onFailure(errorCode: Int) {
                    deferred.complete(null)
                }
            }
        )
        return withTimeoutOrNull(6_000L) { deferred.await() }
    }

    private suspend fun performTapGesture(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
        return dispatchSuspended(GestureDescription.Builder().addStroke(stroke).build())
    }

    private suspend fun performSwipeGesture(sx: Float, sy: Float, ex: Float, ey: Float, durationMs: Long): Boolean {
        val path = Path().apply {
            moveTo(sx, sy)
            lineTo(ex, ey)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        return dispatchSuspended(GestureDescription.Builder().addStroke(stroke).build())
    }

    private suspend fun dispatchSuspended(gesture: GestureDescription): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        val dispatched = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    deferred.complete(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    deferred.complete(false)
                }
            },
            null
        )
        if (!dispatched) return false
        return withTimeoutOrNull(2_000L) { deferred.await() } ?: false
    }

    private fun findBestNode(root: AccessibilityNodeInfo, predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var scanned = 0
        while (queue.isNotEmpty() && scanned < 250) {
            val cur = queue.removeFirst()
            scanned++
            if (predicate(cur)) return cur
            for (i in 0 until cur.childCount) {
                cur.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    companion object {
        @Volatile
        var instance: WorkerAccessibilityService? = null
            private set

        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            val cn = ComponentName(context, WorkerAccessibilityService::class.java).flattenToString()
            return enabled.split(":").any { it.equals(cn, ignoreCase = true) }
        }
    }
}
