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

/**
 * Tier 3 of the boot guard: the shell is not loaded at all, only plain text and buttons, so there
 * is nothing here that can crash on its own. Its whole purpose is to get the user back inside
 * Stuff, or get the crash out to someone who can fix it.
 */
@Composable
fun StuffRecoveryScreen(
    crashSummary: String?,
    onResetVisuals: () -> Unit,
    onContinueWithoutIsland: () -> Unit
) {
    val context = LocalContext.current
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 56.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Stuff did not start twice in a row",
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = "The home screen crashed before it finished loading, so it has been kept out " +
                    "of the way. Your data is untouched. Pick one of these and Stuff will open normally.",
                style = MaterialTheme.typography.bodyMedium
            )

            if (crashSummary != null) {
                Spacer(Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(12.dp)
                ) {
                    Text(
                        text = "Last crash",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = crashSummary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 6.dp)
                    )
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
                onClick = { copyCrash(context, crashSummary) },
                modifier = Modifier.fillMaxWidth(),
                enabled = crashSummary != null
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

private fun copyCrash(context: Context, summary: String?) {
    if (summary.isNullOrBlank()) return
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("Stuff crash", summary))
}
