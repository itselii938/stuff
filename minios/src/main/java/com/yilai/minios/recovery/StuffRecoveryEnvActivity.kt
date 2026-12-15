package com.yilai.minios.recovery

import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.yilai.stuff.core.StuffBootGate
import com.yilai.stuff.core.StuffChannels
import com.yilai.stuff.core.StuffCrashLog
import kotlinx.coroutines.runBlocking

/**
 * The recovery environment: the third thing, after miniOS and its apps, and after the ladder.
 *
 * It exists because the ladder has a floor. Tiers 1 to 4 switch things off inside a build that is
 * otherwise intact; this screen is for when the build itself, or the data under it, is the problem.
 * It is not the recovery screen and it is not the BIOS: the gate only has to know it exists, and the shell
 * never runs while it is open. Nothing here imports miniOS, a mini-app, or Compose.
 *
 * Three actions, in increasing order of what they cost the user: reinstall and keep everything,
 * clear settings and keep everything written, wipe and start over. The last two are behind a
 * confirmation that names what survives.
 */
class StuffRecoveryEnvActivity : Activity() {

    private lateinit var skin: RecoverySkin
    private lateinit var reinstallStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A cached main process still holds its own copy of the gate preferences; any button here
        // writes a setting it would not see. Drop it so the next start reads the file.
        StuffBootGate.evictMainProcess(this)
        skin = RecoverySkin(this)
        window?.setBackgroundDrawable(skin.rounded(skin.background, radius = 0, width = 0))

        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(skin.background)
            addView(column)
        }
        val root = FrameLayout(this).apply { addView(scroll) }
        setContentView(root)

        val side = skin.dp(22)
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

        column.addView(skin.heading("Fix Stuff"))
        column.addView(
            skin.margin(
                skin.body("Stuff " + StuffCrashLog.version(this)),
                top = 12
            )
        )

        reinstall(column)
        settings(column)
        wipe(column)
        footer(column)
    }

    private fun reinstall(column: LinearLayout) {
        column.addView(skin.margin(skin.rule(), top = 26))
        column.addView(skin.margin(skin.label("Reinstall"), top = 20))
        column.addView(
            skin.margin(
                skin.caption("Downloads the newest build from " + StuffChannels.current.sourceLabel + "."),
                top = 6
            )
        )

        val reinstaller = StuffChannels.current.reinstaller
        if (reinstaller == null) {
            column.addView(
                skin.margin(
                    skin.body("Updates come from " + StuffChannels.current.sourceLabel + "."),
                    top = 12
                )
            )
            column.addView(
                skin.margin(
                    skin.secondaryButton("Open store page") { openStore() },
                    top = 14
                )
            )
        } else {
            reinstallStatus = skin.caption("")
            column.addView(
                skin.margin(
                    skin.primaryButton("Reinstall ${StuffChannels.current.appLabel}") { startReinstall() },
                    top = 14
                )
            )
            column.addView(skin.margin(reinstallStatus, top = 10))
        }
    }

    private fun settings(column: LinearLayout) {
        column.addView(skin.margin(skin.rule(), top = 26))
        column.addView(skin.margin(skin.label("Settings only"), top = 20))
        column.addView(
            skin.margin(
                skin.caption(
                    "Resets settings and opens Stuff. Files stay; you'll sign in again."
                ),
                top = 6
            )
        )
        column.addView(
            skin.margin(
                skin.secondaryButton("Clear settings and open Stuff") {
                    StuffBootGate.clearSettings(this)
                    openShell()
                },
                top = 14
            )
        )
    }

    private fun wipe(column: LinearLayout) {
        column.addView(skin.margin(skin.rule(), top = 26))
        column.addView(skin.margin(skin.label("Start over"), top = 20))
        column.addView(
            skin.margin(
                skin.caption(
                    "Deletes all Stuff data on this phone. Can't be undone."
                ),
                top = 6
            )
        )
        column.addView(
            skin.margin(
                skin.secondaryButton("Delete everything") { confirmWipe() },
                top = 14
            )
        )
    }

    private fun footer(column: LinearLayout) {
        column.addView(skin.margin(skin.rule(), top = 26))
        column.addView(
            skin.margin(
                skin.row(
                    skin.textButton("App info") { openAppInfo() },
                    skin.textButton("Copy details") { copyDetails() },
                    weight = true
                ),
                top = 8
            )
        )
        column.addView(
            skin.margin(
                skin.textButton("Close") { finish() },
                top = 4
            )
        )
    }

    /**
     * The download runs off the main thread and the result is written into the caption under the
     * button. runBlocking is fine here and only here: this screen owns its own process, and the
     * work is a single update fetch that either finishes or fails.
     */
    private fun startReinstall() {
        val reinstaller = StuffChannels.current.reinstaller ?: return
        reinstallStatus.text = "Checking for the newest build"
        Thread {
            val message = runCatching { runBlocking { reinstaller.reinstall(this@StuffRecoveryEnvActivity) } }
                .getOrElse { "Reinstall failed: ${it.message ?: it.javaClass.simpleName}" }
            runOnUiThread { if (!isFinishing) reinstallStatus.text = message }
        }.start()
    }

    private fun confirmWipe() {
        AlertDialog.Builder(this)
            .setTitle("Delete everything?")
            .setMessage(
                "Notes, chats, passwords and settings will be deleted. This can't be undone."
            )
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete everything") { _, _ -> wipeEverything() }
            .show()
    }

    /**
     * Clear storage, done by the system rather than by hand.
     *
     * The old version only wrote a flag for the next fresh main process to act on. A cached main
     * process never reads it, and the launcher task that comes back still has every file open, so
     * the screen looked like it had done nothing. ActivityManager.clearApplicationUserData() is the
     * same call Settings makes: it deletes every data directory in every process and kills them.
     */
    private fun wipeEverything() {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val cleared = am != null && runCatching { am.clearApplicationUserData() }.getOrDefault(false)
        if (cleared) {
            finishAffinity()
            return
        }
        // The platform refused (rare). Fall back to the next-start wipe.
        StuffBootGate.requestWipe(this)
        finishAffinity()
        Process.killProcess(Process.myPid())
    }

    private fun openShell() {
        runCatching {
            startActivity(
                Intent().setClassName(packageName, SHELL_CLASS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            )
        }
        finish()
    }

    private fun openStore() {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName"))
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://f-droid.org/packages/$packageName/"))
        runCatching { startActivity(market) }.recoverCatching { startActivity(web) }
    }

    private fun openAppInfo() {
        runCatching {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
            )
        }
    }

    private fun copyDetails() {
        val text = buildString {
            append("Stuff ").append(StuffCrashLog.version(this@StuffRecoveryEnvActivity))
            append("\npackage: ").append(packageName)
            append("\ntier: ").append(StuffBootGate.tier(this@StuffRecoveryEnvActivity))
            StuffBootGate.crashes(this@StuffRecoveryEnvActivity).forEach {
                append("\n\n").append(it.summary())
            }
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Stuff recovery", text))
        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
    }

    private companion object {
        const val SHELL_CLASS = "com.yilai.stuff.StuffLauncherActivity"
    }
}