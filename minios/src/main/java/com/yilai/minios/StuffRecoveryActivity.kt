package com.yilai.minios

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
import com.yilai.minios.recovery.RecoverySkin
import com.yilai.stuff.core.StuffBootGate
import com.yilai.stuff.core.StuffCrash
import com.yilai.stuff.core.StuffCrashLog
import com.yilai.stuff.core.StuffCrashScrub
import com.yilai.stuff.core.profiles.StuffProfileIds
import com.yilai.stuff.core.profiles.StuffProfileRegistry
import com.yilai.stuff.core.profiles.StuffSessionStore
import com.yilai.stuff.core.profiles.StuffSessionSupervisor
import kotlinx.coroutines.launch

/**
 * The recovery screen. The only UI the boot gate owns, and normally the user never sees it:
 * it is what the usually invisible autorecovery process puts up when miniOS cannot.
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
    private var recoveryScope: String = StuffBootGate.SCOPE_PROFILE
    private var targetProfileId: String = StuffProfileIds.DEFAULT
    private var targetProfileName: String = "Stuff"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Evict the shell process so writes made here are seen by the next cold start.
        StuffBootGate.evictMainProcess(this)
        recoveryScope = intent?.getStringExtra(StuffBootGate.EXTRA_RECOVERY_SCOPE)
            ?: StuffBootGate.SCOPE_PROFILE
        val isSystem = recoveryScope == StuffBootGate.SCOPE_SYSTEM
        targetProfileId = intent?.getStringExtra(StuffBootGate.EXTRA_PROFILE_ID)
            ?.takeIf { StuffProfileIds.isValid(it) }
            ?: StuffSessionStore.activeProfileId(this)
            ?: StuffProfileIds.DEFAULT
        val registry = runCatching { StuffProfileRegistry.load(this) }.getOrNull()
        targetProfileName = registry?.byId(targetProfileId)?.name ?: "Stuff"
        val hasOtherProfiles = (registry?.profiles?.size ?: 1) > 1 || (registry?.guestEnabled == true)

        skin = RecoverySkin(this)
        window?.setBackgroundDrawable(skin.rounded(skin.background, radius = 0, width = 0))

        val crashes = if (isSystem) StuffBootGate.bootCrashes(this) else StuffBootGate.crashes(this, targetProfileId)
        val exitReason = if (isSystem) StuffBootGate.systemLastExitReason(this) else StuffBootGate.lastExitReason(this, targetProfileId)
        val tier = if (isSystem) StuffBootGate.TIER_RECOVERY else StuffBootGate.tier(this, targetProfileId)
        val steps = if (isSystem) emptyList() else StuffBootGate.steps(this, targetProfileId)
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

        column.addView(
            skin.heading(
                when {
                    isSystem -> "Stuff boot couldn't start"
                    hasOtherProfiles -> "$targetProfileName couldn't start"
                    else -> "Stuff couldn't start"
                }
            )
        )
        column.addView(
            skin.margin(
                skin.body(
                    if (crashes.isEmpty()) {
                        "Last exit: $exitReason."
                    } else {
                        "That's all we know."
                    }
                ),
                top = 12
            )
        )

        // The ladder, so it is never a guess whether the recovery climbed or jumped.
        if (!isSystem) {
            column.addView(skin.spacer(20))
            ladder(steps, tier).forEach { column.addView(it) }
        }

        column.addView(
            skin.margin(
                skin.primaryButton(
                    if (isSystem) "Reset boot state and try again"
                    else if (hasOtherProfiles) "Reset $targetProfileName settings and try again"
                    else "Reset settings and try again"
                ) {
                    if (isSystem) {
                        StuffBootGate.evictBootProcess(this)
                        StuffBootGate.clearSystemRecovery(this)
                    } else {
                        StuffBootGate.resetSettingsAndRetry(this, targetProfileId)
                    }
                    attempt()
                },
                top = 28
            )
        )

        if (!isSystem && hasOtherProfiles) {
            column.addView(
                skin.margin(
                    skin.secondaryButton("Switch profile") {
                        StuffSessionSupervisor.requestLogout(this)
                        finish()
                    },
                    top = 12
                )
            )
        }

        column.addView(
            skin.margin(
                skin.secondaryButton("Open RecoveryEnv") { openRecoveryEnvironment() },
                top = 12
            )
        )


        // One line, either "Sending report" or the outcome. It stays blank when this build does not
        // report at all, because a line explaining that reporting exists and is off is worse than
        // no line: the two buttons under it already do the job.
        val status = skin.caption("")
        status.visibility = android.view.View.GONE
        column.addView(skin.margin(status, top = 14))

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
                    skin.textButton("Copy") {
                        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Stuff recovery", report))
                        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
                    },
                    skin.textButton("Share") {
                        // Same text the copy button puts on the clipboard. A share sheet that sends
                        // something different from what was reviewed is how a report leaks.
                        val send = Intent(Intent.ACTION_SEND)
                            .setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, report)
                        runCatching { startActivity(Intent.createChooser(send, "Share report")) }
                        Unit
                    },
                    weight = true
                ),
                top = 18
            )
        )

        if (crashes.isNotEmpty()) autoSubmit(crashes.first(), status)

        // Evidence last, under the ways out. Four failure cards are taller than a screen on their
        // own, and an exit that needs a scroll to find is not an exit.
        if (crashes.isNotEmpty()) {
            column.addView(
                skin.margin(
                    skin.label(if (crashes.size > 1) "Last ${crashes.size} failures" else "Last failure"),
                    top = 30
                )
            )
            column.addView(skin.margin(traces(crashes), top = 10))
        }
    }

    /**
     * One line per rung: what was already switched off, and which one the recovery stopped on.
     *
     * Reading this is how anyone, including a report, can tell whether the ladder actually climbed
     * or whether the recovery screen jumped straight to the top.
     */
    private fun ladder(steps: List<StuffBootGate.Step>, tier: Int): List<android.view.View> {
        val reached = steps.map { it.tier }.toSet()
        val last = steps.lastOrNull()?.tier ?: tier
        val out = mutableListOf<android.view.View>()
        for (rung in 1 until StuffBootGate.TIER_RECOVERY) {
            val done = rung in reached
            val current = last < StuffBootGate.TIER_RECOVERY && rung == last
            val marker = when {
                current -> "stopped"
                done -> "tried"
                else -> "skipped"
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
            inner.addView(skin.mono(crash.let { com.yilai.stuff.core.StuffCrashScrub.reportText(it) }))
        }
        return skin.card(inner)
    }

    /**
     * Send the newest death on its own, and say so in one line.
     *
     * Only when reporting is already on. Off means off: the screen then offers copy and share, which
     * is the whole of what a build that reports nothing can honestly do. A build that does not report
     * at all returns null from [StuffChannels.current], which leaves the line hidden.
     */
    private fun autoSubmit(crash: StuffCrash, status: android.widget.TextView) {
        val channel = com.yilai.stuff.core.StuffChannels.current
        if (!channel.reportsUsage || !channel.isUsageOptedIn(this)) return
        status.visibility = android.view.View.VISIBLE
        status.text = "Sending report"
        val app = applicationContext
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val line = runCatching { channel.submitCrash(app, crash) }.getOrNull()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                // Null means this build had nothing to say (reporting off, or no install id). Saying
                // "not sent" there would be a line about a feature the user turned off.
                if (line == null) {
                    status.visibility = android.view.View.GONE
                } else {
                    status.text = line
                }
            }
        }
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
                    .putExtra(StuffBootGate.EXTRA_RECOVERY_SCOPE, recoveryScope)
                    .putExtra(StuffBootGate.EXTRA_PROFILE_ID, targetProfileId)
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
            append("\n\n").append(StuffCrashScrub.reportText(crash))
            crash.frames.drop(1).take(6).forEach {
                append("\n  at ").append(StuffCrashScrub.text(it, 200))
            }
        }
    }

    private companion object {
        const val ENTRY_CLASS = "com.yilai.stuff.StuffLauncherActivity"
        const val RECOVERY_CLASS = "com.yilai.minios.recovery.StuffRecoveryEnvActivity"
    }
}