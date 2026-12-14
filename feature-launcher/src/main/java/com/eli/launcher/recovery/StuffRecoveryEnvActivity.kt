package com.eli.launcher.recovery

import android.app.Activity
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
 * It is not the curtain and it is not the BIOS: the gate only has to know it exists, and the shell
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

        column.addView(skin.margin(skin.overline("Recovery environment"), bottom = 14))
        column.addView(skin.heading("Fix the install, not the settings"))
        column.addView(
            skin.margin(
                skin.body(
                    "This screen does not use the home screen, the mini-apps or the recovery ladder, " +
                        "so it keeps working when any of them do not. " +
                        "Stuff " + StuffCrashLog.version(this) + "."
                ),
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
                skin.caption("Downloads the newest build and installs it over this one. Nothing is deleted."),
                top = 6
            )
        )

        val reinstaller = StuffChannels.current.reinstaller
        if (reinstaller == null) {
            column.addView(
                skin.margin(
                    skin.body(
                        "This build takes its updates from " + StuffChannels.current.sourceLabel +
                            ", so there is no APK for Stuff to fetch. Update it from there, or open the " +
                            "store page below."
                    ),
                    top = 12
                )
            )
            column.addView(
                skin.margin(
                    skin.secondaryButton("Open the store page") { openStore() },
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
                    "Puts every setting back to its default and opens Stuff. Notes, messages, photos, " +
                        "passwords and screen time are untouched. You will have to sign in again."
                ),
                top = 6
            )
        )
        column.addView(
            skin.margin(
                skin.secondaryButton("Clear all settings, then open Stuff") {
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
                    "Deletes everything this app keeps, including what you wrote. The same as Android's " +
                        "Clear storage, without leaving this screen. There is no undo."
                ),
                top = 6
            )
        )
        column.addView(
            skin.margin(
                skin.secondaryButton("Delete everything and start over") { confirmWipe() },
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
                    skin.textButton("Copy the details") { copyDetails() },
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
        reinstallStatus.text = "Checking the channel for the newest build"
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
                "Every note, message, photo, password and setting Stuff holds will be deleted, and Stuff " +
                    "will open like a new install. If you want a copy first, go back and reinstall instead: " +
                    "that keeps everything."
            )
            .setNegativeButton("Keep my data", null)
            .setPositiveButton("Delete everything") { _, _ ->
                // The deletion cannot happen in this process with the databases open, so it is
                // written down and the next start does it before miniOS exists.
                StuffBootGate.requestWipe(this)
                Toast.makeText(this, "Clearing", Toast.LENGTH_SHORT).show()
                finishAffinity()
                Process.killProcess(Process.myPid())
            }
            .show()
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