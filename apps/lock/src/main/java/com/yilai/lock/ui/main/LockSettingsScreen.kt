package com.yilai.lock.ui.main

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yilai.lock.data.InstalledApp
import com.yilai.lock.data.InstalledAppRepository
import com.yilai.lock.data.LockPreferences
import com.yilai.lock.data.RelockMode
import com.yilai.lock.service.AppLockAccessibilityService
import com.yilai.lock.ui.components.AppIconImage
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem

data class SetupStatus(
    val isAccessibilityRunning: Boolean,
    val isAccessibilityEnabledInSettings: Boolean,
    val canDrawOverlays: Boolean,
    val isBatteryUnrestricted: Boolean,
    val isBiometricReady: Boolean
) {
    val allCoreReady: Boolean
        get() = (isAccessibilityRunning || isAccessibilityEnabledInSettings) &&
            canDrawOverlays &&
            isBiometricReady
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LockSettingsScreen(
    preferences: LockPreferences,
    onBeforeExternalSettingsLaunch: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val isLockerEnabled by preferences.isLockerEnabled.collectAsStateWithLifecycle()
    val lockedPackages by preferences.lockedPackages.collectAsStateWithLifecycle()
    val relockMode by preferences.relockMode.collectAsStateWithLifecycle()
    val useOverlayShield by preferences.useOverlayShield.collectAsStateWithLifecycle()
    val protectSettings by preferences.protectSettings.collectAsStateWithLifecycle()
    val isServiceRunning by AppLockAccessibilityService.isRunning.collectAsStateWithLifecycle()

    var setupStatus by remember { mutableStateOf(querySetupStatus(context, isServiceRunning)) }
    var installedApps by remember { mutableStateOf<List<InstalledApp>>(emptyList()) }
    var isLoadingApps by remember { mutableStateOf(true) }

    var searchQuery by remember { mutableStateOf("") }
    var showLockedOnly by remember { mutableStateOf(false) }
    var showSystemApps by remember { mutableStateOf(false) }
    var showBehaviorDialog by remember { mutableStateOf(false) }
    var showLaunchInfoDialog by remember { mutableStateOf(false) }
    var setupExpanded by remember { mutableStateOf(!setupStatus.allCoreReady) }

    LaunchedEffect(isServiceRunning) {
        setupStatus = querySetupStatus(context, isServiceRunning)
    }

    DisposableEffect(lifecycleOwner, isServiceRunning) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                setupStatus = querySetupStatus(context, isServiceRunning)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        installedApps = InstalledAppRepository(context).loadInstalledApps()
        isLoadingApps = false
    }

    val filteredApps = remember(
        installedApps,
        lockedPackages,
        searchQuery,
        showLockedOnly,
        showSystemApps
    ) {
        val query = searchQuery.trim().lowercase()
        installedApps.filter { app ->
            val isLocked = app.packageName in lockedPackages
            val matchesLockedFilter = !showLockedOnly || isLocked
            val matchesSystemFilter = showSystemApps || !app.isSystemApp || isLocked || app.hasLauncherEntry
            val matchesQuery = query.isEmpty() ||
                app.label.lowercase().contains(query) ||
                app.packageName.lowercase().contains(query)
            matchesLockedFilter && matchesSystemFilter && matchesQuery
        }.sortedWith(
            compareByDescending<InstalledApp> { it.packageName in lockedPackages }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.label }
        )
    }

    val topInset = androidx.compose.foundation.layout.WindowInsets.statusBars
        .asPaddingValues().calculateTopPadding()
    val bottomInset = androidx.compose.foundation.layout.WindowInsets.navigationBars
        .asPaddingValues().calculateBottomPadding()
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // Kept as a State so the header and the content padding each read it in their own scope.
    val collapseState = remember {
        androidx.compose.runtime.derivedStateOf {
            val offset = if (listState.firstVisibleItemIndex > 0) {
                com.yilai.stuff.kit.StuffCollapseDistance
            } else {
                listState.firstVisibleItemScrollOffset.toFloat()
            }
            (offset / com.yilai.stuff.kit.StuffCollapseDistance).coerceIn(0f, 1f)
        }
    }
    var searchFocused by remember { androidx.compose.runtime.mutableStateOf(false) }
    var showMoreMenu by remember { androidx.compose.runtime.mutableStateOf(false) }

    com.yilai.stuff.core.StuffGlassHost(
        modifier = Modifier.fillMaxSize(),
        overlay = {
            val collapse by collapseState
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                com.yilai.stuff.kit.StuffMiniAppHeader(
                    title = "Lock",
                    subtitle = if (isLockerEnabled) {
                        "${lockedPackages.size} protected"
                    } else {
                        "Protection paused"
                    },
                    search = com.yilai.stuff.kit.StuffSearchSpec(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        placeholder = "Search apps"
                    ),
                    collapse = collapse,
                    onFocusChange = { searchFocused = it },
                    actions = {
                        com.yilai.stuff.core.StuffGlassIconButton(
                            icon = Icons.Rounded.Tune,
                            contentDescription = "Lock behaviour",
                            onClick = { showBehaviorDialog = true }
                        )
                        Box {
                            com.yilai.stuff.core.StuffGlassIconButton(
                                icon = Icons.Rounded.MoreVert,
                                contentDescription = "More",
                                onClick = { showMoreMenu = true }
                            )
                            DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("How launching works") },
                                    leadingIcon = { Icon(Icons.Rounded.Info, null) },
                                    onClick = {
                                        showMoreMenu = false
                                        showLaunchInfoDialog = true
                                    }
                                )
                            }
                        }
                    }
                )
            }
        }
    ) { glassSource ->
        val collapse by collapseState
        val chromeT = com.yilai.stuff.kit.rememberStuffChromeFraction(
            collapse,
            searchFocused || searchQuery.isNotEmpty()
        )
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .then(glassSource),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = topInset + androidx.compose.ui.unit.lerp(
                    com.yilai.stuff.kit.stuffHeaderHeight(true),
                    com.yilai.stuff.kit.StuffSpace.header,
                    chromeT
                ) + com.yilai.stuff.kit.StuffSpace.gap,
                bottom = bottomInset + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
                item(key = "master_toggle") {
                    MasterStatusCard(
                        isLockerEnabled = isLockerEnabled,
                        lockedCount = lockedPackages.size,
                        allCoreReady = setupStatus.allCoreReady,
                        onToggle = { preferences.setLockerEnabled(it) }
                    )
                }

                item(key = "setup_checklist") {
                    SetupChecklistCard(
                        status = setupStatus,
                        expanded = setupExpanded,
                        onToggleExpanded = { setupExpanded = !setupExpanded },
                        onOpenAccessibility = {
                            onBeforeExternalSettingsLaunch()
                            context.launchSafe(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        },
                        onOpenOverlay = {
                            onBeforeExternalSettingsLaunch()
                            val intent = Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.fromParts("package", context.packageName, null)
                            )
                            context.launchSafe(intent)
                        },
                        onOpenBattery = {
                            onBeforeExternalSettingsLaunch()
                            val intent = Intent(
                                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.fromParts("package", context.packageName, null)
                            )
                            if (!context.launchSafe(intent)) {
                                context.launchAppDetails()
                            }
                        },
                        onOpenSecurity = {
                            onBeforeExternalSettingsLaunch()
                            context.launchSafe(Intent(Settings.ACTION_SECURITY_SETTINGS))
                        },
                        onOpenAppInfo = {
                            onBeforeExternalSettingsLaunch()
                            context.launchAppDetails()
                        }
                    )
                }

                item(key = "filters") {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        FilterChip(
                            selected = showLockedOnly,
                            onClick = { showLockedOnly = !showLockedOnly },
                            label = { Text("Locked (${lockedPackages.size})") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                        FilterChip(
                            selected = showSystemApps,
                            onClick = { showSystemApps = !showSystemApps },
                            label = { Text("System Apps") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                }

            if (isLoadingApps) {
                item(key = "loading") {
                    com.yilai.stuff.kit.StuffStateView(
                        state = com.yilai.stuff.kit.StuffScreenState.Loading,
                        compact = true
                    )
                }
            } else if (filteredApps.isEmpty()) {
                item(key = "empty") {
                    com.yilai.stuff.kit.StuffStateView(
                        state = com.yilai.stuff.kit.StuffScreenState.Empty(
                            glyph = Icons.Rounded.SearchOff,
                            message = if (searchQuery.isBlank()) "No apps to lock." else "Nothing matches \"$searchQuery\"."
                        ),
                        compact = true
                    )
                }
            } else {
                items(
                    items = filteredApps,
                    key = { it.packageName }
                ) { app ->
                    val isLocked = app.packageName in lockedPackages
                    AppLockRow(
                        app = app,
                        isLocked = isLocked,
                        onToggle = { preferences.togglePackage(app.packageName) }
                    )
                }
            }
        }
    }

    if (showBehaviorDialog) {
        BehaviorSettingsDialog(
            relockMode = relockMode,
            useOverlayShield = useOverlayShield,
            protectSettings = protectSettings,
            onRelockModeChange = { preferences.setRelockMode(it) },
            onOverlayShieldChange = { preferences.setUseOverlayShield(it) },
            onProtectSettingsChange = { preferences.setProtectSettings(it) },
            onDismiss = { showBehaviorDialog = false }
        )
    }

    if (showLaunchInfoDialog) {
        LaunchIntentInfoDialog(
            onCopy = { label, value ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
                Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showLaunchInfoDialog = false }
        )
    }
}

@Composable
private fun MasterStatusCard(
    isLockerEnabled: Boolean,
    lockedCount: Int,
    allCoreReady: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val containerColor = when {
        !isLockerEnabled -> MaterialTheme.colorScheme.surfaceVariant
        !allCoreReady -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.62f)
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val contentColor = when {
        !isLockerEnabled -> MaterialTheme.colorScheme.onSurfaceVariant
        !allCoreReady -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor
        ),
        shape = RoundedCornerShape(20.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isLockerEnabled) Icons.Rounded.Shield else Icons.Rounded.LockOpen,
                contentDescription = null,
                modifier = Modifier.size(32.dp)
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isLockerEnabled) "App Locker Active" else "App Locker Paused",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = when {
                        !isLockerEnabled -> "Toggle on to enforce locks"
                        !allCoreReady -> "Complete required permissions below"
                        lockedCount == 0 -> "Select apps below to lock them"
                        else -> "Guarding $lockedCount ${if (lockedCount == 1) "app" else "apps"}"
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Switch(
                checked = isLockerEnabled,
                onCheckedChange = onToggle
            )
        }
    }
}

@Composable
private fun SetupChecklistCard(
    status: SetupStatus,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenOverlay: () -> Unit,
    onOpenBattery: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenAppInfo: () -> Unit
) {
    val accessibilityReady = status.isAccessibilityRunning || status.isAccessibilityEnabledInSettings
    val readyCount = listOf(
        accessibilityReady,
        status.canDrawOverlays,
        status.isBatteryUnrestricted,
        status.isBiometricReady
    ).count { it }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpanded)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (status.allCoreReady) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = if (status.allCoreReady) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Setup & Permissions",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "$readyCount of 4 configured",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider()

                    PermissionRow(
                        icon = Icons.Rounded.Shield,
                        title = "Accessibility Service",
                        subtitle = when {
                            status.isAccessibilityRunning -> "Running and monitoring app launches"
                            status.isAccessibilityEnabledInSettings -> "Enabled in settings (connecting...)"
                            else -> "Required to detect when locked apps open"
                        },
                        isGranted = accessibilityReady,
                        actionLabel = if (accessibilityReady) "Manage" else "Enable",
                        onActionClick = onOpenAccessibility
                    )

                    if (!accessibilityReady) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "If it keeps turning off, open App Info and turn off Advanced Protection. If the toggle is grayed out, use the three-dot menu there and pick Allow restricted settings.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                TextButton(
                                    onClick = onOpenAppInfo,
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                ) {
                                    Text("Open App Info")
                                }
                            }
                        }
                    }

                    PermissionRow(
                        icon = Icons.Rounded.Layers,
                        title = "Display Over Other Apps",
                        subtitle = if (status.canDrawOverlays) {
                            "Granted (allows background launch & anti-flash shield)"
                        } else {
                            "Required to launch LockActivity from background"
                        },
                        isGranted = status.canDrawOverlays,
                        actionLabel = if (status.canDrawOverlays) "Manage" else "Grant",
                        onActionClick = onOpenOverlay
                    )

                    PermissionRow(
                        icon = Icons.Rounded.BatteryChargingFull,
                        title = "Unrestricted Battery",
                        subtitle = if (status.isBatteryUnrestricted) {
                            "Exempted from battery optimization"
                        } else {
                            "Recommended so Android doesn't kill the service in the background"
                        },
                        isGranted = status.isBatteryUnrestricted,
                        actionLabel = if (status.isBatteryUnrestricted) "Granted" else "Allow",
                        onActionClick = onOpenBattery
                    )

                    PermissionRow(
                        icon = Icons.Rounded.Fingerprint,
                        title = "Biometrics / Screen Lock",
                        subtitle = if (status.isBiometricReady) {
                            "Biometrics or device credential ready"
                        } else {
                            "Enroll a PIN, pattern, password, or biometric"
                        },
                        isGranted = status.isBiometricReady,
                        actionLabel = if (status.isBiometricReady) "Ready" else "Set Up",
                        onActionClick = onOpenSecurity
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isGranted: Boolean,
    actionLabel: String,
    onActionClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        if (isGranted) {
            OutlinedButton(
                onClick = onActionClick,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(actionLabel)
            }
        } else {
            FilledTonalButton(
                onClick = onActionClick,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun AppLockRow(
    app: InstalledApp,
    isLocked: Boolean,
    onToggle: () -> Unit
) {
    Surface(
        shape = com.yilai.stuff.core.StuffRadii.largeShape,
        color = if (isLocked) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIconImage(
                packageName = app.packageName,
                contentDescription = app.label,
                modifier = Modifier.size(44.dp)
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.label,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = app.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = isLocked,
                onCheckedChange = { onToggle() }
            )
        }
    }
}

@Composable
private fun BehaviorSettingsDialog(
    relockMode: RelockMode,
    useOverlayShield: Boolean,
    protectSettings: Boolean,
    onRelockModeChange: (RelockMode) -> Unit,
    onOverlayShieldChange: (Boolean) -> Unit,
    onProtectSettingsChange: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Lock Behaviour") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Re-lock timing",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                RelockMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onRelockModeChange(mode) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = relockMode == mode,
                            onClick = { onRelockModeChange(mode) }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = mode.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Anti-flash shield",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Brief black window while the lock opens. It never blocks touches.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = useOverlayShield,
                        onCheckedChange = onOverlayShieldChange
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Protect Lock settings",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Require biometrics to open this screen once apps are locked",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = protectSettings,
                        onCheckedChange = onProtectSettingsChange
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}

@Composable
private fun LaunchIntentInfoDialog(
    onCopy: (label: String, value: String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Launcher-less Access") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Lock has no icon in the app drawer. Open it from Modes & Routines, Good Lock, Tasker or Activity Launcher, or start this component:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                IntentCopyRow(
                    label = "Component",
                    value = "com.yilai.lock/.MainActivity",
                    onCopy = onCopy
                )
                IntentCopyRow(
                    label = "Intent Action",
                    value = "com.yilai.lock.action.OPEN",
                    onCopy = onCopy
                )
                IntentCopyRow(
                    label = "Deep Link URI",
                    value = "lock://open",
                    onCopy = onCopy
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun IntentCopyRow(
    label: String,
    value: String,
    onCopy: (label: String, value: String) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace
                )
            }
            IconButton(onClick = { onCopy(label, value) }) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "Copy $label",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

private fun querySetupStatus(context: Context, isServiceRunning: Boolean): SetupStatus {
    val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val biometricManager = BiometricManager.from(context)
    return SetupStatus(
        isAccessibilityRunning = isServiceRunning,
        isAccessibilityEnabledInSettings = AppLockAccessibilityService.isEnabledInSettings(context),
        canDrawOverlays = Settings.canDrawOverlays(context),
        isBatteryUnrestricted = powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true,
        isBiometricReady = biometricManager.canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL) ==
            BiometricManager.BIOMETRIC_SUCCESS
    )
}

private fun Context.launchSafe(intent: Intent): Boolean {
    return runCatching {
        startActivity(intent)
    }.isSuccess
}

private fun Context.launchAppDetails() {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        "package:$packageName".toUri()
    )
    launchSafe(intent)
}
