package com.yilai.lock.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.yilai.stuff.core.StuffChromeSuppression

/**
 * Draws an immediate overlay shield over a newly opened locked app window before the
 * biometric prompt finishes launching, preventing brief frame leaks of sensitive content.
 *
 * Supports:
 * - Full-screen solid shield ([show] / [hide]) when a locked app opens full-screen.
 * - Per-window bounded pop-up shields ([syncPopupShields] / [hidePopupShield]) sized to the
 *   locked freeform / split-screen window bounds so underlying full-screen apps stay visible
 *   and interactive.
 */
object OverlayShieldManager {

    private const val SAFETY_TIMEOUT_MS = 1200L

    private var windowManager: WindowManager? = null
    private var shieldView: View? = null
    private val popupShields = LinkedHashMap<String, PopupShieldEntry>()
    private var chromeHeld = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val safetyTimeoutRunnable = Runnable { hide() }

    private data class PopupShieldEntry(
        val view: View,
        val params: WindowManager.LayoutParams,
        var bounds: Rect
    )

    fun show(context: Context) {
        mainHandler.post {
            showOnMain(context)
        }
    }

    fun hide() {
        mainHandler.post {
            hideOnMain()
        }
    }

    fun syncPopupShields(
        context: Context,
        targets: Map<String, Rect>,
        onUnlockClick: (String) -> Unit
    ) {
        mainHandler.post {
            syncPopupShieldsOnMain(context, targets, onUnlockClick)
        }
    }

    fun hidePopupShield(packageName: String) {
        mainHandler.post {
            hidePopupShieldOnMain(packageName)
        }
    }

    fun hideAllPopupShields() {
        mainHandler.post {
            hideAllPopupShieldsOnMain()
        }
    }

    fun hideAll() {
        mainHandler.post {
            hideOnMain()
            hideAllPopupShieldsOnMain()
        }
    }

    fun hasPopupShield(packageName: String): Boolean = popupShields.containsKey(packageName)

    private fun overlayWindowType(context: Context): Int? = when {
        context is AccessibilityService -> WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        Settings.canDrawOverlays(context) -> WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else -> null
    }

    private fun showOnMain(context: Context) {
        val windowType = overlayWindowType(context) ?: return
        val wm = windowManager ?: (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
            .also { windowManager = it }

        mainHandler.removeCallbacks(safetyTimeoutRunnable)
        mainHandler.postDelayed(safetyTimeoutRunnable, SAFETY_TIMEOUT_MS)

        if (shieldView != null) return

        val view = View(context).apply {
            setBackgroundColor(Color.BLACK)
            isClickable = false
            isFocusable = false
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

        runCatching {
            wm.addView(view, params)
            shieldView = view
        }
        syncChromeSuppression()
    }

    private fun hideOnMain() {
        mainHandler.removeCallbacks(safetyTimeoutRunnable)
        val view = shieldView ?: return
        shieldView = null
        runCatching {
            windowManager?.removeViewImmediate(view)
        }
        syncChromeSuppression()
    }

    /**
     * The shell hides its chrome while a shield is up, whichever window mode put it there. One
     * hold covers the full screen shield and any set of popup shields, and it is released only
     * when the last of them is gone.
     */
    private fun syncChromeSuppression() {
        val held = shieldView != null || popupShields.isNotEmpty()
        if (held == chromeHeld) return
        chromeHeld = held
        if (held) StuffChromeSuppression.show() else StuffChromeSuppression.hide()
    }

    private fun syncPopupShieldsOnMain(
        context: Context,
        targets: Map<String, Rect>,
        onUnlockClick: (String) -> Unit
    ) {
        val windowType = overlayWindowType(context) ?: return
        val wm = windowManager ?: (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
            .also { windowManager = it }

        val toRemove = popupShields.keys.filter { it !in targets }
        for (pkg in toRemove) {
            hidePopupShieldOnMain(pkg)
        }

        for ((pkg, bounds) in targets) {
            if (bounds.width() <= 0 || bounds.height() <= 0) continue
            val existing = popupShields[pkg]
            if (existing != null) {
                if (existing.bounds != bounds) {
                    existing.bounds = Rect(bounds)
                    existing.params.x = bounds.left
                    existing.params.y = bounds.top
                    existing.params.width = bounds.width()
                    existing.params.height = bounds.height()
                    runCatching {
                        wm.updateViewLayout(existing.view, existing.params)
                    }
                }
                continue
            }

            val card = buildPopupShieldView(context, pkg, onUnlockClick)
            val params = WindowManager.LayoutParams(
                bounds.width(),
                bounds.height(),
                bounds.left,
                bounds.top,
                windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
            }

            runCatching {
                wm.addView(card, params)
                popupShields[pkg] = PopupShieldEntry(card, params, Rect(bounds))
            }
        }
        syncChromeSuppression()
    }

    private fun hidePopupShieldOnMain(packageName: String) {
        val entry = popupShields.remove(packageName) ?: return
        runCatching {
            windowManager?.removeViewImmediate(entry.view)
        }
        syncChromeSuppression()
    }

    private fun hideAllPopupShieldsOnMain() {
        val entries = popupShields.values.toList()
        popupShields.clear()
        for (entry in entries) {
            runCatching {
                windowManager?.removeViewImmediate(entry.view)
            }
        }
        syncChromeSuppression()
    }

    private fun buildPopupShieldView(
        context: Context,
        packageName: String,
        onUnlockClick: (String) -> Unit
    ): View {
        val density = context.resources.displayMetrics.density
        val pad = (16 * density).toInt()
        val cornerRadius = 24f * density

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F214161D"))
                this.cornerRadius = cornerRadius
                setStroke((1 * density).toInt(), Color.parseColor("#33FFFFFF"))
            }
            isClickable = true
            isFocusable = false
            setOnClickListener { onUnlockClick(packageName) }
        }

        val pm = context.packageManager
        val appInfo = runCatching { pm.getApplicationInfo(packageName, 0) }.getOrNull()
        val appLabel = appInfo?.let { runCatching { pm.getApplicationLabel(it).toString() }.getOrNull() }
            ?: packageName
        val appIcon = appInfo?.let { runCatching { pm.getApplicationIcon(it) }.getOrNull() }

        val iconSize = (44 * density).toInt()
        val iconView = ImageView(context).apply {
            layoutParams = LinearLayout.LayoutParams(iconSize, iconSize).apply {
                bottomMargin = (10 * density).toInt()
            }
            if (appIcon != null) {
                setImageDrawable(appIcon)
            } else {
                setImageResource(android.R.drawable.ic_lock_lock)
            }
        }
        container.addView(iconView)

        val titleView = TextView(context).apply {
            text = appLabel
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
        }
        container.addView(titleView)

        val subtitleView = TextView(context).apply {
            text = "App locked"
            setTextColor(Color.parseColor("#B0B6C6"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (2 * density).toInt()
                bottomMargin = (14 * density).toInt()
            }
        }
        container.addView(subtitleView)

        val unlockButton = Button(context).apply {
            text = "Unlock"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding((20 * density).toInt(), (8 * density).toInt(), (20 * density).toInt(), (8 * density).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#3B82F6"))
                this.cornerRadius = 999f * density
            }
            setOnClickListener { onUnlockClick(packageName) }
        }
        container.addView(unlockButton)

        return container
    }
}
