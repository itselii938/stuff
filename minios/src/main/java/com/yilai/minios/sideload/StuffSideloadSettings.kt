package com.yilai.minios.sideload

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yilai.stuff.core.MiniAppRegistry
import com.yilai.stuff.core.MiniAppWindowLauncher
import com.yilai.stuff.core.sideload.StuffSideloadManifest
import com.yilai.stuff.core.sideload.StuffSideloadStore

@Composable
fun StuffSideloadSettingsCard(
    defaultIconRes: Int,
    onAppsChanged: () -> Unit = {}
) {
    val context = LocalContext.current
    val allowed = remember(context) { StuffSideloadStore.isAllowedForActiveProfile(context) }
    var installed by remember(context) { mutableStateOf(StuffSideloadStore.listInstalled(context)) }
    var pendingBundle by remember { mutableStateOf<Triple<ByteArray, StuffSideloadManifest, String>?>(null) }
    var showApkPicker by remember { mutableStateOf(false) }

    fun refresh() {
        installed = StuffSideloadStore.listInstalled(context)
        MiniAppRegistry.syncSideloaded(context, defaultIconRes)
        onAppsChanged()
    }

    val bundlePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
        if (bytes == null) {
            Toast.makeText(context, "Could not read bundle", Toast.LENGTH_SHORT).show()
            return@rememberLauncherForActivityResult
        }
        val inspected = StuffSideloadStore.inspectBundle(bytes)
        if (inspected == null) {
            Toast.makeText(context, "Invalid .stuffapp bundle (missing manifest.json)", Toast.LENGTH_LONG).show()
            return@rememberLauncherForActivityResult
        }
        pendingBundle = Triple(bytes, inspected.first, inspected.second)
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Sideloaded apps", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (!allowed) {
                Text(
                    "Guest profile cannot install or wrap sideloaded apps.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    "Install sandboxed .stuffapp web bundles or wrap installed Android apps for this profile.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { bundlePicker.launch(arrayOf("*/*")) }) {
                        Text("Install .stuffapp")
                    }
                    OutlinedButton(onClick = { showApkPicker = true }) {
                        Text("Wrap APK")
                    }
                }
                installed.forEach { rec ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(rec.manifest.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "${rec.manifest.kind.uppercase()} · ${rec.sha256.take(12)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row {
                            TextButton(onClick = { MiniAppWindowLauncher.launch(context, rec.manifest.id) }) {
                                Text("Open")
                            }
                            TextButton(onClick = {
                                StuffSideloadStore.uninstall(context, rec.manifest.id)
                                refresh()
                            }) {
                                Text("Uninstall", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }

    pendingBundle?.let { (bytes, manifest, sha256) ->
        AlertDialog(
            onDismissRequest = { pendingBundle = null },
            title = { Text("Install ${manifest.name}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ID: ${manifest.id} · v${manifest.version}", style = MaterialTheme.typography.bodySmall)
                    Text("SHA-256: ${sha256.take(24)}...", style = MaterialTheme.typography.bodySmall)
                    if (!manifest.isSigned) {
                        Text(
                            "Warning: this bundle is unsigned. Verify the SHA-256 fingerprint before installing.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    val capList = manifest.capabilities.joinToString().ifBlank { "none" }
                    Text("Capabilities: $capList", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val res = StuffSideloadStore.installWebBundle(context, bytes.inputStream())
                    pendingBundle = null
                    res.onSuccess {
                        Toast.makeText(context, "Installed ${it.manifest.name}", Toast.LENGTH_SHORT).show()
                        refresh()
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Install failed", Toast.LENGTH_LONG).show()
                    }
                }) { Text("Install") }
            },
            dismissButton = {
                TextButton(onClick = { pendingBundle = null }) { Text("Cancel") }
            }
        )
    }

    if (showApkPicker) {
        val pm = context.packageManager
        val userApps = remember(context) {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(intent, 0)
                .mapNotNull { ri ->
                    val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == context.packageName) return@mapNotNull null
                    val ai = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: return@mapNotNull null
                    if ((ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0) return@mapNotNull null
                    pkg to ri.loadLabel(pm).toString()
                }
                .distinctBy { it.first }
                .sortedBy { it.second.lowercase() }
        }
        AlertDialog(
            onDismissRequest = { showApkPicker = false },
            title = { Text("Wrap installed app") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(userApps, key = { it.first }) { (pkg, label) ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showApkPicker = false
                                    StuffSideloadStore.wrapInstalledApk(context, pkg, label)
                                        .onSuccess {
                                            Toast.makeText(context, "Wrapped $label", Toast.LENGTH_SHORT).show()
                                            refresh()
                                        }
                                        .onFailure {
                                            Toast.makeText(context, it.message ?: "Failed", Toast.LENGTH_SHORT).show()
                                        }
                                }
                                .padding(vertical = 10.dp)
                        ) {
                            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(pkg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showApkPicker = false }) { Text("Close") }
            }
        )
    }
}
