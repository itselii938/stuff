package com.eli.screentime.ui

import android.app.Application
import android.content.ComponentName
import android.os.PowerManager
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.eli.screentime.ScreenTimeApp
import com.eli.screentime.data.db.AppGroup
import com.eli.screentime.data.db.AppLimit
import com.eli.screentime.data.db.AppSettings
import com.eli.screentime.data.db.BlockSchedule
import com.eli.screentime.data.db.DailyAppUsage
import com.eli.screentime.data.db.DayUsageSummary
import com.eli.screentime.data.db.EnforcementMode
import com.eli.screentime.data.db.InstalledApp
import com.eli.screentime.data.db.ShortFormRule
import com.eli.screentime.data.db.TimeUtils
import com.eli.screentime.data.usage.BatteryAndBackgroundHelper
import com.eli.screentime.data.usage.BatteryAndBackgroundReport
import com.eli.screentime.service.ScreenTimeService
import com.eli.screentime.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

data class PermissionStatus(
    val hasUsageStats: Boolean = false,
    val hasAccessibilityEnabled: Boolean = false,
    val isAccessibilityRunning: Boolean = false,
    val hasNotifications: Boolean = false,
    val isIgnoringBatteryOptimizations: Boolean = false
) {
    val hasRequiredPermissions: Boolean
        get() = hasUsageStats && hasAccessibilityEnabled
}

data class AppDetailUiState(
    val packageName: String,
    val label: String,
    val todayUsageMillis: Long,
    val todayLaunches: Int,
    val sevenDayHistory: List<Pair<LocalDate, DailyAppUsage>>,
    val sevenDayAvgMillis: Long,
    val limit: AppLimit?,
    val memberGroups: List<AppGroup>,
    val isExcluded: Boolean
)

data class ScreenTimeUiState(
    val permissions: PermissionStatus = PermissionStatus(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val todaySummary: DayUsageSummary? = null,
    val batteryReport: BatteryAndBackgroundReport = BatteryAndBackgroundReport(),
    val sevenDayAvgMillis: Long = 0L,
    val installedApps: List<InstalledApp> = emptyList(),
    val limits: List<AppLimit> = emptyList(),
    val groups: List<AppGroup> = emptyList(),
    val schedules: List<BlockSchedule> = emptyList(),
    val shortFormRules: Map<String, ShortFormRule> = emptyMap(),
    val todayShortFormSeconds: Int = 0,
    val selectedWeekOffset: Int = 0,
    val selectedWeekStart: LocalDate = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)),
    val selectedWeekTotals: List<Pair<LocalDate, Long>> = emptyList(),
    val selectedHistoryDate: LocalDate = LocalDate.now(),
    val selectedHistoryDaySummary: DayUsageSummary? = null,
    val thirtyDayTotals: List<Pair<LocalDate, Long>> = emptyList(),
    val statusMessage: String? = null
)

class ScreenTimeViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as ScreenTimeApp
    private val _uiState = MutableStateFlow(ScreenTimeUiState())
    val uiState: StateFlow<ScreenTimeUiState> = _uiState.asStateFlow()

    private val _appDetail = MutableStateFlow<AppDetailUiState?>(null)
    val appDetail: StateFlow<AppDetailUiState?> = _appDetail.asStateFlow()

    val installedAppsProvider get() = app.installedAppsProvider

    init {
        refreshPermissions()
        observeData()
        initialLoad()
    }

    private fun observeData() {
        viewModelScope.launch {
            app.settingsStore.settingsFlow.collectLatest { settings ->
                _uiState.update { it.copy(settings = settings) }
                refreshRulesAndSummaries(syncUsageFromOs = false)
            }
        }
        viewModelScope.launch {
            app.database.changeVersion.collectLatest {
                refreshRulesAndSummaries(syncUsageFromOs = false)
            }
        }
    }

    private fun initialLoad() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val apps = app.installedAppsProvider.getLaunchableApps()
            _uiState.update { it.copy(installedApps = apps) }
            if (app.usageRepository.hasUsageStatsPermission()) {
                app.usageRepository.syncRecentDays(daysBack = 7)
            }
            refreshRulesAndSummaries(syncUsageFromOs = false)
            _uiState.update { it.copy(isLoading = false) }
            WidgetUpdater.updateAll(app)
        }
    }

    fun refreshPermissions() {
        val hasUsage = app.usageRepository.hasUsageStatsPermission()
        val hasA11y = checkAccessibilityEnabled()
        val hasNotif = app.warningNotifier.hasNotificationPermission()
        val pm = app.getSystemService(PowerManager::class.java)
        val batteryExempt = pm?.isIgnoringBatteryOptimizations(app.packageName) == true

        val prevRequired = _uiState.value.permissions.hasRequiredPermissions
        val status = PermissionStatus(
            hasUsageStats = hasUsage,
            hasAccessibilityEnabled = hasA11y,
            isAccessibilityRunning = ScreenTimeService.isRunning,
            hasNotifications = hasNotif,
            isIgnoringBatteryOptimizations = batteryExempt
        )
        _uiState.update { it.copy(permissions = status) }

        if (!prevRequired && status.hasRequiredPermissions) {
            refreshAll()
        }
    }

    private fun checkAccessibilityEnabled(): Boolean {
        val expected = ComponentName(app, ScreenTimeService::class.java).flattenToString()
        val shortName = ComponentName(app, ScreenTimeService::class.java).flattenToShortString()
        val enabled = Settings.Secure.getString(
            app.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.contains(expected) || enabled.contains(shortName)
    }

    fun refreshAll() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true) }
            refreshPermissions()
            val apps = app.installedAppsProvider.getLaunchableApps(forceRefresh = false)
            _uiState.update { it.copy(installedApps = apps) }
            if (app.usageRepository.hasUsageStatsPermission()) {
                app.usageRepository.syncRecentDays(daysBack = 7)
            }
            refreshRulesAndSummaries(syncUsageFromOs = true)
            WidgetUpdater.updateAll(app)
            _uiState.update { it.copy(isRefreshing = false) }
        }
    }

    private suspend fun refreshRulesAndSummaries(syncUsageFromOs: Boolean) = withContext(Dispatchers.IO) {
        val settings = app.settingsStore.getSettings()
        val limits = app.ruleRepository.getAllLimits()
        val groups = app.ruleRepository.getAllGroups()
        val schedules = app.ruleRepository.getAllSchedules()
        val shortFormRules = app.ruleRepository.getShortFormRules()
        val shortFormSeconds = app.ruleRepository.getTodayShortFormSeconds()

        val today = TimeUtils.logicalDateFor(System.currentTimeMillis(), settings.dayStartHour)
        val todaySummary = app.usageRepository.getTodaySummary(forceSyncToday = syncUsageFromOs)
        val batteryReport = BatteryAndBackgroundHelper.collectToday(app, settings.dayStartHour)
        val avgMillis = app.usageRepository.getSevenDayAverageMillis()

        // Evaluate which packages are currently blocked for badge indicators
        val usageMap = todaySummary.apps.associate { it.packageName to it.usageMillis }
        val now = System.currentTimeMillis()
        val blockedSet = todaySummary.apps.mapNotNull { item ->
            val eval = app.ruleRepository.evaluatePackage(item.packageName, usageMap, now)
            if (eval.isBlockedNow) item.packageName else null
        }.toSet()

        val enrichedToday = todaySummary.copy(
            apps = todaySummary.apps.map { it.copy(isBlockedNow = it.packageName in blockedSet) }
        )

        val currentOffset = _uiState.value.selectedWeekOffset
        val thisMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val weekStart = thisMonday.minusWeeks(currentOffset.toLong())
        val weekTotals = app.usageRepository.getWeekTotals(weekStart)
        val currentHistDate = _uiState.value.selectedHistoryDate
        val clampedHistDate = if (currentHistDate.isBefore(weekStart) || currentHistDate.isAfter(weekStart.plusDays(6))) {
            if (currentOffset == 0) today else weekStart.plusDays(6)
        } else currentHistDate
        val histSummary = app.usageRepository.getDaySummary(clampedHistDate, blockedSet)
        val thirtyDay = app.usageRepository.getDailyTotalsRange(today.minusDays(29), today)

        _uiState.update {
            it.copy(
                todaySummary = enrichedToday,
                batteryReport = batteryReport,
                sevenDayAvgMillis = avgMillis,
                limits = limits,
                groups = groups,
                schedules = schedules,
                shortFormRules = shortFormRules,
                todayShortFormSeconds = shortFormSeconds,
                selectedWeekStart = weekStart,
                selectedWeekTotals = weekTotals,
                selectedHistoryDate = clampedHistDate,
                selectedHistoryDaySummary = histSummary,
                thirtyDayTotals = thirtyDay
            )
        }

        // Refresh open app detail if active
        _appDetail.value?.packageName?.let { loadAppDetailInternal(it) }
    }

    fun selectWeekOffset(offset: Int) {
        val clamped = offset.coerceIn(0, 11)
        viewModelScope.launch(Dispatchers.IO) {
            val settings = app.settingsStore.getSettings()
            val today = TimeUtils.logicalDateFor(System.currentTimeMillis(), settings.dayStartHour)
            val thisMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val weekStart = thisMonday.minusWeeks(clamped.toLong())
            val totals = app.usageRepository.getWeekTotals(weekStart)
            val defaultDay = if (clamped == 0) today else weekStart.plusDays(6)
            val summary = app.usageRepository.getDaySummary(defaultDay)
            _uiState.update {
                it.copy(
                    selectedWeekOffset = clamped,
                    selectedWeekStart = weekStart,
                    selectedWeekTotals = totals,
                    selectedHistoryDate = defaultDay,
                    selectedHistoryDaySummary = summary
                )
            }
        }
    }

    fun selectHistoryDate(date: LocalDate) {
        viewModelScope.launch(Dispatchers.IO) {
            val summary = app.usageRepository.getDaySummary(date)
            _uiState.update {
                it.copy(
                    selectedHistoryDate = date,
                    selectedHistoryDaySummary = summary
                )
            }
        }
    }

    fun loadAppDetail(packageName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            loadAppDetailInternal(packageName)
        }
    }

    private suspend fun loadAppDetailInternal(packageName: String) {
        val settings = app.settingsStore.getSettings()
        val history = app.usageRepository.getAppHistory(packageName, days = 7)
        val todayEntry = history.lastOrNull()?.second
        val nonZero = history.dropLast(1).map { it.second.usageMillis }.filter { it > 0L }
        val avg = if (nonZero.isEmpty()) 0L else nonZero.sum() / nonZero.size
        val limit = app.ruleRepository.getLimit(packageName)
        val groups = app.ruleRepository.getAllGroups().filter { packageName in it.packages }
        _appDetail.value = AppDetailUiState(
            packageName = packageName,
            label = app.installedAppsProvider.getAppLabel(packageName),
            todayUsageMillis = todayEntry?.usageMillis ?: 0L,
            todayLaunches = todayEntry?.launches ?: 0,
            sevenDayHistory = history,
            sevenDayAvgMillis = avg,
            limit = limit,
            memberGroups = groups,
            isExcluded = packageName in settings.excludedPackages
        )
    }

    // -------------------------------------------------------------------------
    // Mutations
    // -------------------------------------------------------------------------

    fun saveAppLimit(limit: AppLimit) {
        viewModelScope.launch(Dispatchers.IO) {
            app.ruleRepository.saveLimit(limit)
            WidgetUpdater.updateAll(app)
        }
    }

    fun removeAppLimit(packageName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            app.ruleRepository.removeLimit(packageName)
            WidgetUpdater.updateAll(app)
        }
    }

    fun saveAppGroup(group: AppGroup) {
        viewModelScope.launch(Dispatchers.IO) {
            app.ruleRepository.saveGroup(group)
        }
    }

    fun deleteAppGroup(groupId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            app.ruleRepository.deleteGroup(groupId)
        }
    }

    fun saveBlockSchedule(schedule: BlockSchedule) {
        viewModelScope.launch(Dispatchers.IO) {
            app.ruleRepository.saveSchedule(schedule)
        }
    }

    fun deleteBlockSchedule(scheduleId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            app.ruleRepository.deleteSchedule(scheduleId)
        }
    }

    fun saveShortFormRule(rule: ShortFormRule) {
        viewModelScope.launch(Dispatchers.IO) {
            app.ruleRepository.saveShortFormRule(rule)
        }
    }

    fun setShortFormDailyBudget(minutes: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            app.settingsStore.setShortFormDailyBudgetMinutes(minutes)
        }
    }

    fun startFocusSession(durationMinutes: Int, packages: Set<String>, groupIds: Set<Long>, label: String) {
        viewModelScope.launch(Dispatchers.IO) {
            app.ruleRepository.startFocusSession(durationMinutes, packages, groupIds, label)
            WidgetUpdater.updateAll(app)
        }
    }

    fun startQuickFocus(durationMinutes: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val limits = app.ruleRepository.getAllLimits().filter { it.enabled }.map { it.packageName }.toSet()
            val groups = app.ruleRepository.getAllGroups().filter { it.enabled }.map { it.id }.toSet()
            val topApps = if (limits.isEmpty() && groups.isEmpty()) {
                _uiState.value.todaySummary?.apps?.filterNot { it.isExcluded }?.take(5)?.map { it.packageName }?.toSet().orEmpty()
            } else emptySet()
            app.ruleRepository.startFocusSession(
                durationMinutes = durationMinutes,
                packages = limits + topApps,
                groupIds = groups,
                label = "Focus (${TimeUtils.formatMinutes(durationMinutes)})"
            )
            WidgetUpdater.updateAll(app)
        }
    }

    fun stopFocusSession() {
        viewModelScope.launch(Dispatchers.IO) {
            app.ruleRepository.stopFocusSession()
            WidgetUpdater.updateAll(app)
        }
    }

    fun setDailyGoal(minutes: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            app.settingsStore.setDailyGoalMinutes(minutes)
            WidgetUpdater.updateAll(app)
        }
    }

    fun setDayStartHour(hour: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            app.settingsStore.setDayStartHour(hour)
            if (app.usageRepository.hasUsageStatsPermission()) {
                app.usageRepository.syncRecentDays(daysBack = 7)
            }
            refreshRulesAndSummaries(syncUsageFromOs = true)
            WidgetUpdater.updateAll(app)
        }
    }

    fun setEnforcementMode(mode: EnforcementMode) {
        viewModelScope.launch(Dispatchers.IO) {
            app.settingsStore.setEnforcementMode(mode)
        }
    }

    fun setPin(pin: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            app.settingsStore.setPin(pin)
        }
    }

    suspend fun verifyPin(pin: String): Boolean = app.settingsStore.verifyPin(pin)

    fun setWarningPrefs(warn5m: Boolean, warn1m: Boolean, goalAlert: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            app.settingsStore.setWarningPreferences(warn5m, warn1m, goalAlert)
        }
    }

    fun toggleExcludedPackage(packageName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            app.settingsStore.toggleExcludedPackage(packageName)
            refreshRulesAndSummaries(syncUsageFromOs = false)
            WidgetUpdater.updateAll(app)
        }
    }

    fun setExcludedPackages(packages: Set<String>) {
        viewModelScope.launch(Dispatchers.IO) {
            app.settingsStore.setExcludedPackages(packages)
            refreshRulesAndSummaries(syncUsageFromOs = false)
            WidgetUpdater.updateAll(app)
        }
    }

    suspend fun exportBackupJson(): String = app.ruleRepository.exportBackupJson()

    fun importBackupJson(json: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = app.ruleRepository.importBackupJson(json)
            val msg = result.fold(
                onSuccess = { count -> "Backup restored ($count rules imported)" },
                onFailure = { "Import failed: ${it.message}" }
            )
            _uiState.update { it.copy(statusMessage = msg) }
            refreshRulesAndSummaries(syncUsageFromOs = false)
            WidgetUpdater.updateAll(app)
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun showStatusMessage(msg: String) {
        _uiState.update { it.copy(statusMessage = msg) }
    }
}
