package com.eli.screentime.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.os.CountDownTimer
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import com.eli.screentime.MainActivity
import com.eli.screentime.R
import com.eli.screentime.data.db.TimeUtils
import com.eli.screentime.data.rules.BlockReason
import com.eli.screentime.data.rules.RuleEvaluation

/**
 * Manages the full-screen blocking & mindful-pause overlay drawn directly via
 * TYPE_ACCESSIBILITY_OVERLAY (no SYSTEM_ALERT_WINDOW permission required).
 *
 * Focusable by design so the hardware/gesture Back button and inputs cannot leak
 * through to the blocked application underneath.
 */
class BlockingOverlayController(
    private val service: AccessibilityService,
    private val onGoHome: () -> Unit
) {
    private val windowManager = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var overlayView: View? = null
    private var activeTimer: CountDownTimer? = null
    private var displayedPackage: String? = null
    private var displayedMode: Mode? = null

    private enum class Mode { BLOCKED, MINDFUL_PAUSE }

    val isShowing: Boolean
        get() = overlayView != null

    fun isShowingFor(packageName: String): Boolean =
        overlayView != null && displayedPackage == packageName

    fun showBlocked(
        evaluation: RuleEvaluation,
        appLabel: String,
        appIcon: Bitmap?,
        onSnoozeFiveMinutes: () -> Unit
    ) {
        if (overlayView != null && displayedPackage == evaluation.packageName && displayedMode == Mode.BLOCKED) {
            updateBlockedText(evaluation, appLabel)
            return
        }
        hide()

        val view = inflateOverlay()
        displayedPackage = evaluation.packageName
        displayedMode = Mode.BLOCKED

        view.findViewById<ImageView>(R.id.overlay_app_icon).apply {
            if (appIcon != null) {
                setImageBitmap(appIcon)
                visibility = View.VISIBLE
            } else {
                visibility = View.GONE
            }
        }
        view.findViewById<TextView>(R.id.overlay_app_name).text = appLabel
        updateBlockedTextOnView(view, evaluation)

        view.findViewById<Button>(R.id.btn_go_home).apply {
            text = "Return Home"
            setOnClickListener {
                hide()
                onGoHome()
            }
        }

        view.findViewById<Button>(R.id.btn_secondary_action).apply {
            visibility = View.VISIBLE
            text = "Open Screen Time"
            isEnabled = true
            alpha = 1f
            setOnClickListener {
                hide()
                val intent = Intent(service, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                runCatching { service.startActivity(intent) }
            }
        }

        val snoozeBtn = view.findViewById<Button>(R.id.btn_snooze)
        val progress = view.findViewById<ProgressBar>(R.id.overlay_countdown_progress)

        if (!evaluation.isStrict && evaluation.canSnooze) {
            snoozeBtn.visibility = View.VISIBLE
            snoozeBtn.isEnabled = false
            snoozeBtn.alpha = 0.5f
            progress.visibility = View.VISIBLE
            progress.progress = 0

            val leftCount = evaluation.remainingSnoozes
            activeTimer = object : CountDownTimer(5_000L, 100L) {
                override fun onTick(millisUntilFinished: Long) {
                    val secs = ((millisUntilFinished + 999) / 1000).toInt()
                    snoozeBtn.text = "Wait ${secs}s to snooze (+5m)"
                    progress.progress = (((5_000L - millisUntilFinished) * 100) / 5_000L).toInt()
                }

                override fun onFinish() {
                    progress.progress = 100
                    snoozeBtn.isEnabled = true
                    snoozeBtn.alpha = 1f
                    snoozeBtn.text = "+5 more minutes ($leftCount left today)"
                }
            }.start()

            snoozeBtn.setOnClickListener {
                if (snoozeBtn.isEnabled) {
                    hide()
                    onSnoozeFiveMinutes()
                }
            }
        } else {
            snoozeBtn.visibility = View.GONE
            progress.visibility = View.GONE
        }

        attachView(view)
    }

    fun showMindfulPause(
        packageName: String,
        appLabel: String,
        appIcon: Bitmap?,
        todayOpens: Int,
        todayUsageMillis: Long,
        onContinue: () -> Unit
    ) {
        if (overlayView != null && displayedPackage == packageName && displayedMode == Mode.MINDFUL_PAUSE) {
            return
        }
        hide()

        val view = inflateOverlay()
        displayedPackage = packageName
        displayedMode = Mode.MINDFUL_PAUSE

        view.findViewById<ImageView>(R.id.overlay_app_icon).apply {
            if (appIcon != null) {
                setImageBitmap(appIcon)
                visibility = View.VISIBLE
            } else {
                visibility = View.GONE
            }
        }
        view.findViewById<TextView>(R.id.overlay_app_name).text = appLabel
        view.findViewById<TextView>(R.id.overlay_reason_title).text = "Take a breath"
        val opensText = if (todayOpens <= 1) "First open today" else "Opened $todayOpens times today"
        view.findViewById<TextView>(R.id.overlay_reason_subtitle).text =
            "$opensText • ${TimeUtils.formatDuration(todayUsageMillis)} used so far.\nDo you still want to open $appLabel?"

        view.findViewById<Button>(R.id.btn_go_home).apply {
            text = "Never mind, go Home"
            setOnClickListener {
                hide()
                onGoHome()
            }
        }

        val continueBtn = view.findViewById<Button>(R.id.btn_secondary_action)
        val progress = view.findViewById<ProgressBar>(R.id.overlay_countdown_progress)
        view.findViewById<Button>(R.id.btn_snooze).visibility = View.GONE

        continueBtn.visibility = View.VISIBLE
        continueBtn.isEnabled = false
        continueBtn.alpha = 0.5f
        progress.visibility = View.VISIBLE
        progress.max = 1000
        progress.progress = 0

        activeTimer = object : CountDownTimer(5_000L, 50L) {
            override fun onTick(millisUntilFinished: Long) {
                val secs = ((millisUntilFinished + 999) / 1000).toInt().coerceAtLeast(1)
                continueBtn.text = "Continue in ${secs}s…"
                progress.progress = (((5_000L - millisUntilFinished) * 1000L) / 5_000L).toInt().coerceIn(0, 1000)
            }

            override fun onFinish() {
                progress.progress = 1000
                continueBtn.isEnabled = true
                continueBtn.alpha = 1f
                continueBtn.text = "Continue to $appLabel"
            }
        }.start()

        continueBtn.setOnClickListener {
            if (continueBtn.isEnabled) {
                hide()
                onContinue()
            }
        }

        attachView(view)
    }

    fun hide() {
        activeTimer?.cancel()
        activeTimer = null
        overlayView?.let { v ->
            runCatching { windowManager.removeViewImmediate(v) }
        }
        overlayView = null
        displayedPackage = null
        displayedMode = null
    }

    private fun updateBlockedText(evaluation: RuleEvaluation, appLabel: String) {
        val view = overlayView ?: return
        view.findViewById<TextView>(R.id.overlay_app_name).text = appLabel
        updateBlockedTextOnView(view, evaluation)
    }

    private fun updateBlockedTextOnView(view: View, evaluation: RuleEvaluation) {
        view.findViewById<TextView>(R.id.overlay_reason_title).text =
            evaluation.reasonTitle.ifBlank { "Time is up" }
        val resetCountdown = if (
            evaluation.blockReason != BlockReason.FOCUS_SESSION &&
            evaluation.resetAtMillis > System.currentTimeMillis()
        ) {
            val left = TimeUtils.formatDuration(evaluation.resetAtMillis - System.currentTimeMillis())
            "\nResets in $left"
        } else ""
        view.findViewById<TextView>(R.id.overlay_reason_subtitle).text =
            "${evaluation.reasonSubtitle}$resetCountdown"
    }

    private fun inflateOverlay(): View {
        val view = LayoutInflater.from(service).inflate(R.layout.blocking_overlay, null)
        view.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                hide()
                onGoHome()
                true
            } else {
                false
            }
        }
        return view
    }

    private fun attachView(view: View) {
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_DIM_BEHIND,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
            dimAmount = 0.65f
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        // Mark overlayView before addView so any immediate TYPE_WINDOW_STATE_CHANGED
        // callback for our own overlay package knows the overlay is active.
        overlayView = view
        val added = runCatching {
            windowManager.addView(view, params)
            view.post { view.requestFocus() }
        }.isSuccess
        if (!added) {
            overlayView = null
            displayedPackage = null
            displayedMode = null
        }
    }
}
