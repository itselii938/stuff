package com.eli.appstore.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.eli.appstore.ui.MainViewModel
import com.eli.appstore.ui.components.CommandAppItem
import com.eli.appstore.utils.LocalShell
import com.eli.appstore.utils.PackageInspection
import com.eli.appstore.utils.PackageInspector
import com.eli.appstore.utils.ShizukuHelper
import com.yilai.stuff.core.StuffFloatingSearchBar
import com.yilai.stuff.core.StuffGlassHost
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku

private enum class AppFilter(val label: String) {
    ALL("All"),
    YILAI("伊莱"),
    USER("Other Apps"),
    DISABLED("Frozen")
}

private fun isYilaiPackage(pkg: String): Boolean =
    pkg.startsWith("com.yilai.") || pkg.startsWith("com.eli.")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CommandsScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val installedApps by viewModel.installedApps.collectAsState()
    val isDeviceOwner by viewModel.isDeviceOwner.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()

    var shizukuAlive by remember { mutableStateOf(ShizukuHelper.isBinderAlive()) }
    var shizukuGranted by remember { mutableStateOf(ShizukuHelper.hasPermission()) }
    var showPrivilegesHelp by remember { mutableStateOf(false) }
    var showTerminal by remember { mutableStateOf(false) }
    var terminalInput by remember { mutableStateOf("") }
    var terminalLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var isRunningShell by remember { mutableStateOf(false) }

    var pingResult by remember { mutableStateOf<String?>(null) }
    var deviceHealth by remember { mutableStateOf<com.eli.appstore.utils.DeviceHealthSnapshot?>(null) }
    var activeFilter by remember { mutableStateOf(AppFilter.USER) }
    var inspectedPkg by remember { mutableStateOf<PackageInspection?>(null) }
    var confirmClearPkg by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        val permListener = Shizuku.OnRequestPermissionResultListener { _, grantResult ->
            shizukuAlive = ShizukuHelper.isBinderAlive()
            shizukuGranted = grantResult == android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        val binderListener = Shizuku.OnBinderReceivedListener {
            shizukuAlive = true
            shizukuGranted = ShizukuHelper.hasPermission()
        }
        val deadListener = Shizuku.OnBinderDeadListener {
            shizukuAlive = false
            shizukuGranted = false
        }
        try {
            Shizuku.addRequestPermissionResultListener(permListener)
            Shizuku.addBinderReceivedListenerSticky(binderListener)
            Shizuku.addBinderDeadListener(deadListener)
        } catch (_: Throwable) {}
        onDispose {
            try {
                Shizuku.removeRequestPermissionResultListener(permListener)
                Shizuku.removeBinderReceivedListener(binderListener)
                Shizuku.removeBinderDeadListener(deadListener)
            } catch (_: Throwable) {}
        }
    }

    LaunchedEffect(Unit) {
        viewModel.checkAdminStatus(context)
        viewModel.fetchInstalledApps(context)
        shizukuAlive = ShizukuHelper.isBinderAlive()
        shizukuGranted = ShizukuHelper.hasPermission()
    }

    val hasPrivileged = shizukuGranted || isDeviceOwner

    val filteredApps = remember(installedApps, searchQuery, activeFilter) {
        installedApps.filter { app ->
            val pkg = app.packageInfo.packageName
            val matchesFilter = when (activeFilter) {
                AppFilter.ALL -> true
                AppFilter.USER -> !isYilaiPackage(pkg)
                AppFilter.YILAI -> isYilaiPackage(pkg)
                AppFilter.DISABLED -> !app.isEnabled
            }
            val matchesQuery = searchQuery.isBlank() ||
                app.label.contains(searchQuery, ignoreCase = true) ||
                pkg.contains(searchQuery, ignoreCase = true)
            matchesFilter && matchesQuery
        }.sortedBy { it.label.lowercase() }
    }

    val topInset = androidx.compose.foundation.layout.WindowInsets.statusBars
        .asPaddingValues().calculateTopPadding()
    val bottomInset = androidx.compose.foundation.layout.WindowInsets.navigationBars
        .asPaddingValues().calculateBottomPadding()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0)
    ) { _ ->
        StuffGlassHost(
            modifier = Modifier.fillMaxSize(),
            overlay = {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    StuffFloatingSearchBar(
                        query = searchQuery,
                        onQueryChange = { viewModel.onSearchQueryChange(it) },
                        placeholder = "Search apps"
                    )
                }
            }
        ) { sourceModifier ->
            LazyColumn(
                modifier = sourceModifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                contentPadding = PaddingValues(top = topInset + 72.dp, bottom = bottomInset + 32.dp)
            ) {
                item {
                    Text(
                        text = "Commands",
                        style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Apps and device actions",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(18.dp))

                    // --- Quick Device & Store Commands ---
                    Text(
                        text = "QUICK COMMANDS",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        maxItemsInEachRow = 3
                    ) {
                        QuickCommandChip("Device Health", Icons.Default.HealthAndSafety) {
                            deviceHealth = com.eli.appstore.utils.DeviceDiagnostics.collectHealthSnapshot(context)
                        }
                        QuickCommandChip("Ping Server", Icons.Default.NetworkCheck) {
                            pingResult = "Pinging..."
                            viewModel.pingOtaServer(context) { pingResult = it }
                        }
                        QuickCommandChip("Refresh Packages", Icons.Default.Refresh) {
                            viewModel.fetchInstalledApps(context)
                            Toast.makeText(context, "Refreshing installed packages...", Toast.LENGTH_SHORT).show()
                        }
                        QuickCommandChip("Clear Cache", Icons.Default.CleaningServices) {
                            viewModel.clearApkCaches(context) {
                                Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }

                    if (pingResult != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "OTA Server: $pingResult",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // --- System Settings Shortcuts ---
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        maxItemsInEachRow = 3
                    ) {
                        QuickCommandChip("Dev Options", Icons.Default.DeveloperMode) {
                            openSettingsSafe(context, Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                        }
                        QuickCommandChip("Notifications", Icons.Default.Notifications) {
                            openSettingsSafe(context, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                        }
                        QuickCommandChip("Accessibility", Icons.Default.AccessibilityNew) {
                            openSettingsSafe(context, Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        }
                        QuickCommandChip("Unknown Apps", Icons.Default.InstallMobile) {
                            try {
                                context.startActivity(
                                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                                )
                            } catch (_: Exception) {
                                openSettingsSafe(context, Settings.ACTION_SECURITY_SETTINGS)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // --- Privileged Backend Card (Shizuku + Device Owner) ---
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (hasPrivileged) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            }
                        ),
                        border = androidx.compose.foundation.BorderStroke(
                            0.5.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                        )
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (hasPrivileged) Icons.Default.Shield else Icons.Default.Terminal,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = when {
                                            shizukuGranted -> "Shizuku Active"
                                            isDeviceOwner -> "Device Owner Active"
                                            shizukuAlive -> "Shizuku Ready"
                                            else -> "Standard mode"
                                        },
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (hasPrivileged) {
                                            "Freeze, Force Stop, Clear Data, Silent Uninstall & Shell enabled"
                                        } else {
                                            "Freeze and silent uninstall need Shizuku."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (shizukuAlive && !shizukuGranted) {
                                    Button(
                                        onClick = { ShizukuHelper.requestPermission() },
                                        shape = RoundedCornerShape(50.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                    ) {
                                        Text("Grant", style = MaterialTheme.typography.labelSmall)
                                    }
                                } else {
                                    IconButton(onClick = { showPrivilegesHelp = !showPrivilegesHelp }) {
                                        Icon(
                                            imageVector = if (showPrivilegesHelp) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            contentDescription = "Details"
                                        )
                                    }
                                }
                            }

                            AnimatedVisibility(visible = showPrivilegesHelp) {
                                Column(modifier = Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "Start Shizuku over wireless debugging, then tap Grant.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "Or make Stuff device owner:",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Surface(
                                        color = Color.Black.copy(alpha = 0.45f),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "adb shell dpm set-device-owner com.yilai.appstore/com.eli.appstore.utils.DeviceAdminReceiver",
                                            modifier = Modifier.padding(10.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { showTerminal = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Terminal")
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // --- App Filter Chips ---
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        AppFilter.entries.forEach { filter ->
                            FilterChip(
                                selected = activeFilter == filter,
                                onClick = { activeFilter = filter },
                                label = { Text(filter.label) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (filteredApps.isEmpty()) "No apps here" else "${filteredApps.size} apps",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }

                items(filteredApps, key = { it.packageInfo.packageName }) { app ->
                    CommandAppItem(
                        app = app,
                        hasPrivilegedAccess = hasPrivileged,
                        hasShizuku = shizukuGranted
                    ) { action, packageName ->
                        when (action) {
                            "launch" -> {
                                val launch = context.packageManager.getLaunchIntentForPackage(packageName)
                                if (launch != null) {
                                    context.startActivity(launch)
                                } else {
                                    Toast.makeText(context, "No launchable activity", Toast.LENGTH_SHORT).show()
                                }
                            }
                            "info" -> {
                                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.parse("package:$packageName")
                                }
                                context.startActivity(intent)
                            }
                            "inspect" -> {
                                scope.launch {
                                    inspectedPkg = PackageInspector.inspect(context, packageName)
                                }
                            }
                            "export" -> {
                                Toast.makeText(context, "Exporting APK...", Toast.LENGTH_SHORT).show()
                                scope.launch {
                                    val ok = PackageInspector.exportAndShareApk(context, packageName)
                                    if (!ok) {
                                        Toast.makeText(context, "Failed to export APK", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                            "enable" -> viewModel.setPackageState(context, packageName, true) {
                                Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
                            }
                            "disable" -> viewModel.setPackageState(context, packageName, false) {
                                Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
                            }
                            "force_stop" -> viewModel.forceStopPackage(context, packageName) {
                                Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
                            }
                            "clear_data" -> confirmClearPkg = packageName
                            "uninstall" -> viewModel.uninstallPackageCommand(context, packageName) {
                                Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }

    if (showTerminal) {
        TerminalWindow(
            lines = terminalLines,
            input = terminalInput,
            running = isRunningShell,
            privileged = shizukuGranted,
            onInputChange = { terminalInput = it },
            onRun = { raw ->
                val cmd = raw.trim()
                if (cmd.isNotEmpty() && !isRunningShell) {
                    isRunningShell = true
                    terminalLines = terminalLines + "$ $cmd"
                    terminalInput = ""
                    scope.launch {
                        val lowerCmd = cmd.lowercase()
                        val res = when {
                            lowerCmd == "install-python" -> {
                                val msg = com.eli.appstore.utils.PythonRuntimeManager.installPython(context) { status ->
                                    terminalLines = terminalLines + status
                                }
                                com.eli.appstore.utils.ShellResult(0, msg, "")
                            }
                            lowerCmd == "python" || lowerCmd == "python3" || lowerCmd == "py" ||
                                lowerCmd.startsWith("python ") || lowerCmd.startsWith("python3 ") || lowerCmd.startsWith("py ") -> {
                                com.eli.appstore.utils.PythonRuntimeManager.runPythonCommand(context, cmd)
                            }
                            ShizukuHelper.hasPermission() -> ShizukuHelper.runShell(cmd)
                            else -> LocalShell.run(cmd)
                        }
                        val body = res.combined.trim().take(12000)
                        terminalLines = terminalLines + buildList {
                            if (body.isNotEmpty()) add(body)
                            add("[exit ${res.exitCode}]")
                        }
                        isRunningShell = false
                    }
                }
            },
            onClear = { terminalLines = emptyList() },
            onDismiss = { showTerminal = false }
        )
    }

    // Clear Data Confirmation Dialog
    confirmClearPkg?.let { pkg ->
        AlertDialog(
            onDismissRequest = { confirmClearPkg = null },
            title = { Text("Clear App Data?") },
            text = { Text("This will wipe all stored data and logins for $pkg.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearPkg = null
                    viewModel.clearPackageData(context, pkg) {
                        Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
                    }
                }) {
                    Text("Clear Data", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearPkg = null }) { Text("Cancel") }
            }
        )
    }

    // Device Health Dashboard Dialog
    deviceHealth?.let { health ->
        val usedRamMb = (health.ramTotalMb - health.ramAvailMb).coerceAtLeast(0L)
        val ramPct = if (health.ramTotalMb > 0L) (usedRamMb.toFloat() / health.ramTotalMb.toFloat()).coerceIn(0f, 1f) else 0f
        val usedStorageGb = (health.storageTotalGb - health.storageAvailGb).coerceAtLeast(0f)
        val storagePct = if (health.storageTotalGb > 0f) (usedStorageGb / health.storageTotalGb).coerceIn(0f, 1f) else 0f
        AlertDialog(
            onDismissRequest = { deviceHealth = null },
            title = { Text("Device Health") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(health.modelName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text("${health.androidVersion} • Patch ${health.securityPatch}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    HorizontalDivider()
                    Text(
                        "Battery: ${health.batteryPercent}%${if (health.batteryCharging) " (Charging)" else ""} • ${health.batteryHealth}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        "Temp: ${String.format(java.util.Locale.US, "%.1f°C", health.batteryTempC)} • ${health.batteryVoltageMv} mV • Thermal: ${health.thermalStatus}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "RAM: ${usedRamMb} MB / ${health.ramTotalMb} MB used${if (health.lowMemory) " (Low!)" else ""}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    LinearProgressIndicator(progress = { ramPct }, modifier = Modifier.fillMaxWidth())
                    Text(
                        "Storage: ${String.format(java.util.Locale.US, "%.1f", usedStorageGb)} GB / ${String.format(java.util.Locale.US, "%.1f", health.storageTotalGb)} GB (${String.format(java.util.Locale.US, "%.1f", health.storageAvailGb)} GB free)",
                        style = MaterialTheme.typography.bodySmall
                    )
                    LinearProgressIndicator(progress = { storagePct }, modifier = Modifier.fillMaxWidth())
                    Text(
                        "Uptime: ${String.format(java.util.Locale.US, "%.1f", health.uptimeHours)} hours",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    deviceHealth = com.eli.appstore.utils.DeviceDiagnostics.collectHealthSnapshot(context)
                }) { Text("Refresh") }
            },
            dismissButton = {
                TextButton(onClick = { deviceHealth = null }) { Text("Close") }
            }
        )
    }

    // Package Inspector Dialog
    inspectedPkg?.let { info ->
        AlertDialog(
            onDismissRequest = { inspectedPkg = null },
            title = { Text(info.label) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(info.packageName, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text("Version: ${info.versionName} (Build ${info.versionCode})", style = MaterialTheme.typography.bodySmall)
                    Text("SDK: min ${info.minSdk} / target ${info.targetSdk}", style = MaterialTheme.typography.bodySmall)
                    Text("APK Size: ${PackageInspection.formatSize(info.apkSizeBytes)}", style = MaterialTheme.typography.bodySmall)
                    Text("Installed: ${info.firstInstalled}", style = MaterialTheme.typography.bodySmall)
                    Text("Updated: ${info.lastUpdated}", style = MaterialTheme.typography.bodySmall)
                    Text("Cert SHA-256:", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                    Text(info.signingSha256, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                    if (info.permissions.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Permissions (${info.permissions.size}):", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                        info.permissions.take(25).forEach { perm ->
                            Text("• ${perm.removePrefix("android.permission.")}", fontSize = 11.sp)
                        }
                        if (info.permissions.size > 25) {
                            Text("...and ${info.permissions.size - 25} more", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Package Info", info.toSummaryText()))
                    Toast.makeText(context, "Copied package info", Toast.LENGTH_SHORT).show()
                }) {
                    Text("Copy Info")
                }
            },
            dismissButton = {
                TextButton(onClick = { inspectedPkg = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun QuickCommandChip(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    AssistChip(
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
        leadingIcon = {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
        },
        shape = RoundedCornerShape(14.dp)
    )
}

private fun openSettingsSafe(context: Context, action: String) {
    try {
        context.startActivity(Intent(action))
    } catch (_: Exception) {
        Toast.makeText(context, "Setting screen unavailable on this device", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun TerminalWindow(
    lines: List<String>,
    input: String,
    running: Boolean,
    privileged: Boolean,
    onInputChange: (String) -> Unit,
    onRun: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    val background = Color(0xFF0B0F0D)
    val promptColor = Color(0xFF7BE3A4)
    val textColor = Color(0xFFDCE7E0)
    val presets = remember {
        listOf(
            "install-python" to "install python",
            "python3 -c \"import sys; print(sys.version)\"" to "python3",
            "pm list packages -3" to "packages",
            "logcat -d -s StuffOta:* | tail -40" to "ota log",
            "ls -l /sdcard/Download" to "downloads",
            "df -h /data" to "disk"
        )
    }

    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) listState.animateScrollToItem(lines.lastIndex)
    }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = background) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .imePadding()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                ) {
                    Text(
                        text = "Terminal",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = textColor
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = when {
                            running -> "running"
                            privileged -> "shell"
                            else -> "app user"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (running) Color(0xFFF2C14E) else promptColor
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(onClick = onClear) {
                        Text("Clear", color = textColor.copy(alpha = 0.7f))
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = textColor.copy(alpha = 0.7f))
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.08f))
                )

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    if (lines.isEmpty()) {
                        item {
                            Text(
                                text = if (privileged) {
                                    "Runs as shell. pm, settings and app data are reachable."
                                } else {
                                    "Runs as the app's own user. Grant Shizuku for pm and settings."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = textColor.copy(alpha = 0.55f),
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 18.sp
                            )
                        }
                    }
                    items(lines) { line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (line.startsWith("$ ")) promptColor else textColor,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            modifier = Modifier.padding(vertical = 1.dp)
                        )
                    }
                }

                if (lines.isEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        presets.forEach { (command, label) ->
                            AssistChip(
                                onClick = { onInputChange(command) },
                                enabled = !running,
                                label = { Text(label, fontSize = 10.sp, maxLines = 1) },
                                colors = AssistChipDefaults.assistChipColors(
                                    labelColor = textColor.copy(alpha = 0.75f)
                                )
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = "$",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 14.sp,
                        color = promptColor
                    )
                    BasicTextField(
                        value = input,
                        onValueChange = onInputChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = textColor,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp
                        ),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(promptColor),
                        keyboardOptions = KeyboardOptions(
                            imeAction = ImeAction.Send,
                            keyboardType = KeyboardType.Ascii
                        ),
                        keyboardActions = KeyboardActions(onSend = { onRun(input) }),
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 8.dp)
                            .focusRequester(focusRequester)
                    )
                }
            }
        }
    }
}
