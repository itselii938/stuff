package com.eli.launcher.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yilai.stuff.core.StuffCrash
import com.yilai.stuff.core.StuffCrashLog
import com.yilai.stuff.core.StuffProcessExit

/**
 * Tier 3 of the boot guard: the shell is not loaded at all, only plain text and buttons, so there
 * is nothing here that can crash on its own. Its whole purpose is to get the user back inside
 * Stuff, or get the crash out to someone who can fix it.
 *
 * It says what the system said. If the last death was the app crashing it says so; if it was an
 * unexplained kill it says that instead, because a recovery screen that blames a crash for every
 * death teaches the user to ignore it.
 */
@Composable
fun StuffRecoveryScreen(
    exitReason: String,
    tier: Int,
    crashes: List<StuffCrash>,
    onResetVisuals: () -> Unit,
    onContinueWithoutIsland: () -> Unit
) {
    val context = LocalContext.current
    val crashed = StuffProcessExit.readsAsCrash(exitReason)
    val report = buildString {
        append("Stuff ").append(StuffCrashLog.version(context))
        append("\nlast exit: ").append(exitReason)
        append("\ntier: ").append(tier)
        crashes.forEach { crash ->
            append("\n\n").append(crash.summary())
            crash.frames.drop(1).take(6).forEach { append("\n  at ").append(it) }
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 56.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (crashed) "Stuff crashed on start" else "Stuff did not finish starting",
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = if (crashed) {
                    "It crashed twice before the home screen finished loading, so the shell has been " +
                        "kept out of the way. Your data is untouched. Pick one of these and Stuff opens " +
                        "normally."
                } else {
                    "The last run ended before the home screen finished loading ($exitReason), twice " +
                        "in a row. That usually is not Stuff's fault, but it is being careful anyway. " +
                        "Your data is untouched."
                },
                style = MaterialTheme.typography.bodyMedium
            )

            if (crashes.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(12.dp)
                ) {
                    Text(
                        text = if (crashes.size > 1) "Last two crashes" else "Last crash",
                        style = MaterialTheme.typography.labelLarge
                    )
                    crashes.forEachIndexed { index, crash ->
                        if (index > 0) Spacer(Modifier.height(10.dp))
                        Text(
                            text = crash.summary(),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = if (index == 0) 6.dp else 0.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Button(onClick = onResetVisuals, modifier = Modifier.fillMaxWidth()) {
                Text("Reset the shell and start normally")
            }
            Text(
                text = "Island back on at its default size, path tracing and resume off, everything else untouched.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedButton(onClick = onContinueWithoutIsland, modifier = Modifier.fillMaxWidth()) {
                Text("Start without the dynamic island")
            }
            Text(
                text = "Leaves the island off until you turn it back on in settings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(4.dp))

            OutlinedButton(
                onClick = { copyReport(context, report) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Copy crash details")
            }

            OutlinedButton(
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Open Stuff's app info")
            }
        }
    }
}

/** Deaths that were not the app's own fault live in the boot guard, so both agree on the wording. */
private fun copyReport(context: Context, report: String) {
    if (report.isBlank()) return
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("Stuff crash", report))
}