package com.eli.screentime.data.usage

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import com.eli.screentime.data.db.AppGroup
import com.eli.screentime.data.db.AppLimit
import com.eli.screentime.data.db.AppUsageSummary
import com.eli.screentime.data.db.DailyAppUsage
import com.eli.screentime.data.db.DayUsageSummary
import com.eli.screentime.data.db.ScreenTimeDatabase
import com.eli.screentime.data.db.TimeUtils
import com.eli.screentime.data.prefs.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

/**
 * Coordinates live UsageStatsManager.queryEvents() parsing with persistent SQLite history.
 * Ensures accurate local-day boundaries (including custom dayStartHour), live active-session
 * counting, and permanent multi-month history beyond Android's ~7-day raw event buffer.
 */
class UsageRepository(
    private val context: Context,
    private val db: ScreenTimeDatabase,
    private val settingsStore: SettingsStore,
    private val appsProvider: InstalledAppsProvider
) {
    private val usageStatsManager: UsageStatsManager?
        get() = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager

    @Suppress("DEPRECATION")
    fun hasUsageStatsPermission(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /**
     * Syncs the last [daysBack] logical days (including today up to now) from UsageEvents into SQLite.
     * Safe to call from WorkManager or on app launch on Dispatchers.IO.
     */
    suspend fun syncRecentDays(daysBack: Int = 7) = withContext(Dispatchers.IO) {
        if (!hasUsageStatsPermission()) return@withContext
        val usm = usageStatsManager ?: return@withContext
        val settings = settingsStore.getSettings()
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val today = TimeUtils.logicalDateFor(now, settings.dayStartHour, zone)
        val nonCountable = appsProvider.getNonCountablePackages()

        val safeDays = daysBack.coerceIn(1, 10)
        val oldestDate = today.minusDays((safeDays - 1).toLong())
        val (oldestStart, _) = TimeUtils.logicalDayBounds(oldestDate, settings.dayStartHour, zone)
        // 12-hour lookback for leading-edge sessions
        val queryStart = (oldestStart - LOOKBACK_MILLIS).coerceAtLeast(0L)
        val rawEvents = queryRawEvents(usm, queryStart, now)

        for (offset in (safeDays - 1) downTo 0) {
            val date = today.minusDays(offset.toLong())
            val key = TimeUtils.dayKey(date)
            val (dayStart, dayEnd) = TimeUtils.logicalDayBounds(date, settings.dayStartHour, zone)
            val effectiveEnd = if (offset == 0) minOf(now, dayEnd) else dayEnd
            val isLive = offset == 0

            val dayEvents = rawEvents.filter { it.timestamp in (dayStart - LOOKBACK_MILLIS)..effectiveEnd }
            val parsed = UsageEventParser.parse(
                events = dayEvents,
                windowStart = dayStart,
                windowEnd = effectiveEnd,
                nonCountablePackages = nonCountable,
                excludedFromTotalPackages = settings.excludedPackages,
                zoneId = zone,
                isLiveWindow = isLive
            )

            // Do not overwrite rich historical SQLite data with an empty window if Android purged old raw events
            val existingStats = db.getDeviceStats(key)
            val shouldWrite = isLive || parsed.totalUsageMillis > 0L || existingStats == null || existingStats.totalUsageMillis == 0L
            if (shouldWrite) {
                val dailyApps = parsed.apps.values.map {
                    DailyAppUsage(key, it.packageName, it.usageMillis, it.launches)
                }
                db.upsertDaySnapshot(
                    dayKey = key,
                    apps = dailyApps,
                    hourlyMillis = parsed.hourlyMillis,
                    unlocks = parsed.unlocks,
                    totalUsageMillis = parsed.totalUsageMillis
                )
            }
        }
    }

    /**
     * Fast live query for today's usage (for Dashboard & enforcement).
     * Also updates today's SQLite snapshot so widgets and history stay fresh.
     */
    suspend fun getTodaySummary(
        activeBlockedPackages: Set<String> = emptySet(),
        forceSyncToday: Boolean = true
    ): DayUsageSummary = withContext(Dispatchers.IO) {
        val settings = settingsStore.getSettings()
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val today = TimeUtils.logicalDateFor(now, settings.dayStartHour, zone)

        if (forceSyncToday && hasUsageStatsPermission()) {
            syncSingleDayLive(today, now, settings.dayStartHour, settings.excludedPackages, zone)
        }
        buildDaySummaryFromDb(today, settings.excludedPackages, activeBlockedPackages)
    }

    /**
     * Lightweight, accurate live usage query for today used by ScreenTimeService when an app
     * enters the foreground (avoids loading icons or all app metadata).
     */
    fun getLiveTodayUsageMapSync(
        dayStartHour: Int,
        excludedPackages: Set<String>,
        nowMillis: Long = System.currentTimeMillis()
    ): ParsedUsageWindow {
        val usm = usageStatsManager ?: return ParsedUsageWindow(emptyMap(), LongArray(24), 0L, 0, null)
        if (!hasUsageStatsPermission()) return ParsedUsageWindow(emptyMap(), LongArray(24), 0L, 0, null)

        val zone = ZoneId.systemDefault()
        val today = TimeUtils.logicalDateFor(nowMillis, dayStartHour, zone)
        val (dayStart, dayEnd) = TimeUtils.logicalDayBounds(today, dayStartHour, zone)
        val effectiveEnd = minOf(nowMillis, dayEnd)
        val rawEvents = queryRawEvents(usm, (dayStart - LOOKBACK_MILLIS).coerceAtLeast(0L), effectiveEnd)
        return UsageEventParser.parse(
            events = rawEvents,
            windowStart = dayStart,
            windowEnd = effectiveEnd,
            nonCountablePackages = appsProvider.getNonCountablePackages(),
            excludedFromTotalPackages = excludedPackages,
            zoneId = zone,
            isLiveWindow = true
        )
    }

    suspend fun getDaySummary(
        date: LocalDate,
        activeBlockedPackages: Set<String> = emptySet()
    ): DayUsageSummary = withContext(Dispatchers.IO) {
        val settings = settingsStore.getSettings()
        val today = TimeUtils.logicalDateFor(System.currentTimeMillis(), settings.dayStartHour)
        if (date == today && hasUsageStatsPermission()) {
            syncSingleDayLive(today, System.currentTimeMillis(), settings.dayStartHour, settings.excludedPackages, ZoneId.systemDefault())
        }
        buildDaySummaryFromDb(date, settings.excludedPackages, activeBlockedPackages)
    }

    suspend fun getWeekTotals(weekStartMonday: LocalDate): List<Pair<LocalDate, Long>> = withContext(Dispatchers.IO) {
        val weekEnd = weekStartMonday.plusDays(6)
        val statsMap = db.getDeviceStatsRange(TimeUtils.dayKey(weekStartMonday), TimeUtils.dayKey(weekEnd))
        (0L..6L).map { offset ->
            val date = weekStartMonday.plusDays(offset)
            val total = statsMap[TimeUtils.dayKey(date)]?.totalUsageMillis ?: 0L
            date to total
        }
    }

    suspend fun getDailyTotalsRange(startDate: LocalDate, endDate: LocalDate): List<Pair<LocalDate, Long>> =
        withContext(Dispatchers.IO) {
            val statsMap = db.getDeviceStatsRange(TimeUtils.dayKey(startDate), TimeUtils.dayKey(endDate))
            val result = mutableListOf<Pair<LocalDate, Long>>()
            var cursor = startDate
            while (!cursor.isAfter(endDate)) {
                result.add(cursor to (statsMap[TimeUtils.dayKey(cursor)]?.totalUsageMillis ?: 0L))
                cursor = cursor.plusDays(1)
            }
            result
        }

    /**
     * Average daily total over the previous 7 completed days (excluding today so partial days don't skew the average).
     */
    suspend fun getSevenDayAverageMillis(): Long = withContext(Dispatchers.IO) {
        val settings = settingsStore.getSettings()
        val today = TimeUtils.logicalDateFor(System.currentTimeMillis(), settings.dayStartHour)
        val start = today.minusDays(7)
        val end = today.minusDays(1)
        val stats = db.getDeviceStatsRange(TimeUtils.dayKey(start), TimeUtils.dayKey(end))
        val nonZeroDays = stats.values.filter { it.totalUsageMillis > 0L }
        if (nonZeroDays.isEmpty()) 0L else nonZeroDays.sumOf { it.totalUsageMillis } / nonZeroDays.size
    }

    suspend fun getAppHistory(packageName: String, days: Int = 7): List<Pair<LocalDate, DailyAppUsage>> =
        withContext(Dispatchers.IO) {
            val settings = settingsStore.getSettings()
            val today = TimeUtils.logicalDateFor(System.currentTimeMillis(), settings.dayStartHour)
            val start = today.minusDays((days - 1).toLong())
            val map = db.getAppUsageHistory(packageName, TimeUtils.dayKey(start), TimeUtils.dayKey(today))
            (0 until days).map { i ->
                val date = start.plusDays(i.toLong())
                val key = TimeUtils.dayKey(date)
                date to (map[key] ?: DailyAppUsage(key, packageName, 0L, 0))
            }
        }

    private fun syncSingleDayLive(
        today: LocalDate,
        nowMillis: Long,
        dayStartHour: Int,
        excludedPackages: Set<String>,
        zone: ZoneId
    ) {
        val usm = usageStatsManager ?: return
        val (dayStart, dayEnd) = TimeUtils.logicalDayBounds(today, dayStartHour, zone)
        val effectiveEnd = minOf(nowMillis, dayEnd)
        val rawEvents = queryRawEvents(usm, (dayStart - LOOKBACK_MILLIS).coerceAtLeast(0L), effectiveEnd)
        val parsed = UsageEventParser.parse(
            events = rawEvents,
            windowStart = dayStart,
            windowEnd = effectiveEnd,
            nonCountablePackages = appsProvider.getNonCountablePackages(),
            excludedFromTotalPackages = excludedPackages,
            zoneId = zone,
            isLiveWindow = true
        )
        val key = TimeUtils.dayKey(today)
        val dailyApps = parsed.apps.values.map {
            DailyAppUsage(key, it.packageName, it.usageMillis, it.launches)
        }
        db.upsertDaySnapshot(
            dayKey = key,
            apps = dailyApps,
            hourlyMillis = parsed.hourlyMillis,
            unlocks = parsed.unlocks,
            totalUsageMillis = parsed.totalUsageMillis
        )
    }

    private fun buildDaySummaryFromDb(
        date: LocalDate,
        excludedPackages: Set<String>,
        activeBlockedPackages: Set<String>
    ): DayUsageSummary {
        val key = TimeUtils.dayKey(date)
        val rawApps = db.getDailyAppUsage(key)
        val hourly = db.getHourlyUsage(key)
        val stats = db.getDeviceStats(key)
        val limitsMap: Map<String, AppLimit> = db.getAllAppLimits().associateBy { it.packageName }
        val groups: List<AppGroup> = db.getAllAppGroups().filter { it.enabled }

        val usageByPkg = rawApps.associate { it.packageName to it.usageMillis }
        val pkgToGroup = mutableMapOf<String, AppGroup>()
        for (g in groups) {
            for (p in g.packages) {
                if (p !in pkgToGroup) pkgToGroup[p] = g
            }
        }

        val summaries = rawApps.map { app ->
            val limit = limitsMap[app.packageName]
            val group = pkgToGroup[app.packageName]
            val groupUsage = group?.packages?.sumOf { usageByPkg[it] ?: 0L } ?: 0L
            AppUsageSummary(
                packageName = app.packageName,
                label = appsProvider.getAppLabel(app.packageName),
                usageMillis = app.usageMillis,
                launches = app.launches,
                limitMinutes = limit?.takeIf { it.enabled }?.effectiveLimitMinutes(date),
                groupName = group?.name,
                groupLimitMinutes = group?.dailyLimitMinutes,
                groupUsageMillis = groupUsage,
                isExcluded = app.packageName in excludedPackages,
                isBlockedNow = app.packageName in activeBlockedPackages,
                mindfulPauseEnabled = limit?.mindfulPauseEnabled == true
            )
        }.sortedByDescending { it.usageMillis }

        val recomputedTotal = summaries.filterNot { it.isExcluded }.sumOf { it.usageMillis }
        return DayUsageSummary(
            dayKey = key,
            date = date,
            totalMillis = recomputedTotal,
            unlocks = stats?.unlocks ?: 0,
            totalLaunches = summaries.sumOf { it.launches },
            shortFormSeconds = stats?.shortFormSeconds ?: 0,
            hourlyMillis = hourly,
            apps = summaries
        )
    }

    private fun queryRawEvents(
        usm: UsageStatsManager,
        startMillis: Long,
        endMillis: Long
    ): List<RawUsageEvent> {
        if (endMillis <= startMillis) return emptyList()
        val events = runCatching { usm.queryEvents(startMillis, endMillis) }.getOrNull() ?: return emptyList()
        val result = ArrayList<RawUsageEvent>(256)
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val type = event.eventType
            if (type == UsageEventParser.ACTIVITY_RESUMED ||
                type == UsageEventParser.ACTIVITY_PAUSED ||
                type == UsageEventParser.ACTIVITY_STOPPED ||
                type == UsageEventParser.SCREEN_INTERACTIVE ||
                type == UsageEventParser.SCREEN_NON_INTERACTIVE ||
                type == UsageEventParser.KEYGUARD_SHOWN ||
                type == UsageEventParser.KEYGUARD_HIDDEN ||
                type == UsageEventParser.DEVICE_SHUTDOWN ||
                type == UsageEventParser.DEVICE_STARTUP
            ) {
                result.add(
                    RawUsageEvent(
                        packageName = event.packageName ?: "",
                        eventType = type,
                        timestamp = event.timeStamp
                    )
                )
            }
        }
        return result
    }

    companion object {
        private const val LOOKBACK_MILLIS = 12L * 60L * 60L * 1000L
    }
}
