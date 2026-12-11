package com.eli.screentime

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.eli.screentime.ui.ScreenTimeViewModel
import com.yilai.stuff.core.StuffFloatingNavBar
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffNavTab
import com.eli.screentime.ui.components.DurationPickerDialog
import com.eli.screentime.ui.components.PinDialog
import com.eli.screentime.ui.dashboard.TodayScreen
import com.eli.screentime.ui.detail.AppDetailScreen
import com.eli.screentime.ui.history.HistoryScreen
import com.eli.screentime.ui.limits.LimitsScreen
import com.eli.screentime.ui.limits.ShortFormScreen
import com.eli.screentime.ui.onboarding.OnboardingScreen
import com.eli.screentime.ui.settings.SettingsScreen
import com.eli.screentime.ui.theme.ScreenTimeTheme
import kotlinx.coroutines.launch

private enum class TopTab(val route: String, val label: String, val icon: ImageVector) {
    TODAY("today", "Today", Icons.Default.Dashboard),
    LIMITS("limits", "Limits", Icons.Default.Shield),
    HISTORY("history", "History", Icons.Default.BarChart),
    SETTINGS("settings", "Settings", Icons.Default.Settings)
}

open class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        setContent {
            ScreenTimeTheme(dynamicColor = true) {
                ScreenTimeRoot()
            }
        }
    }
}

@SuppressLint("BatteryLife")
@Composable
private fun ScreenTimeRoot(vm: ScreenTimeViewModel = viewModel()) {
    val context = LocalContext.current
    val state by vm.uiState.collectAsStateWithLifecycle()
    val appDetail by vm.appDetail.collectAsStateWithLifecycle()
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    // Global PIN gate for sensitive actions (loosening limits, stopping Focus, disabling Strict)
    var pendingProtectedAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pinError by remember { mutableStateOf<String?>(null) }
    var showQuickGoalPicker by remember { mutableStateOf(false) }

    val requirePinIfProtected: (() -> Unit) -> Unit = { action ->
        if (state.settings.hasPin) {
            pinError = null
            pendingProtectedAction = action
        } else {
            action()
        }
    }

    // Auto-refresh permissions & live usage whenever returning to the app
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.refreshPermissions()
        if (state.permissions.hasRequiredPermissions) {
            vm.refreshAll()
        }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vm.clearStatusMessage()
    }

    val notifPermissionLauncher = com.yilai.stuff.core.rememberStuffPermissionLauncher("screentime") {
        vm.refreshPermissions()
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                runCatching {
                    val json = vm.exportBackupJson()
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                }.onSuccess {
                    vm.showStatusMessage("Backup exported successfully")
                }.onFailure {
                    vm.showStatusMessage("Export failed: ${it.message}")
                }
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.onSuccess { text ->
                    if (!text.isNullOrBlank()) vm.importBackupJson(text)
                }.onFailure {
                    vm.showStatusMessage("Import failed: ${it.message}")
                }
            }
        }
    }

    val openUsageSettings = {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
            )
        }.onFailure {
            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        Unit
    }
    val openAccessibilitySettings = {
        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }
    val requestNotifications = {
        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    val requestBatteryExemption = {
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:${context.packageName}")
                )
            )
        }.onFailure {
            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        Unit
    }

    if (!state.permissions.hasRequiredPermissions) {
        OnboardingScreen(
            permissions = state.permissions,
            onGrantUsage = openUsageSettings,
            onGrantAccessibility = openAccessibilitySettings,
            onGrantNotifications = requestNotifications,
            onGrantBattery = requestBatteryExemption
        )
        return
    }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val topRoutes = remember { TopTab.entries.map { it.route }.toSet() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0)
    ) { _ ->
        StuffGlassHost(
            modifier = Modifier.fillMaxSize(),
            overlay = {
                if (currentRoute in topRoutes) {
                    val headerTitle = when (currentRoute) {
                        TopTab.TODAY.route -> "Screen Time"
                        TopTab.LIMITS.route -> "Limits & Focus"
                        TopTab.HISTORY.route -> "History & Trends"
                        TopTab.SETTINGS.route -> "Settings & Health"
                        else -> "Screen Time"
                    }
                    val headerSubtitle = if (currentRoute == TopTab.TODAY.route && state.settings.dayStartHour > 0) {
                        "Day resets at %02d:00".format(state.settings.dayStartHour)
                    } else null
                    com.yilai.stuff.core.StuffFloatingTopBar(
                        title = headerTitle,
                        subtitle = headerSubtitle,
                        modifier = Modifier.align(Alignment.TopCenter),
                        actions = {
                            if (currentRoute == TopTab.TODAY.route) {
                                com.yilai.stuff.core.StuffGlassIconButton(
                                    icon = Icons.Default.Refresh,
                                    contentDescription = "Refresh",
                                    onClick = vm::refreshAll
                                )
                            }
                        }
                    )
                    StuffFloatingNavBar(
                        tabs = TopTab.entries.map { StuffNavTab(it.route, it.label, it.icon) },
                        selectedId = currentRoute ?: TopTab.TODAY.route,
                        onSelect = { route ->
                            if (route != currentRoute) {
                                navController.navigate(route) {
                                    popUpTo(TopTab.TODAY.route) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 12.dp)
                    )
                }
            }
        ) { sourceModifier ->
            Box(modifier = sourceModifier.fillMaxSize()) {
            NavHost(
                navController = navController,
                startDestination = TopTab.TODAY.route
            ) {
                composable(TopTab.TODAY.route) {
                    TodayScreen(
                        state = state,
                        appsProvider = vm.installedAppsProvider,
                        onRefresh = vm::refreshAll,
                        onAppClick = { pkg ->
                            vm.loadAppDetail(pkg)
                            navController.navigate("app_detail/${Uri.encode(pkg)}")
                        },
                        onStopFocus = { requirePinIfProtected(vm::stopFocusSession) },
                        onEditDailyGoal = { showQuickGoalPicker = true }
                    )
                }

                composable(TopTab.LIMITS.route) {
                    LimitsScreen(
                        state = state,
                        appsProvider = vm.installedAppsProvider,
                        onOpenShortForm = { navController.navigate("short_form") },
                        onOpenAppDetail = { pkg ->
                            vm.loadAppDetail(pkg)
                            navController.navigate("app_detail/${Uri.encode(pkg)}")
                        },
                        onStartQuickFocus = vm::startQuickFocus,
                        onStopFocus = vm::stopFocusSession,
                        onSaveLimit = vm::saveAppLimit,
                        onRemoveLimit = vm::removeAppLimit,
                        onSaveGroup = vm::saveAppGroup,
                        onDeleteGroup = vm::deleteAppGroup,
                        onSaveSchedule = vm::saveBlockSchedule,
                        onDeleteSchedule = vm::deleteBlockSchedule,
                        requirePinIfProtected = requirePinIfProtected
                    )
                }

                composable(TopTab.HISTORY.route) {
                    HistoryScreen(
                        state = state,
                        appsProvider = vm.installedAppsProvider,
                        onSelectWeekOffset = vm::selectWeekOffset,
                        onSelectDate = vm::selectHistoryDate,
                        onAppClick = { pkg ->
                            vm.loadAppDetail(pkg)
                            navController.navigate("app_detail/${Uri.encode(pkg)}")
                        }
                    )
                }

                composable(TopTab.SETTINGS.route) {
                    SettingsScreen(
                        state = state,
                        appsProvider = vm.installedAppsProvider,
                        onSetDailyGoal = vm::setDailyGoal,
                        onSetDayStartHour = vm::setDayStartHour,
                        onSetEnforcementMode = vm::setEnforcementMode,
                        onSetPin = vm::setPin,
                        onSetWarningPrefs = vm::setWarningPrefs,
                        onSetExcludedPackages = vm::setExcludedPackages,
                        onRequestBatteryExemption = requestBatteryExemption,
                        onOpenAccessibilitySettings = openAccessibilitySettings,
                        onOpenUsageSettings = openUsageSettings,
                        onRequestNotifications = requestNotifications,
                        onExportBackup = { exportBackupLauncher.launch("screentime_backup.json") },
                        onImportBackup = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                        requirePinIfProtected = requirePinIfProtected
                    )
                }

                composable("short_form") {
                    ShortFormScreen(
                        state = state,
                        onBack = { navController.popBackStack() },
                        onSaveRule = vm::saveShortFormRule,
                        onSetDailyBudget = vm::setShortFormDailyBudget,
                        requirePinIfProtected = requirePinIfProtected
                    )
                }

                composable(
                    route = "app_detail/{pkg}",
                    arguments = listOf(navArgument("pkg") { type = NavType.StringType })
                ) { entry ->
                    val pkg = Uri.decode(entry.arguments?.getString("pkg").orEmpty())
                    LaunchedEffect(pkg) {
                        if (pkg.isNotBlank()) vm.loadAppDetail(pkg)
                    }
                    AppDetailScreen(
                        detail = appDetail,
                        appsProvider = vm.installedAppsProvider,
                        onBack = { navController.popBackStack() },
                        onSaveLimit = vm::saveAppLimit,
                        onRemoveLimit = vm::removeAppLimit,
                        onToggleExcluded = vm::toggleExcludedPackage,
                        requirePinIfProtected = requirePinIfProtected
                    )
                }
            }
        }
        }
    }

    if (showQuickGoalPicker) {
        DurationPickerDialog(
            title = "Daily Screen Time Goal",
            initialMinutes = state.settings.dailyGoalMinutes,
            presets = listOf(60, 120, 180, 240, 300, 360),
            onDismiss = { showQuickGoalPicker = false },
            onConfirm = { mins ->
                showQuickGoalPicker = false
                vm.setDailyGoal(mins)
            }
        )
    }

    pendingProtectedAction?.let { action ->
        PinDialog(
            title = "Enter PIN",
            subtitle = "Confirm your PIN to modify protected limits or settings.",
            errorText = pinError,
            onDismiss = {
                pendingProtectedAction = null
                pinError = null
            },
            onSubmit = { entered ->
                coroutineScope.launch {
                    if (vm.verifyPin(entered)) {
                        pendingProtectedAction = null
                        pinError = null
                        action()
                    } else {
                        pinError = "Incorrect PIN"
                    }
                }
            }
        )
    }
}
