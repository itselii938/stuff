package com.eli.launcher

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.yilai.stuff.core.StuffBootGate
import com.yilai.stuff.core.StuffCrashLog

/**
 * The curtain. The only screen the BIOS owns.
 *
 * Deliberately built out of framework views with no Compose, no theme, no miniOS state and no
 * resources it has to share with the shell. If this screen can be broken by the same fault that
 * brought the user here, it is not a last resort. Everything it displays comes from the gate and
 * the crash buffer; everything it does is write a few gate preferences and finish.
 */
class StuffRecoveryActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val crashList = StuffBootGate.crashes(this)
        val exitReason = StuffBootGate.lastExitReason(this)
        val tier = StuffBootGate.tier(this)
        val crashed = crashList.isNotEmpty() || exitReason in CRASH_REASONS
        val report = buildReport(crashList, exitReason, tier)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(if (isNight()) Color.parseColor("#121212") else Color.parseColor("#FAFAFA"))
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dp(24)
            setPadding(pad, dp(48), pad, dp(48))
        }
        scroll.addView(column)

        column.addView(text(if (crashed) "Something repeatedly went wrong" else "Stuff could not start", 26f, bold = true))
        column.addView(
            text(
                if (crashed) {
                    "It failed more than once while starting, so the home screen has been held back. " +
                        "Nothing you have written has been touched. Pick one of these and Stuff opens again."
                } else {
                    "The last run ended before the home screen appeared ($exitReason), more than once in a " +
                        "row. Nothing you have written has been touched."
                },
                15f,
                top = 12
            )
        )

        if (crashList.isNotEmpty()) {
            column.addView(text(if (crashList.size > 1) "Last two failures" else "Last failure", 13f, bold = true, top = 24))
            crashList.forEach { crash ->
                column.addView(
                    text(crash.summary(), 12f, mono = true, top = 8)
                )
            }
        }

        column.addView(
            button("Start normally") {
                StuffBootGate.release(this, forgetSettings = true)
                restart()
            },
            layoutParams(top = 28)
        )
        column.addView(
            text("Clears what the recovery kept aside and opens the home screen as it was.", 12f, top = 6)
        )

        column.addView(
            button("Open Stuff's app info") {
                runCatching {
                    startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", packageName, null)
                        )
                    )
                }
            },
            layoutParams(top = 20)
        )

        column.addView(
            button("Copy the details") {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Stuff recovery", report))
                Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
            },
            layoutParams(top = 12)
        )

        setContentView(scroll)
    }

    /** Nothing here needs to survive a config change, and recreating it would re-run the recovery. */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
    }

    private fun restart() {
        val intent = Intent().setClassName(packageName, ENTRY_CLASS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        runCatching { startActivity(intent) }
        finish()
    }

    private fun buildReport(crashes: List<com.yilai.stuff.core.StuffCrash>, exitReason: String, tier: Int) =
        buildString {
            append("Stuff ").append(StuffCrashLog.version(this@StuffRecoveryActivity))
            append("\nlast exit: ").append(exitReason)
            append("\ntier: ").append(tier)
            crashes.forEach { crash ->
                append("\n\n").append(crash.summary())
                crash.frames.drop(1).take(6).forEach { append("\n  at ").append(it) }
            }
        }

    private fun isNight(): Boolean {
        val mode = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
        return mode == android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    private fun text(
        value: String,
        sizeSp: Float,
        bold: Boolean = false,
        mono: Boolean = false,
        top: Int = 0,
    ): TextView = TextView(this).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(if (isNight()) Color.parseColor("#E8E8E8") else Color.parseColor("#1B1B1B"))
        if (bold) setTypeface(typeface, Typeface.BOLD)
        if (mono) typeface = Typeface.MONOSPACE
        if (top > 0) layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(top) }
    }

    private fun button(label: String, onClick: () -> Unit): Button = Button(this).apply {
        text = label
        isAllCaps = false
        gravity = Gravity.CENTER
        setOnClickListener { onClick() }
    }

    private fun layoutParams(top: Int) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(top) }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val ENTRY_CLASS = "com.yilai.stuff.StuffLauncherActivity"

        /** The two reasons that mean the app itself died, so the screen is allowed to say so. */
        val CRASH_REASONS = setOf("crash", "native crash", "not responding", "failed to initialise")
    }
}