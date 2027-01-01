package com.yilai.ai.ui.settings

import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yilai.ai.worker.WorkerDaemonService
import com.yilai.ai.worker.WorkerDeviceAdminReceiver
import com.yilai.ai.worker.WorkerSettings

@Composable
fun WorkerDashboardDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { WorkerSettings(context) }
    var alias by remember { mutableStateOf(settings.deviceAlias) }
    var peerHosting by remember { mutableStateOf(settings.peerHostingEnabled) }

    val pm = remember { context.getSystemService(PowerManager::class.java) }
    val dpm = remember { context.getSystemService(DevicePolicyManager::class.java) }
    val nm = remember { context.getSystemService(NotificationManager::class.java) }
    val adminComponent = remember { ComponentName(context, WorkerDeviceAdminReceiver::class.java) }

    var batteryUnrestricted by remember {
        mutableStateOf(pm?.isIgnoringBatteryOptimizations(context.packageName) == true)
    }
    var adminActive by remember {
        mutableStateOf(dpm?.isAdminActive(adminComponent) == true)
    }
    var dndGranted by remember {
        mutableStateOf(nm?.isNotificationPolicyAccessGranted == true)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                batteryUnrestricted = pm?.isIgnoringBatteryOptimizations(context.packageName) == true
                adminActive = dpm?.isAdminActive(adminComponent) == true
                dndGranted = nm?.isNotificationPolicyAccessGranted == true
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    com.yilai.stuff.core.StuffPopup(
        onDismissRequest = onDismiss,
        title = "Background Worker (:worker)",
        primaryLabel = "Done",
        onPrimaryClick = {
            WorkerDaemonService.start(context)
            onDismiss()
        },
    ) {
                Text(
                    "Sensitive system services (Accessibility, Notifications, Device Admin, Boot) run isolated in :worker so closing ShallowFind never restarts them.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = alias,
                    onValueChange = { alias = it; settings.deviceAlias = it },
                    label = { Text("Device Alias") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("BLE Peer Hosting", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text("Allow your other devices to use local models", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = peerHosting,
                        onCheckedChange = {
                            peerHosting = it
                            settings.peerHostingEnabled = it
                            WorkerDaemonService.start(context)
                        }
                    )
                }

                HorizontalDivider()

                WorkerActionRow("Accessibility Service", "Screen reading & UI automation") {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
                WorkerActionRow("Notification Access", "Read & dismiss notifications") {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
                WorkerActionRow("Device Admin", if (adminActive) "Enabled" else "Lock screen control") {
                    val i = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                        .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(i) }
                }
                WorkerActionRow("Battery Unrestricted", if (batteryUnrestricted) "Granted" else "Recommended for always-on") {
                    val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                        .setData(Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(i) }
                }
        WorkerActionRow("Do Not Disturb Access", if (dndGranted) "Granted" else "Toggle DND") {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
}

@Composable
private fun WorkerActionRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedButton(onClick = onClick) { Text("Open") }
    }
}
