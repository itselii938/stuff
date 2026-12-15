package com.eli.launcher

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import com.eli.launcher.recovery.RecoverySkin
import com.yilai.stuff.core.StuffBootGate
import com.yilai.stuff.core.StuffCrash
import com.yilai.stuff.core.StuffCrashLog

/**
 * The curtain. The only screen the BIOS owns.
 *
 * Deliberately built out of framework views with no Compose, no theme, no miniOS state and no
 * resources it has to share with the shell. If this screen can be broken by the same fault that
 * brought the user here, it is not a last resort. Everything it displays comes from the gate and
 * the crash buffer; everything it does is write a few gate preferences, launch something, and
 * finish.
 *
 * The screen has three jobs, in this order: say what happened without lying, show which rung of the
 * ladder was reached, and offer ways out that actually differ from the launch that just failed.
 */
class StuffRecoveryActivity : Activity() {

    private lateinit var skin: RecoverySkin

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        skin = RecoverySkin(this)
        window?.setBackgroundDrawable(skin.rounded(skin.background, radius = 0, width = 0))

        val crashes = StuffBootGate.crashes(this)
        val exitReason = StuffBootGate.lastExitReason(this)
        val tier = StuffBootGate.tier(this)
        val steps = StuffBootGate.steps(this)
        val report = buildReport(crashes, exitReason, tier, steps)

        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(skin.background)
            addView(column)
        }
        val root = FrameLayout(this).apply { addView(scroll) }
        setContentView(root)

        val side = skin.dp(22)
        column.setPadding(side, 0, side, 0)
        // The padding has to be applied once the window insets exist, otherwise the heading starts
        // underneath the status bar and the first line of the screen is the first thing cut in half.
        root.setOnApplyWindowInsetsListener { _, insets ->
            val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars())
            val cutout = insets.getInsets(android.view.WindowInsets.Type.displayCutout())
            column.setPadding(
                side + maxOf(bars.left, cutout.left),
                skin.dp(28) + maxOf(bars.top, cutout.top),
                side + maxOf(bars.right, cutout.right),
                skin.dp(28) + bars.bottom,
            )
            insets
        }
        root.requestApplyInsets()

        column.addView(skin.margin(skin.overline("Stuff recovery"), bottom = 14))
        column.addView(skin.heading("The home screen can't open"))
        column.addView(
            skin.margin(
                skin.body(
                    if (crashes.isEmpty()) {
                        "The last few runs ended before the home screen appeared ($exitReason). " +
                            "Stuff stopped reaching it on its own, so the recovery is holding it back " +
                            "instead of failing again."
                    } else {
                        "It failed while starting more than once, so the recovery stopped trying and " +
                            "put this screen up instead. Nothing you have written has been touched."
                    }
                ),
                top = 12
            )
        )

        // The ladder, so it is never a guess whether the recovery climbed or jumped.
        column.addView(skin.margin(skin.label("What the recovery tried"), top = 28))
        ladder(steps, tier).forEach { column.addView(it) }

        if (crashes.isNotEmpty()) {
            column.addView(
                skin.margin(
                    skin.label(if (crashes.size > 1) "Last ${crashes.size} failures" else "Last failure"),
                    top = 26
                )
            )
            column.addView(skin.margin(traces(crashes), top = 10))
            column.addView(
                skin.margin(
                    skin.caption("Reported as " + StuffCrashLog.version(this) + "."),
                    top = 8
                )
            )
        }

        column.addView(
            skin.margin(
                skin.primaryButton("Try again with everything off") {
                    // The curtain has to come down before the shell is started, or the guard sends
                    // the new activity straight back here and the button does nothing at all.
                    StuffBootGate.retryWithEverythingOff(this)
                    attempt()
                },
                top = 28
            )
        )
        column.addView(
            skin.margin(
                skin.caption(
                    "Opens the home screen with the island off, the effects off and the extras skipped. " +
                        "Different conditions from the launch that failed, so it is worth one try."
                ),
                top = 8
            )
        )

        column.addView(
            skin.margin(
                skin.secondaryButton("Clear all settings and try again") {
                    StuffBootGate.resetSettingsAndRetry(this)
                    attempt()
                },
                top = 16
            )
        )
        column.addView(
            skin.margin(
                skin.caption(
                    "Puts every setting back to its default. Notes, messages, photos and passwords " +
                        "stay. You will have to sign in again."
                ),
                top = 8
            )
        )

        column.addView(
            skin.margin(
                skin.secondaryButton("Open the recovery environment") {
                    openRecoveryEnvironment()
                },
                top = 16
            )
        )
        column.addView(
            skin.margin(
                skin.caption(
                    "Reinstall Stuff, or wipe it and start over. Works without the home screen."
                ),
                top = 8
            )
        )

        column.addView(
            skin.margin(
                skin.row(
                    skin.textButton("App info") {
                        runCatching {
                            startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", packageName, null)
                                )
                            )
                        }
                        Unit
                    },
                    skin.textButton("Copy the details") {
                        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Stuff recovery", report))
                        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
                    },
                    weight = true
                ),
                top = 18
            )
        )
    }

    /**
     * One line per rung: what was already switched off, and which one the recovery stopped on.
     *
     * Reading this is how anyone, including a report, can tell whether the ladder actually climbed
     * or whether the curtain jumped straight to the top.
     */
    private fun ladder(steps: List<StuffBootGate.Step>, tier: Int): List<android.view.View> {
        val reached = steps.map { it.tier }.toSet()
        val last = steps.lastOrNull()?.tier ?: tier
        val out = mutableListOf<android.view.View>()
        for (rung in 1 until StuffBootGate.TIER_CURTAIN) {
            val done = rung in reached
            val current = rung == last || (rung == tier)
            val marker = when {
                current -> "stopped here"
                done -> "tried"
                else -> "not needed"
            }
            out += skin.margin(
                ladderRow(
                    skin.text("$rung", 12.5f, color = if (done) skin.primaryText else skin.fadedText),
                    skin.text(StuffBootGate.tierLabel(rung), 13.5f, color = if (done) skin.secondaryText else skin.fadedText),
                    skin.text(marker, 11.5f, color = if (current) skin.primaryText else skin.fadedText),
                ),
                top = 8
            )
        }
        out += skin.margin(
            skin.text(
                "The recovery would have gone to the curtain on its own after level ${StuffBootGate.TIER_CURTAIN - 1}.",
                12.5f,
                color = skin.secondaryText
            ),
            top = 10
        )
        return out
    }

    /**
     * Number, description, and the marker, with only the description allowed to grow.
     *
     * A three-way even split reads as three unrelated columns; this reads as one line per rung.
     */
    private fun ladderRow(number: android.widget.TextView, label: android.widget.TextView, marker: android.widget.TextView): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.TOP
            addView(
                number,
                LinearLayout.LayoutParams(skin.dp(18), LinearLayout.LayoutParams.WRAP_CONTENT)
            )
            addView(
                label,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = skin.dp(12)
                }
            )
            addView(
                marker,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }

    private fun traces(crashes: List<StuffCrash>): android.view.View {
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        crashes.forEachIndexed { index, crash ->
            if (index > 0) inner.addView(skin.margin(skin.rule(), top = 14, bottom = 14))
            inner.addView(skin.mono(crash.summary()))
        }
        return skin.card(inner)
    }

    /** Nothing here needs to survive a config change, and recreating it would re-run the recovery. */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
    }

    /** The two buttons that change something and then hand the screen back to the shell. */
    private fun attempt() {
        val intent = Intent().setClassName(packageName, ENTRY_CLASS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        runCatching { startActivity(intent) }
        finish()
    }

    private fun openRecoveryEnvironment() {
        runCatching {
            startActivity(
                Intent().setClassName(packageName, RECOVERY_CLASS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    private fun buildReport(
        crashes: List<StuffCrash>,
        exitReason: String,
        tier: Int,
        steps: List<StuffBootGate.Step>,
    ) = buildString {
        append("Stuff ").append(StuffCrashLog.version(this@StuffRecoveryActivity))
        append("\nlast exit: ").append(exitReason)
        append("\ntier: ").append(tier).append(" (").append(StuffBootGate.tierLabel(tier)).append(")")
        if (steps.isNotEmpty()) {
            append("\nladder: ").append(steps.joinToString(" -> ") { "${it.tier}(${it.why})" })
        }
        crashes.forEach { crash ->
            append("\n\n").append(crash.summary())
            crash.frames.drop(1).take(6).forEach { append("\n  at ").append(it) }
        }
    }

    private companion object {
        const val ENTRY_CLASS = "com.yilai.stuff.StuffLauncherActivity"
        const val RECOVERY_CLASS = "com.eli.launcher.recovery.StuffRecoveryEnvActivity"
    }
}