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
import androidx.compose.material.icons.rounded.*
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
import com.eli.appstore.data.VerifiedStoreRepository
import com.eli.appstore.domain.VerifiedAppEntry
import com.eli.appstore.domain.VerifiedCatalogDocument
import com.eli.appstore.ui.MainViewModel
import com.eli.appstore.ui.components.CommandAppItem
import com.eli.appstore.utils.LocalShell
import com.eli.appstore.utils.PackageInspection
import com.eli.appstore.utils.PackageInspector
import com.eli.appstore.utils.ShizukuHelper
import com.yilai.stuff.core.StuffFloatingPillRow
import com.yilai.stuff.core.StuffGlassSegmentTab
import com.yilai.stuff.core.StuffPopup
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.core.sideload.SideloadedAppRecord
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffSectionLabel
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku

private enum class AppFilter(val label: String) {
    ALL("All"),
    STUFF("Stuff"),
    USER("Other Apps"),
    DISABLED("Frozen")
}

private fun isStuffPackage(pkg: String): Boolean =
    pkg.startsWith("com.yilai.") || pkg.startsWith("com.eli.")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CommandsScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val installedApps by viewModel.installedApps.collectAsState()
    val isDeviceOwner by viewModel.isDeviceOwner.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()

    var activeTab by remember { mutableStateOf("commands") } // "store" | "commands" | "sideload"
    val storeRepo = remember(context) { VerifiedStoreRepository(context) }
    var storeState by remember { mutableStateOf<StuffScreenState>(StuffScreenState.Loading) }
    var storeCatalog by remember { mutableStateOf<VerifiedCatalogDocument?>(null) }
    var storeSearchQuery by remember { mutableStateOf("") }
    var installedSideloads by remember { mutableStateOf<Map<String, SideloadedAppRecord>>(emptyMap()) }
    var storeBusyAppId by remember { mutableStateOf<String?>(null) }
    var confirmUninstallSideload by remember { mutableStateOf<VerifiedAppEntry?>(null) }
    var storeRefreshNonce by remember { mutableIntStateOf(0) }
    var lastLoadedRefreshNonce by remember { mutableIntStateOf(-1) }

    LaunchedEffect(activeTab, storeRefreshNonce) {
        if (activeTab == "store") {
            installedSideloads = storeRepo.listInstalledVerified()
            if (!storeRepo.isProfileAllowed()) {
                storeState = StuffScreenState.Denied(
                    message = "Guest profile cannot install verified sideloaded mini-apps.",
                    onGrant = {}
                )
            } else if (storeCatalog == null || lastLoadedRefreshNonce != storeRefreshNonce) {
                storeState = StuffScreenState.Loading
                storeRepo.fetchCatalog()
                    .onSuccess { doc ->
                        storeCatalog = doc
                        lastLoadedRefreshNonce = storeRefreshNonce
                        storeState = StuffScreenState.Ready
                    }
                    .onFailure { err ->
                        storeState = StuffScreenState.Error(
                            message = err.message ?: "Unable to load verified store catalog.",
                            onRetry = { storeRefreshNonce++ }
                        )
                    }
            }
        }
    }

    var shizukuAlive by remember { mutableStateOf(ShizukuHelper.isBinderAlive()) }
    var shizukuGranted by remember { mutableStateOf(ShizukuHelper.hasPermission()) }
    var showPrivilegesHelp by remember { mutableStateOf(false) }
    var showTerminal by remember { mutableStateOf(false) }
    var terminalInput by remember { mutableStateOf("") }
    var terminalLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var isRunningShell by remember { mutableStateOf(false) }

    var deviceHealth by remember { mutableStateOf<com.eli.appstore.utils.DeviceHealthSnapshot?>(null) }
    var activeFilter by remember { mutableStateOf(AppFilter.USER) }
    var inspectedPkg by remember { mutableStateOf<PackageInspection?>(null) }
    var confirmClearPkg by remember { mutableStateOf<String?>(null) }
    var confirmUninstallPkg by remember { mutableStateOf<String?>(null) }
    var confirmForceStopPkg by remember { mutableStateOf<String?>(null) }
    var confirmDisablePkg by remember { mutableStateOf<String?>(null) }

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
                AppFilter.USER -> !isStuffPackage(pkg)
                AppFilter.STUFF -> isStuffPackage(pkg)
                AppFilter.DISABLED -> !app.isEnabled || app.isHidden || app.isSuspended
            }
            val matchesQuery = searchQuery.isBlank() ||
                app.label.contains(searchQuery, ignoreCase = true) ||
                pkg.contains(searchQuery, ignoreCase = true)
            matchesFilter && matchesQuery
        }.sortedBy { it.label.lowercase() }
    }

    com.yilai.stuff.kit.StuffMiniAppScreen(
        title = when (activeTab) {
            "store" -> "Verified Store"
            "sideload" -> "Sideload"
            else -> "Commands"
        },
        subtitle = when (activeTab) {
            "store" -> "Signed third-party mini-apps"
            "sideload" -> "Local .stuffapp bundles and wrapped apps"
            else -> "Apps and device actions"
        },
        search = if (activeTab == "sideload") null else com.yilai.stuff.kit.StuffSearchSpec(
            query = if (activeTab == "store") storeSearchQuery else searchQuery,
            onQueryChange = { q ->
                if (activeTab == "store") storeSearchQuery = q else viewModel.onSearchQueryChange(q)
            },
            placeholder = if (activeTab == "store") "Search store" else "Search apps"
        ),
        bottomBar = {
            StuffFloatingPillRow(
                scrollable = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                StuffGlassSegmentTab(
                    label = "Store",
                    selected = activeTab == "store",
                    onClick = { activeTab = "store" },
                    modifier = Modifier.weight(1f)
                )
                StuffGlassSegmentTab(
                    label = "Commands",
                    selected = activeTab == "commands",
                    onClick = { activeTab = "commands" },
                    modifier = Modifier.weight(1f)
                )
                StuffGlassSegmentTab(
                    label = "Sideload",
                    selected = activeTab == "sideload",
                    onClick = { activeTab = "sideload" },
                    modifier = Modifier.weight(1f)
                )
            }
        },
        listContent = {
            if (activeTab == "sideload") {
                item(key = "sideload_tab") { SideloadTab() }
                item { Spacer(modifier = Modifier.height(16.dp)) }
                return@StuffMiniAppScreen
            }
            if (activeTab == "store") {
                verifiedStoreItems(
                    storeState = storeState,
                    catalog = storeCatalog,
                    installedMap = installedSideloads,
                    busyAppId = storeBusyAppId,
                    searchQuery = storeSearchQuery,
                    onRetry = { storeRefreshNonce++ },
                    onInstallOrUpdate = { entry ->
                        val cat = storeCatalog ?: return@verifiedStoreItems
                        if (storeBusyAppId != null) return@verifiedStoreItems
                        storeBusyAppId = entry.id
                        scope.launch {
                            storeRepo.installOrUpdate(entry, cat)
                                .onSuccess {
                                    installedSideloads = storeRepo.listInstalledVerified()
                                    Toast.makeText(context, "Installed ${entry.name}", Toast.LENGTH_SHORT).show()
                                }
                                .onFailure { err ->
                                    Toast.makeText(context, err.message ?: "Verification failed", Toast.LENGTH_LONG).show()
                                }
                            storeBusyAppId = null
                        }
                    },
                    onOpen = { appId -> storeRepo.openInstalled(appId) },
                    onRequestUninstall = { entry -> confirmUninstallSideload = entry }
                )
                item { Spacer(modifier = Modifier.height(16.dp)) }
                return@StuffMiniAppScreen
            }
            item {
                    // --- Quick Device & Store Commands ---
                    StuffSectionLabel("Quick commands")

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        maxItemsInEachRow = 3
                    ) {
                        QuickCommandChip("Device Health", Icons.Rounded.HealthAndSafety) {
                            deviceHealth = com.eli.appstore.utils.DeviceDiagnostics.collectHealthSnapshot(context)
                        }
                        QuickCommandChip("Refresh Packages", Icons.Rounded.Refresh) {
                            viewModel.fetchInstalledApps(context)
                            Toast.makeText(context, "Refreshing installed packages...", Toast.LENGTH_SHORT).show()
                        }
                        QuickCommandChip("Clear Cache", Icons.Rounded.CleaningServices) {
                            viewModel.clearApkCaches(context) {
                                Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
                            }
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
                        QuickCommandChip("Dev Options", Icons.Rounded.DeveloperMode) {
                            openSettingsSafe(context, Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                        }
                        QuickCommandChip("Notifications", Icons.Rounded.Notifications) {
                            openSettingsSafe(context, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                        }
                        QuickCommandChip("Accessibility", Icons.Rounded.AccessibilityNew) {
                            openSettingsSafe(context, Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        }
                        QuickCommandChip("Unknown Apps", Icons.Rounded.InstallMobile) {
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
                        shape = StuffRadii.largeShape,
                        colors = CardDefaults.cardColors(
                            containerColor = if (hasPrivileged) {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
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
                                    imageVector = if (hasPrivileged) Icons.Rounded.Shield else Icons.Rounded.Terminal,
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
                                        shape = StuffRadii.pillShape,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                    ) {
                                        Text("Grant", style = MaterialTheme.typography.labelSmall)
                                    }
                                } else {
                                    IconButton(onClick = { showPrivilegesHelp = !showPrivilegesHelp }) {
                                        Icon(
                                            imageVector = if (showPrivilegesHelp) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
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
                                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                        shape = StuffRadii.smallShape,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "adb shell dpm set-device-owner ${context.packageName}/com.eli.appstore.utils.DeviceAdminReceiver",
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
                        shape = StuffRadii.mediumShape,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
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
                                    runCatching { context.startActivity(launch) }
                                        .onFailure {
                                            Toast.makeText(context, "Could not launch app", Toast.LENGTH_SHORT).show()
                                        }
                                } else {
                                    Toast.makeText(context, "No launchable activity", Toast.LENGTH_SHORT).show()
                                }
                            }
                            "info" -> {
                                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.parse("package:$packageName")
                                }
                                runCatching { context.startActivity(intent) }
                                    .onFailure {
                                        Toast.makeText(context, "Could not open app info", Toast.LENGTH_SHORT).show()
                                    }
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
                            "disable" -> confirmDisablePkg = packageName
                            "force_stop" -> confirmForceStopPkg = packageName
                            "clear_data" -> confirmClearPkg = packageName
                            "uninstall" -> confirmUninstallPkg = packageName
                        }
                    }
                }

            item {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    )

    confirmUninstallSideload?.let { entry ->
        StuffPopup(
            onDismissRequest = { confirmUninstallSideload = null },
            title = "Uninstall ${entry.name}?",
            message = "This removes the sideloaded mini-app and its local data from this profile.",
            primaryLabel = "Uninstall",
            destructive = true,
            onPrimaryClick = {
                confirmUninstallSideload = null
                storeRepo.uninstall(entry.id)
                installedSideloads = storeRepo.listInstalledVerified()
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { confirmUninstallSideload = null }
        )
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
                    terminalLines = (terminalLines + "$ $cmd").takeLast(500)
                    terminalInput = ""
                    scope.launch {
                        val lowerCmd = cmd.lowercase()
                        val res = when {
                            lowerCmd == "install-python" -> {
                                val msg = com.eli.appstore.utils.PythonRuntimeManager.installPython(context) { status ->
                                    terminalLines = (terminalLines + status).takeLast(500)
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
                        terminalLines = (terminalLines + buildList {
                            if (body.isNotEmpty()) add(body)
                            add("[exit ${res.exitCode}]")
                        }).takeLast(500)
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
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { confirmClearPkg = null },
            title = "Clear App Data?",
            message = "This will wipe all stored data and logins for $pkg.",
            primaryLabel = "Clear Data",
            destructive = true,
            onPrimaryClick = {
                confirmClearPkg = null
                viewModel.clearPackageData(context, pkg) {
                    Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
                }
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { confirmClearPkg = null },
        )
    }

    confirmUninstallPkg?.let { pkg ->
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { confirmUninstallPkg = null },
            title = "Uninstall $pkg?",
            message = "The app and its stored data are removed from this device.",
            primaryLabel = "Uninstall",
            destructive = true,
            onPrimaryClick = {
                confirmUninstallPkg = null
                viewModel.uninstallPackageCommand(context, pkg) {
                    Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
                }
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { confirmUninstallPkg = null },
        )
    }

    confirmDisablePkg?.let { pkg ->
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { confirmDisablePkg = null },
            title = "Freeze $pkg?",
            message = "The app will be disabled until you unfreeze it here.",
            primaryLabel = "Freeze",
            destructive = true,
            onPrimaryClick = {
                confirmDisablePkg = null
                viewModel.setPackageState(context, pkg, false) {
                    Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
                }
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { confirmDisablePkg = null },
        )
    }

    confirmForceStopPkg?.let { pkg ->
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { confirmForceStopPkg = null },
            title = "Force stop $pkg?",
            message = "The app stops immediately and unsaved state is lost.",
            primaryLabel = "Force stop",
            destructive = true,
            onPrimaryClick = {
                confirmForceStopPkg = null
                viewModel.forceStopPackage(context, pkg) {
                    Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
                }
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { confirmForceStopPkg = null },
        )
    }

    // Device Health Dashboard Dialog
    deviceHealth?.let { health ->
        val usedRamMb = (health.ramTotalMb - health.ramAvailMb).coerceAtLeast(0L)
        val ramPct = if (health.ramTotalMb > 0L) (usedRamMb.toFloat() / health.ramTotalMb.toFloat()).coerceIn(0f, 1f) else 0f
        val usedStorageGb = (health.storageTotalGb - health.storageAvailGb).coerceAtLeast(0f)
        val storagePct = if (health.storageTotalGb > 0f) (usedStorageGb / health.storageTotalGb).coerceIn(0f, 1f) else 0f
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { deviceHealth = null },
            title = "Device Health",
            primaryLabel = "Refresh",
            onPrimaryClick = {
                deviceHealth = com.eli.appstore.utils.DeviceDiagnostics.collectHealthSnapshot(context)
            },
            secondaryLabel = "Close",
            onSecondaryClick = { deviceHealth = null },
        ) {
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
    }

    // Package Inspector Dialog
    inspectedPkg?.let { info ->
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { inspectedPkg = null },
            title = info.label,
            primaryLabel = "Copy Info",
            onPrimaryClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Package Info", info.toSummaryText()))
                Toast.makeText(context, "Copied package info", Toast.LENGTH_SHORT).show()
            },
            secondaryLabel = "Close",
            onSecondaryClick = { inspectedPkg = null },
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
                info.permissions.forEach { perm ->
                    Text("• ${perm.removePrefix("android.permission.")}", fontSize = 11.sp)
                }
            }
        }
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
        shape = StuffRadii.mediumShape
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
    val background = MaterialTheme.colorScheme.surfaceContainerLowest
    val promptColor = MaterialTheme.colorScheme.primary
    val textColor = MaterialTheme.colorScheme.onSurface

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
                        color = if (running) MaterialTheme.colorScheme.tertiary else promptColor
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(onClick = onClear) {
                        Text("Clear", color = textColor.copy(alpha = 0.7f))
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = textColor.copy(alpha = 0.7f))
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                )

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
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
