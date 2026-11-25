package com.eli.revenge.ui.screens

import android.Manifest
import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.eli.revenge.receiver.RevengeDeviceAdminReceiver
import com.eli.revenge.ui.liquidCard

@Composable
fun AdvancedPermissionsScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val dpm = remember { context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager }
    val nm = remember { context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager }
    val pm = remember { context.getSystemService(PowerManager::class.java) }
    val adminComponent = remember { ComponentName(context, RevengeDeviceAdminReceiver::class.java) }

    var writeSettingsGranted by remember { mutableStateOf(Settings.System.canWrite(context)) }
    var adminActive by remember { mutableStateOf(dpm.isAdminActive(adminComponent)) }
    var dndGranted by remember { mutableStateOf(nm.isNotificationPolicyAccessGranted) }
    var batteryIgnored by remember {
        mutableStateOf(pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false)
    }
    var fineLocationGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }

    // Refresh permissions whenever returning to this screen
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                writeSettingsGranted = Settings.System.canWrite(context)
                adminActive = dpm.isAdminActive(adminComponent)
                dndGranted = nm.isNotificationPolicyAccessGranted
                batteryIgnored = pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false
                fineLocationGranted = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(modifier = Modifier.padding(horizontal = 4.dp)) {
                Text("Advanced Permissions", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "High-level capabilities for remote security, sirens, and locking",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            PermissionCard(
                title = "Do Not Disturb (DND) Override",
                description = "Allows Revenge to bypass silent / DND mode so that emergency siren alarms can sound out loud.",
                isGranted = dndGranted,
                onGrant = {
                    val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                    context.startActivity(intent)
                }
            )
        }

        item {
            PermissionCard(
                title = "Device Admin Security",
                description = "Allows remote screen locking via the Remote Screen Lock command.",
                isGranted = adminActive,
                onGrant = {
                    val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                        putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
                        putExtra(
                            DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                            "Revenge requires admin privilege to allow remote security locking if lost or misplaced."
                        )
                    }
                    context.startActivity(intent)
                }
            )
        }

        item {
            PermissionCard(
                title = "System Settings (Brightness & Volume)",
                description = "Allows the app to automatically restore or increase screen brightness and audio volume when locating.",
                isGranted = writeSettingsGranted,
                onGrant = {
                    val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                        data = Uri.parse("package:${context.packageName}")
                    }
                    context.startActivity(intent)
                }
            )
        }

        item {
            PermissionCard(
                title = "Background Battery Optimization",
                description = "Prevents the OS from suspending the Receiver service during deep sleep.",
                isGranted = batteryIgnored,
                onGrant = {
                    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                        data = Uri.parse("package:${context.packageName}")
                    }
                    context.startActivity(intent)
                }
            )
        }

        item {
            PermissionCard(
                title = "High Accuracy GPS Location",
                description = "Required to accurately plot this device's position on the live map.",
                isGranted = fineLocationGranted,
                onGrant = {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${context.packageName}")
                    }
                    context.startActivity(intent)
                }
            )
        }
    }
}

@Composable
fun PermissionCard(
    title: String,
    description: String,
    isGranted: Boolean,
    onGrant: () -> Unit
) {
    Column(
        modifier = Modifier
            .liquidCard()
            .fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Surface(
                color = if (isGranted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
                shape = MaterialTheme.shapes.small
            ) {
                Text(
                    text = if (isGranted) "Granted" else "Missing",
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isGranted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(description, style = MaterialTheme.typography.bodySmall)
        Spacer(modifier = Modifier.height(14.dp))

        Button(
            onClick = onGrant,
            enabled = !isGranted,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isGranted) "Permission Enabled" else "Grant Permission")
        }
    }
}
