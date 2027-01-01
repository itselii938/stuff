package com.yilai.stuff.channel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yilai.stuff.channel.telemetry.StuffTelemetry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 0.1) "%.1f MB".format(mb) else "${bytes / 1024} KB"
}

/**
 * The whole software update surface. It only exists in the beta module, so the stable app F-Droid
 * ships has no update screen, no update state, and no code that could reach an update server.
 */
@Composable
fun UpdateSettingsPanel(
    versionName: String,
    contentPadding: PaddingValues,
    onOpenPrivacy: () -> Unit
) {
    val context = LocalContext.current

    val scope = rememberCoroutineScope()
    var autoUpdateMode by remember { mutableStateOf(BetaUpdatePrefs.mode(context)) }

    var otaStatus by remember { mutableStateOf<String?>(null) }
    var otaDetail by remember { mutableStateOf<String?>(null) }
    var otaDetailsOpen by remember { mutableStateOf(false) }
    var availableRelease by remember { mutableStateOf<StuffOtaRelease?>(null) }
    var checkingOta by remember { mutableStateOf(false) }
    var installingOta by remember { mutableStateOf(false) }
    var otaProgress by remember { mutableStateOf<Float?>(null) }
    var otaBytes by remember { mutableStateOf(0L) }
    var otaTotal by remember { mutableStateOf(-1L) }
    var preparingOta by remember { mutableStateOf(false) }


                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = contentPadding,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item {
                            Card(
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                            ) {
                                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                                        Spacer(Modifier.width(12.dp))
                                        Column {
                                            Text("Software update", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                            Text("Installed Stuff $versionName", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }

                                    val statusText = when {
                                        preparingOta -> "Preparing..."
                                        otaStatus != null -> otaStatus
                                        availableRelease != null -> "An update is available."
                                        else -> null
                                    }
                                    if (statusText != null) {
                                        Text(statusText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    otaDetail?.let { detail ->
                                        TextButton(
                                            onClick = { otaDetailsOpen = !otaDetailsOpen },
                                            contentPadding = PaddingValues(0.dp)
                                        ) {
                                            Text(if (otaDetailsOpen) "Hide details" else "Details", style = MaterialTheme.typography.bodySmall)
                                        }
                                        if (otaDetailsOpen) {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    detail,
                                                    modifier = Modifier.padding(12.dp),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }

                                    availableRelease?.let { rel ->
                                        if (rel.changelog.isNotBlank()) {
                                            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    Text("Version ${rel.versionName}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                                    Text(rel.changelog, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                        }
                                    }

                                    if (installingOta) {
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            if (preparingOta) {
                                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                                Text("Preparing...", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            } else if (otaTotal > 0L && otaBytes <= otaTotal) {
                                                val shown = (otaProgress ?: 0f).coerceIn(0f, 1f)
                                                LinearProgressIndicator(progress = { shown }, modifier = Modifier.fillMaxWidth())
                                                Text(
                                                    "${(shown * 100).toInt()}% • ${formatBytes(otaBytes)} of ${formatBytes(otaTotal)}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            } else {
                                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                                Text("${formatBytes(otaBytes)} downloaded", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }

                                    if (availableRelease == null) {
                                        Button(
                                            enabled = !checkingOta,
                                            onClick = {
                                                checkingOta = true
                                                otaStatus = null
                                                otaDetail = null
                                                otaDetailsOpen = false
                                                scope.launch {
                                                    val res = StuffOtaUpdater.checkForUpdate(context)
                                                    checkingOta = false
                                                    res.onSuccess { rel ->
                                                        availableRelease = rel
                                                        rel?.let {
                                                            StuffTelemetry.noteAvailableVersion(context, it.versionName)
                                                        }
                                                        otaStatus = if (rel != null) null else "No newer beta build."
                                                        otaDetail = null
                                                    }.onFailure {
                                                        android.util.Log.w("StuffOta", "Update check failed", it)
                                                        otaStatus = "Couldn't check for updates. Try again."
                                                        otaDetail = it.message ?: it.javaClass.simpleName
                                                    }
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(if (checkingOta) "Checking…" else "Check for updates")
                                        }
                                    } else {
                                        Button(
                                            enabled = !installingOta,
                                            onClick = {
                                                val rel = availableRelease ?: return@Button
                                                installingOta = true
                                                preparingOta = false
                                                otaProgress = 0f
                                                otaBytes = 0L
                                                otaTotal = rel.fileSize
                                                otaDetail = null
                                                otaDetailsOpen = false
                                                scope.launch {
                                                    StuffOtaUpdater.downloadAndInstall(
                                                        context,
                                                        rel,
                                                        onProgress = { p -> scope.launch(Dispatchers.Main) { otaProgress = p } },
                                                        onBytes = { read, total -> scope.launch(Dispatchers.Main) { otaBytes = read; otaTotal = total } },
                                                        onPreparing = { scope.launch(Dispatchers.Main) { preparingOta = true } }
                                                    )
                                                        .onSuccess {
                                                            installingOta = false
                                                            preparingOta = false
                                                            otaProgress = null
                                                            otaBytes = 0L
                                                            otaTotal = -1L
                                                            otaStatus = "Ready to install."
                                                            otaDetail = null
                                                        }
                                                        .onFailure { err ->
                                                            android.util.Log.w("StuffOta", "Update failed", err)
                                                            installingOta = false
                                                            preparingOta = false
                                                            otaProgress = null
                                                            otaBytes = 0L
                                                            otaTotal = -1L
                                                            otaDetail = err.message ?: err.javaClass.simpleName
                                                            otaStatus = if (err.message?.contains("install permission") == true) {
                                                                val appLabel = context.applicationInfo.loadLabel(context.packageManager)
                                                                "Allow installs for $appLabel, then try again."
                                                            } else {
                                                                "Install didn't finish. Try again."
                                                            }
                                                        }
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                when {
                                                    preparingOta -> "Preparing..."
                                                    installingOta -> "Downloading..."
                                                    else -> "Download and install"
                                                }
                                            )
                                        }
                                        TextButton(
                                            enabled = !installingOta,
                                            onClick = {
                                                availableRelease = null
                                                otaStatus = null
                                                otaDetail = null
                                                otaDetailsOpen = false
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Check again", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "Sends the version and IP address.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(
                                            onClick = { onOpenPrivacy() },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                        ) {
                                            Text("Privacy", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            Card(
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                            ) {
                                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Auto updates", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                        StuffAutoUpdateMode.entries.forEachIndexed { idx, mode ->
                                            SegmentedButton(
                                                selected = autoUpdateMode == mode,
                                                onClick = {
                                                    autoUpdateMode = mode
                                                    BetaUpdatePrefs.setMode(context, mode)
                                                    StuffAutoUpdateScheduler.scheduleNextCheck(context)
                                                },
                                                shape = SegmentedButtonDefaults.itemShape(
                                                    index = idx,
                                                    count = StuffAutoUpdateMode.entries.size
                                                )
                                            ) { Text(mode.label, maxLines = 1) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                
}
