package com.eli.appstore.ui.screens

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.eli.appstore.R
import com.yilai.stuff.core.MiniAppRegistry
import com.yilai.stuff.core.MiniAppWindowLauncher
import com.yilai.stuff.core.StuffPopup
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.core.sideload.SideloadedAppRecord
import com.yilai.stuff.core.sideload.StuffSideloadApkInstaller
import com.yilai.stuff.core.sideload.StuffSideloadManifest
import com.yilai.stuff.core.sideload.StuffSideloadStore
import com.yilai.stuff.core.sideload.StuffSideloadVerifier
import com.yilai.stuff.kit.StuffSectionLabel
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_STUFFAPP_BYTES = 25L * 1024 * 1024

private fun readStreamCapped(input: InputStream, maxBytes: Long): ByteArray {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    var total = 0L
    while (true) {
        val read = input.read(buf)
        if (read < 0) break
        total += read
        if (total > maxBytes) error("Bundle exceeds ${maxBytes / (1024 * 1024)} MB limit")
        out.write(buf, 0, read)
    }
    return out.toByteArray()
}

/**
 * Sideload tab of the store: install local `.stuffapp` bundles, wrap installed APKs, and manage
 * what is already sideloaded. Lives here rather than in Storage because installing an app is a
 * store action, not a cleanup one.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SideloadTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val allowed = remember(context) { StuffSideloadStore.isAllowedForActiveProfile(context) }
    var installed by remember(context) { mutableStateOf(StuffSideloadStore.listInstalled(context)) }
    var pendingBundle by remember { mutableStateOf<Triple<ByteArray, StuffSideloadManifest, String>?>(null) }
    var pendingUninstall by remember { mutableStateOf<SideloadedAppRecord?>(null) }
    var showApkPicker by remember { mutableStateOf(false) }

    fun refresh() {
        installed = StuffSideloadStore.listInstalled(context)
        MiniAppRegistry.syncSideloaded(context, R.mipmap.ic_miniapp_appstore)
    }

    val bundlePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val readResult = withContext(Dispatchers.IO) {
                runCatching {
                    val stream = context.contentResolver.openInputStream(uri) ?: error("Could not read bundle")
                    stream.use { readStreamCapped(it, MAX_STUFFAPP_BYTES) }
                }
            }
            val bytes = readResult.getOrElse { err ->
                Toast.makeText(context, err.message ?: "Could not read bundle", Toast.LENGTH_LONG).show()
                return@launch
            }
            val inspected = withContext(Dispatchers.IO) { StuffSideloadStore.inspectBundle(bytes) }
            if (inspected == null) {
                Toast.makeText(context, "Invalid .stuffapp bundle (missing manifest.json)", Toast.LENGTH_LONG).show()
                return@launch
            }
            pendingBundle = Triple(bytes, inspected.first, inspected.second)
        }
    }

    val apkPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result: Result<SideloadedAppRecord> = withContext(Dispatchers.IO) {
                runCatching {
                    val input = context.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("Could not read that file")
                    input.use { StuffSideloadStore.importApkStream(context, it).getOrThrow() }
                }
            }
            result.onSuccess { rec ->
                refresh()
                val copy = StuffSideloadStore.apkCopyFor(rec)
                if (copy != null) installApkCopy(context, copy, rec.manifest.packageName, rec.manifest.name)
            }.onFailure { err ->
                Toast.makeText(context, err.message ?: "Could not import APK", Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StuffSectionLabel("Sideload")

        Card(
            shape = StuffRadii.mediumShape,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(onClick = { bundlePicker.launch(arrayOf("*/*")) }) {
                            Text("Install .stuffapp")
                        }
                        OutlinedButton(onClick = {
                            apkPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream"))
                        }) {
                            Text("Install APK")
                        }
                        OutlinedButton(onClick = { showApkPicker = true }) {
                            Text("Wrap APK")
                        }
                    }
                    Text(
                        "Installed bundles and wrapped APKs are copied into Stuff's own storage. A wrapped APK still needs its system install to run; if that is removed, opening the app reinstalls it from Stuff's copy.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (!allowed) return@Column

        if (installed.isEmpty()) {
            Card(
                shape = StuffRadii.mediumShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Nothing sideloaded yet", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text(
                        "Installed bundles and wrapped apps show up in the app drawer like any other mini-app.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            StuffSectionLabel("Installed")
            installed.forEach { rec ->
                SideloadedAppCard(
                    record = rec,
                    onOpen = { MiniAppWindowLauncher.launch(context, rec.manifest.id) },
                    onUninstall = { pendingUninstall = rec }
                )
            }
        }
    }

    pendingBundle?.let { (bytes, manifest, sha256) ->
        StuffPopup(
            onDismissRequest = { pendingBundle = null },
            title = "Install ${manifest.name}?",
            primaryLabel = "Install",
            onPrimaryClick = {
                pendingBundle = null
                scope.launch {
                    val res = withContext(Dispatchers.IO) {
                        StuffSideloadStore.installWebBundleBytes(context, bytes)
                    }
                    res.onSuccess {
                        Toast.makeText(context, "Installed ${it.manifest.name}", Toast.LENGTH_SHORT).show()
                        refresh()
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Install failed", Toast.LENGTH_LONG).show()
                    }
                }
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { pendingBundle = null },
        ) {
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
    }

    pendingUninstall?.let { rec ->
        StuffPopup(
            onDismissRequest = { pendingUninstall = null },
            title = "Uninstall ${rec.manifest.name}?",
            message = "This removes the sideloaded app and its local files from this profile.",
            primaryLabel = "Uninstall",
            destructive = true,
            onPrimaryClick = {
                pendingUninstall = null
                StuffSideloadStore.uninstall(context, rec.manifest.id)
                refresh()
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { pendingUninstall = null },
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
        StuffPopup(
            onDismissRequest = { showApkPicker = false },
            title = "Wrap installed app",
            secondaryLabel = "Close",
            onSecondaryClick = { showApkPicker = false },
            scrollableContent = false,
        ) {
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
        }
    }
}

@Composable
private fun SideloadedAppCard(
    record: SideloadedAppRecord,
    onOpen: () -> Unit,
    onUninstall: () -> Unit
) {
    Card(
        shape = StuffRadii.mediumShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(record.manifest.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text(
                        "${record.manifest.kind.uppercase()} · ${record.sha256.take(12)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            HorizontalDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onOpen) { Text("Open") }
                TextButton(onClick = onUninstall) {
                    Text("Uninstall", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

/** Kicks off the system install prompt for a copy that lives inside Stuff's storage. */
private fun installApkCopy(context: Context, apkCopy: File, packageName: String, label: String) {
    if (StuffSideloadVerifier.installedApkCertSha256(context, packageName) != null) {
        Toast.makeText(context, "$label is already installed", Toast.LENGTH_SHORT).show()
        return
    }
    if (!StuffSideloadApkInstaller.canInstall(context)) {
        Toast.makeText(context, "Allow Stuff to install unknown apps, then try again", Toast.LENGTH_LONG).show()
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        return
    }
    StuffSideloadApkInstaller.install(context, apkCopy, packageName).onFailure { err ->
        Toast.makeText(context, "Could not install $label: ${err.message}", Toast.LENGTH_LONG).show()
    }
}
