package com.yilai.stuff.core

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Soft scroll edge fade, applied to every window in the app.
 *
 * Drawing this once at the decor level feathers scrolling content cleanly into the status and
 * navigation bars without blocking or dimming floating glass chrome underneath them.
 */
class StuffEdgeFadeCallback : Application.ActivityLifecycleCallbacks {

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        StuffEdgeFade.attach(activity)
    }

    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityResumed(activity: Activity) {
        StuffEdgeFade.refresh(activity)
    }
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}

object StuffEdgeFade {

    private const val VIEW_ID = 0x53544546 // STEF

    fun attach(activity: Activity) {
        val decor = activity.window?.decorView as? ViewGroup ?: return
        if (decor.findViewById<View>(VIEW_ID) != null) return
        val view = FadeView(activity)
        view.id = VIEW_ID
        decor.addView(
            view,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    fun refresh(activity: Activity) {
        val decor = activity.window?.decorView as? ViewGroup ?: return
        (decor.findViewById<View>(VIEW_ID) as? FadeView)?.syncTheme()
    }

    private class FadeView(context: Context) : View(context) {

        private val density = resources.displayMetrics.density
        private val topPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val bottomPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var topHeightPx = 0f
        private var bottomHeightPx = 0f
        private var tintColor = DARK_BG
        private var dirty = true

        init {
            isClickable = false
            isFocusable = false
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            setWillNotDraw(false)
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
                applyInsets(insets)
                insets
            }
            requestApplyInsets()
        }

        fun syncTheme() {
            val next = if (isDarkTheme()) DARK_BG else LIGHT_BG
            if (next != tintColor) {
                tintColor = next
                dirty = true
                invalidate()
            }
        }

        private fun applyInsets(insets: WindowInsetsCompat) {
            val statusBar = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            val navigationBar = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            // Keep the fade strictly confined to the system-bar lip so floating glass controls
            // just below the status bar stay crisp and bright.
            topHeightPx = if (statusBar > 0) statusBar + 12f * density else 0f
            bottomHeightPx = if (navigationBar > 0) navigationBar + 12f * density else 0f
            tintColor = if (isDarkTheme()) DARK_BG else LIGHT_BG
            dirty = true
            invalidate()
        }

        private fun softTint(): Int = Color.argb(
            110,
            Color.red(tintColor),
            Color.green(tintColor),
            Color.blue(tintColor)
        )

        private fun isDarkTheme(): Boolean = when (StuffHubPrefs.stateFlow.value.themeMode) {
            StuffThemeMode.DARK -> true
            StuffThemeMode.LIGHT -> false
            StuffThemeMode.SYSTEM ->
                (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                    Configuration.UI_MODE_NIGHT_YES
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            dirty = true
        }

        override fun onDraw(canvas: Canvas) {
            if (dirty) rebuildShaders()
            if (topHeightPx > 0f) {
                canvas.drawRect(0f, 0f, width.toFloat(), topHeightPx, topPaint)
            }
            if (bottomHeightPx > 0f) {
                canvas.drawRect(
                    0f,
                    height - bottomHeightPx,
                    width.toFloat(),
                    height.toFloat(),
                    bottomPaint
                )
            }
        }

        private fun rebuildShaders() {
            dirty = false
            topPaint.shader = if (topHeightPx > 0f) {
                LinearGradient(
                    0f, 0f, 0f, topHeightPx,
                    intArrayOf(tintColor, softTint(), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.58f, 1f),
                    Shader.TileMode.CLAMP
                )
            } else {
                null
            }
            val startY = height - bottomHeightPx
            bottomPaint.shader = if (bottomHeightPx > 0f && height > 0) {
                LinearGradient(
                    0f, startY, 0f, height.toFloat(),
                    intArrayOf(Color.TRANSPARENT, softTint(), tintColor),
                    floatArrayOf(0f, 0.65f, 1f),
                    Shader.TileMode.CLAMP
                )
            } else {
                null
            }
        }

        companion object {
            private val DARK_BG = Color.rgb(10, 10, 11)      // #0A0A0B
            private val LIGHT_BG = Color.rgb(246, 247, 251)  // #F6F7FB
        }
    }
}
