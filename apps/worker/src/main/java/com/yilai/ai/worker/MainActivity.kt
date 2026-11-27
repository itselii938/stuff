package com.yilai.ai.worker

import android.Manifest
import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.yilai.ai.worker.chat.ChatJobs
import com.yilai.ai.worker.ui.theme.WorkerTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Settings, permissions dashboard, and daemon status screen for the AI Worker daemon.
 */
open class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settings = WorkerSettings(this)
        if (settings.lastRefusedCaller == "com.android.shell") {
            settings.lastRefusedCaller = null
        }
        WorkerDaemonService.start(this)

        setContent {
            WorkerTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    WorkerScreen(settings, ::isOnline, Modifier.padding(innerPadding))
                }
            }
        }
    }

    private fun isOnline(): Boolean {
        val manager = getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkerScreen(settings: WorkerSettings, online: () -> Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    var hasKey by remember { mutableStateOf(settings.apiKey != null) }
    var isOnline by remember { mutableStateOf(online()) }
    var outcome by remember { mutableStateOf(ChatJobs.lastOutcome) }
    var refused by remember { mutableStateOf(settings.lastRefusedCaller) }
    var keyInput by remember { mutableStateOf("") }
    var aliasInput by remember { mutableStateOf(settings.deviceAlias) }
    var lastCmd by remember { mutableStateOf(settings.lastCommandSummary) }
    var testFeedback by remember { mutableStateOf<String?>(null) }
    var refreshTick by remember { mutableIntStateOf(0) }

    val pm = context.getSystemService(PowerManager::class.java)
    val nm = context.getSystemService(NotificationManager::class.java)
    val dpm = context.getSystemService(DevicePolicyManager::class.java)

    val multiPermLauncher = com.yilai.stuff.core.rememberStuffMultiplePermissionsLauncher("worker") {
        refreshTick++
        WorkerDaemonService.start(context)
    }

    var isBatteryOptIgnored by remember(refreshTick) {
        mutableStateOf(pm?.isIgnoringBatteryOptimizations(context.packageName) == true)
    }
    var hasFineLocation by remember(refreshTick) {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasBgLocation by remember(refreshTick) {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
            } else true
        )
    }
    var hasPhonePerms by remember(refreshTick) {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasDataPerms by remember(refreshTick) {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasBtPerms by remember(refreshTick) {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED
            } else true
        )
    }
    var peerHostingEnabled by remember { mutableStateOf(settings.peerHostingEnabled) }
    val peerState by WorkerDaemonService.peerState.collectAsState()
    var hasWriteSettings by remember(refreshTick) {
        mutableStateOf(Settings.System.canWrite(context))
    }
    var hasNotifListener by remember(refreshTick) {
        mutableStateOf(WorkerNotificationListenerService.isEnabled(context))
    }
    var hasDndPolicy by remember(refreshTick) {
        mutableStateOf(nm?.isNotificationPolicyAccessGranted == true)
    }
    var hasDeviceAdmin by remember(refreshTick) {
        mutableStateOf(dpm?.isAdminActive(WorkerDeviceAdminReceiver.componentName(context)) == true)
    }
    var hasOverlayPerm by remember(refreshTick) {
        mutableStateOf(Settings.canDrawOverlays(context))
    }
    var hasAccessibilityPerm by remember(refreshTick) {
        mutableStateOf(WorkerAccessibilityService.isEnabled(context))
    }
    var hasFullCommsWrite by remember(refreshTick) {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasInstallPkgPerm by remember(refreshTick) {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()
        )
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && settings.peerHostingEnabled && !hasBtPerms) {
            multiPermLauncher.launch(
                arrayOf(
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_ADVERTISE,
                )
            )
        }
        while (true) {
            isOnline = online()
            outcome = ChatJobs.lastOutcome
            refused = settings.lastRefusedCaller?.takeIf { it != "com.android.shell" }
            lastCmd = settings.lastCommandSummary
            hasKey = settings.apiKey != null
            refreshTick++
            delay(2_000)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("AI Worker Daemon", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

        // Device identity card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Device Identity", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("System Model: ${settings.systemDeviceName}", style = MaterialTheme.typography.bodyMedium)
                Text("Unique ID: ${settings.deviceId}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                TextField(
                    value = aliasInput,
                    onValueChange = {
                        aliasInput = it
                        settings.deviceAlias = it
                    },
                    label = { Text("Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Account & Connection card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Account Sync & Network", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                val user = settings.username
                if (!user.isNullOrEmpty() && settings.accountToken != null) {
                    Text("Linked Account: $user", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                } else {
                    Text("Account: Open ShallowSeek to automatically link", style = MaterialTheme.typography.bodyMedium)
                }
                Text("Status: ${if (isOnline) "Online" else "Offline"}", style = MaterialTheme.typography.bodyMedium)
                outcome.takeIf { it.isNotBlank() }?.let {
                    Text("Last Turn: $it", style = MaterialTheme.typography.bodySmall)
                }
                lastCmd?.let {
                    Text("Last Action: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                }
            }
        }

        // BLE Peer Model Hosting card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Peer Model Hosting (BLE)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Allow other devices on your same account to run your local models offline over Bluetooth.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = peerHostingEnabled,
                        onCheckedChange = { enabled ->
                            peerHostingEnabled = enabled
                            settings.peerHostingEnabled = enabled
                            WorkerDaemonService.refreshPeer(context)
                        },
                    )
                }
                Text(
                    "Status: ${peerState.statusMessage}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (peerState.isAdvertising || peerState.connectedBridges > 0) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                if (peerState.installedModelNames.isNotEmpty()) {
                    Text(
                        "Shared Models (${peerState.installedModelCount}): ${peerState.installedModelNames.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (peerState.connectedBridges > 0) {
                    Text(
                        "Connected BLE Bridges: ${peerState.connectedBridges}" +
                            (if (peerState.isBusy) " · Running inference (${peerState.activeModelId.orEmpty()})" else ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (!hasBtPerms && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    OutlinedButton(
                        onClick = {
                            multiPermLauncher.launch(
                                arrayOf(
                                    Manifest.permission.BLUETOOTH_CONNECT,
                                    Manifest.permission.BLUETOOTH_SCAN,
                                    Manifest.permission.BLUETOOTH_ADVERTISE,
                                )
                            )
                        }
                    ) {
                        Text("Grant Bluetooth Advertise & Connect")
                    }
                }
            }
        }

        // Sensitive & Special Permissions Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Sensitive & Background Permissions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Grant these once so AI Worker can execute background hardware, location, settings, notification, and call actions.",
                    style = MaterialTheme.typography.bodySmall
                )

                PermissionRow(
                    title = "Location (Real-Time + Background)",
                    granted = hasFineLocation && hasBgLocation,
                    statusLabel = when {
                        hasFineLocation && hasBgLocation -> "Granted (Always)"
                        hasFineLocation -> "Foreground only (Tap for Always)"
                        else -> "Not granted"
                    },
                    onClick = {
                        if (!hasFineLocation) {
                            multiPermLauncher.launch(
                                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                            )
                        } else if (!hasBgLocation && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            multiPermLauncher.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                        }
                    }
                )

                PermissionRow(
                    title = "Phone Call Control (Answer / Reject)",
                    granted = hasPhonePerms,
                    statusLabel = if (hasPhonePerms) "Granted" else "Tap to grant",
                    onClick = {
                        val perms = mutableListOf(
                            Manifest.permission.ANSWER_PHONE_CALLS,
                            Manifest.permission.READ_PHONE_STATE,
                            Manifest.permission.CAMERA,
                        )
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            perms.add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        multiPermLauncher.launch(perms.toTypedArray())
                    }
                )

                PermissionRow(
                    title = "Personal Data (SMS, Calls, Contacts, Calendar)",
                    granted = hasDataPerms,
                    statusLabel = if (hasDataPerms) "Granted" else "Tap to grant",
                    onClick = {
                        multiPermLauncher.launch(
                            arrayOf(
                                Manifest.permission.READ_SMS,
                                Manifest.permission.READ_CALL_LOG,
                                Manifest.permission.READ_CONTACTS,
                                Manifest.permission.READ_CALENDAR,
                            )
                        )
                    }
                )

                PermissionRow(
                    title = "Bluetooth Control & BLE Peer Hosting",
                    granted = hasBtPerms,
                    statusLabel = if (hasBtPerms) "Granted" else "Tap to grant",
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            multiPermLauncher.launch(
                                arrayOf(
                                    Manifest.permission.BLUETOOTH_CONNECT,
                                    Manifest.permission.BLUETOOTH_SCAN,
                                    Manifest.permission.BLUETOOTH_ADVERTISE,
                                )
                            )
                        }
                    }
                )

                PermissionRow(
                    title = "Modify System Settings (Brightness)",
                    granted = hasWriteSettings,
                    statusLabel = if (hasWriteSettings) "Allowed" else "Tap to enable",
                    onClick = {
                        val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                        runCatching { context.startActivity(intent) }
                    }
                )

                PermissionRow(
                    title = "Wi-Fi Control (Special App Access)",
                    granted = true,
                    statusLabel = "Open Special Access",
                    onClick = {
                        val wifiCtrlIntent = Intent("android.settings.WIFI_CONTROL_SETTINGS").apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                        runCatching { context.startActivity(wifiCtrlIntent) }.onFailure {
                            val fallback = Intent("android.settings.WIFI_CONTROL_SETTINGS")
                            runCatching { context.startActivity(fallback) }.onFailure {
                                val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                }
                                runCatching { context.startActivity(appDetails) }
                            }
                        }
                    }
                )

                PermissionRow(
                    title = "Notifications & Media Listener",
                    granted = hasNotifListener,
                    statusLabel = if (hasNotifListener) "Enabled" else "Tap to enable",
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        }
                    }
                )

                PermissionRow(
                    title = "Do Not Disturb Control",
                    granted = hasDndPolicy,
                    statusLabel = if (hasDndPolicy) "Allowed" else "Tap to enable",
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                        }
                    }
                )

                PermissionRow(
                    title = "Device Admin (Screen Lock)",
                    granted = hasDeviceAdmin,
                    statusLabel = if (hasDeviceAdmin) "Active" else "Tap to activate",
                    onClick = {
                        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, WorkerDeviceAdminReceiver.componentName(context))
                            putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Allows AI Worker to lock your screen on demand.")
                        }
                        runCatching { context.startActivity(intent) }
                    }
                )

                PermissionRow(
                    title = "Display Over Other Apps (Background Clipboard & Activity)",
                    granted = hasOverlayPerm,
                    statusLabel = if (hasOverlayPerm) "Allowed" else "Tap to allow",
                    onClick = {
                        val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                        runCatching { context.startActivity(intent) }
                    }
                )

                PermissionRow(
                    title = "Accessibility Service (Screen Read, Tap, Screenshot, Lock)",
                    granted = hasAccessibilityPerm,
                    statusLabel = if (hasAccessibilityPerm) "Enabled" else "Tap to enable",
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }
                    }
                )

                PermissionRow(
                    title = "Actions & Media (Call Place, Send SMS, Write Calendar, Photos)",
                    granted = hasFullCommsWrite,
                    statusLabel = if (hasFullCommsWrite) "Granted" else "Tap to grant",
                    onClick = {
                        multiPermLauncher.launch(
                            arrayOf(
                                Manifest.permission.CALL_PHONE,
                                Manifest.permission.SEND_SMS,
                                Manifest.permission.WRITE_CALENDAR,
                                Manifest.permission.READ_MEDIA_IMAGES,
                            )
                        )
                    }
                )

                PermissionRow(
                    title = "App Updates (Install APKs)",
                    granted = hasInstallPkgPerm,
                    statusLabel = if (hasInstallPkgPerm) "Allowed" else "Tap to allow",
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                                data = Uri.parse("package:${context.packageName}")
                            }
                            runCatching { context.startActivity(intent) }
                        }
                    }
                )

                PermissionRow(
                    title = "Unrestricted Battery (Always-On)",
                    granted = isBatteryOptIgnored,
                    statusLabel = if (isBatteryOptIgnored) "Unrestricted" else "Tap to disable opt",
                    onClick = {
                        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                        runCatching { context.startActivity(intent) }
                    }
                )
            }
        }

        // API Key card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("DeepSeek API Key (Synced with Account)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    if (hasKey) "Key is configured and synced with your account devices." else "No key configured. You can set one below or in ShallowSeek.",
                    style = MaterialTheme.typography.bodySmall
                )

                OutlinedTextField(
                    value = keyInput,
                    onValueChange = { keyInput = it },
                    label = { Text("DeepSeek API key") },
                    placeholder = { Text("sk-…") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        enabled = keyInput.isNotBlank(),
                        onClick = {
                            settings.apiKey = keyInput
                            keyInput = ""
                            hasKey = true
                        },
                    ) { Text("Save & Sync") }
                    OutlinedButton(
                        enabled = hasKey,
                        onClick = {
                            settings.apiKey = null
                            hasKey = false
                        },
                    ) { Text("Clear key") }
                }
            }
        }

        // Local command testing card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Test Deep Actions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val actions = listOf(
                        "Ping" to ("ping" to ""),
                        "Permissions" to ("permissions" to ""),
                        "Battery" to ("battery" to ""),
                        "Network" to ("network" to ""),
                        "Sensors" to ("sensors" to "all"),
                        "Stats (RAM)" to ("stats" to ""),
                        "Location" to ("location" to ""),
                        "Flashlight Toggle" to ("flashlight" to "toggle"),
                        "Torch Pattern" to ("flashlight" to "seq:300,150,300,150"),
                        "Vibrate Pattern" to ("vibrate" to "seq:250,150,250"),
                        "Tone Chime" to ("tone" to "chime"),
                        "Volume Status" to ("volume" to "status"),
                        "Clipboard Read" to ("clipboard_get" to ""),
                        "UI Tree" to ("ui_tree" to ""),
                        "Screenshot OCR" to ("screenshot" to ""),
                        "Notifications" to ("notifications" to "recent"),
                        "Stop All" to ("stop_all" to ""),
                    )
                    actions.forEach { (label, pair) ->
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    testFeedback = DeviceActionExecutor.execute(context, pair.first, pair.second)
                                }
                            }
                        ) { Text(label) }
                    }
                }
                testFeedback?.let {
                    HorizontalDivider(color = DividerDefaults.color)
                    Text("Result: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        refused?.let {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Turned away a call from \"$it\". Only the AI app (same signing key) is allowed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(onClick = {
                    settings.lastRefusedCaller = null
                    refused = null
                }) {
                    Text("Dismiss")
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    granted: Boolean,
    statusLabel: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                statusLabel,
                style = MaterialTheme.typography.bodySmall,
                color = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
            )
        }
        OutlinedButton(onClick = onClick) {
            Text(if (granted) "Manage" else "Grant")
        }
    }
}
