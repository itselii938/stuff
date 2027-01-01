package com.eli.screentime.data.rules

import com.eli.screentime.data.db.AppGroup
import com.eli.screentime.data.db.AppLimit
import com.eli.screentime.data.db.AppSettings
import com.eli.screentime.data.db.BlockSchedule
import com.eli.screentime.data.db.EnforcementMode
import com.eli.screentime.data.db.FocusSession
import com.eli.screentime.data.db.ScreenTimeDatabase
import com.eli.screentime.data.db.ShortFormAction
import com.eli.screentime.data.db.ShortFormRule
import com.eli.screentime.data.db.SnoozeState
import com.eli.screentime.data.db.TimeUtils
import com.eli.screentime.data.prefs.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId

enum class BlockReason {
    FOCUS_SESSION,
    SCHEDULE,
    GROUP_LIMIT,
    APP_LIMIT
}

data class RuleEvaluation(
    val packageName: String,
    val isBlockedNow: Boolean,
    val blockReason: BlockReason? = null,
    val reasonTitle: String = "",
    val reasonSubtitle: String = "",
    val usedMillis: Long = 0L,
    val effectiveLimitMillis: Long? = null,
    val remainingMillis: Long? = null,
    val resetAtMillis: Long = 0L,
    val isStrict: Boolean = true,
    val canSnooze: Boolean = false,
    val remainingSnoozes: Int = 0,
    val requiresMindfulPause: Boolean = false
)

/**
 * Pure rule evaluator (100% JVM unit-testable) + persistence facade for limits, groups,
 * schedules, Focus sessions, snoozes, and local JSON backup/restore.
 */
object RuleEvaluator {

    fun evaluate(
        packageName: String,
        usageByPackageMillis: Map<String, Long>,
        appLimit: AppLimit?,
        groups: List<AppGroup>,
        schedules: List<BlockSchedule>,
        settings: AppSettings,
        snoozeState: SnoozeState,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): RuleEvaluation {
        val logicalDate = TimeUtils.logicalDateFor(nowMillis, settings.dayStartHour, zoneId)
        val (_, dayResetMillis) = TimeUtils.logicalDayBounds(logicalDate, settings.dayStartHour, zoneId)
        val nowZdt = Instant.ofEpochMilli(nowMillis).atZone(zoneId)

        val memberGroups = groups.filter { it.enabled && packageName in it.packages }
        val memberGroupIds = memberGroups.map { it.id }.toSet()

        // 1. Active Focus Session (highest precedence, always strict)
        val focus = settings.activeFocusSession
        if (focus != null && focus.isActive(nowMillis)) {
            val targetsApp = packageName in focus.packages ||
                memberGroupIds.any { it in focus.groupIds }
            if (targetsApp) {
                val left = TimeUtils.formatDuration(focus.remainingMillis(nowMillis), includeSecondsWhenShort = true)
                return RuleEvaluation(
                    packageName = packageName,
                    isBlockedNow = true,
                    blockReason = BlockReason.FOCUS_SESSION,
                    reasonTitle = focus.label,
                    reasonSubtitle = "Focus session active • $left remaining",
                    usedMillis = usageByPackageMillis[packageName] ?: 0L,
                    effectiveLimitMillis = 0L,
                    remainingMillis = 0L,
                    resetAtMillis = focus.endTimeMillis,
                    isStrict = true,
                    canSnooze = false,
                    remainingSnoozes = 0
                )
            }
        }

        // 2. Active Block Schedule (always strict while inside window)
        val activeSchedule = schedules.firstOrNull { sched ->
            sched.isActiveAt(nowZdt) && (
                packageName in sched.packages ||
                    memberGroupIds.any { it in sched.groupIds }
                )
        }
        if (activeSchedule != null) {
            val windowText = "${TimeUtils.formatMinuteOfDay(activeSchedule.startMinuteOfDay)} to ${TimeUtils.formatMinuteOfDay(activeSchedule.endMinuteOfDay)}"
            return RuleEvaluation(
                packageName = packageName,
                isBlockedNow = true,
                blockReason = BlockReason.SCHEDULE,
                reasonTitle = activeSchedule.name,
                reasonSubtitle = "Scheduled block active ($windowText)",
                usedMillis = usageByPackageMillis[packageName] ?: 0L,
                effectiveLimitMillis = 0L,
                remainingMillis = 0L,
                resetAtMillis = dayResetMillis,
                isStrict = true,
                canSnooze = false,
                remainingSnoozes = 0
            )
        }

        // Determine strictness for quota-based rules (app override > global enforcement mode)
        val isStrict = appLimit?.strictOverride ?: (settings.enforcementMode == EnforcementMode.STRICT)
        val isIgnoredTemp = !isStrict && snoozeState.ignoreUntilMillis > nowMillis
        val extraMillis = if (isStrict) 0L else snoozeState.extraMinutes * 60_000L
        val remainingSnoozes = if (isStrict) 0 else (settings.maxGentleSnoozesPerDay - snoozeState.snoozeCount).coerceAtLeast(0)

        // Collect all applicable quota constraints (app limit + each group limit) and pick the tightest one
        data class QuotaCandidate(
            val reason: BlockReason,
            val title: String,
            val usedMillis: Long,
            val limitMillis: Long,
            val remainingMillis: Long
        )

        val candidates = mutableListOf<QuotaCandidate>()

        if (appLimit != null && appLimit.enabled) {
            val baseLimitMillis = appLimit.effectiveLimitMinutes(logicalDate) * 60_000L
            val effectiveLimit = baseLimitMillis + extraMillis
            val used = usageByPackageMillis[packageName] ?: 0L
            candidates.add(
                QuotaCandidate(
                    reason = BlockReason.APP_LIMIT,
                    title = "Daily limit reached",
                    usedMillis = used,
                    limitMillis = effectiveLimit,
                    remainingMillis = (effectiveLimit - used).coerceAtLeast(0L)
                )
            )
        }

        for (group in memberGroups) {
            val baseLimitMillis = group.dailyLimitMinutes * 60_000L
            val effectiveLimit = baseLimitMillis + extraMillis
            val groupUsed = group.packages.sumOf { usageByPackageMillis[it] ?: 0L }
            candidates.add(
                QuotaCandidate(
                    reason = BlockReason.GROUP_LIMIT,
                    title = "${group.name} limit reached",
                    usedMillis = groupUsed,
                    limitMillis = effectiveLimit,
                    remainingMillis = (effectiveLimit - groupUsed).coerceAtLeast(0L)
                )
            )
        }

        val tightest = candidates.minByOrNull { it.remainingMillis }
        if (tightest != null) {
            val blocked = !isIgnoredTemp && tightest.usedMillis >= tightest.limitMillis
            val effectiveRemaining = if (isIgnoredTemp) {
                (snoozeState.ignoreUntilMillis - nowMillis).coerceAtLeast(1_000L)
            } else {
                tightest.remainingMillis
            }
            val subtitle = "Used ${TimeUtils.formatDuration(tightest.usedMillis)} of ${TimeUtils.formatDuration(tightest.limitMillis)} today"
            return RuleEvaluation(
                packageName = packageName,
                isBlockedNow = blocked,
                blockReason = if (blocked) tightest.reason else null,
                reasonTitle = tightest.title,
                reasonSubtitle = subtitle,
                usedMillis = tightest.usedMillis,
                effectiveLimitMillis = tightest.limitMillis,
                remainingMillis = effectiveRemaining,
                resetAtMillis = dayResetMillis,
                isStrict = isStrict,
                canSnooze = !isStrict && remainingSnoozes > 0,
                remainingSnoozes = remainingSnoozes,
                requiresMindfulPause = !blocked && appLimit?.mindfulPauseEnabled == true
            )
        }

        return RuleEvaluation(
            packageName = packageName,
            isBlockedNow = false,
            usedMillis = usageByPackageMillis[packageName] ?: 0L,
            effectiveLimitMillis = null,
            remainingMillis = null,
            resetAtMillis = dayResetMillis,
            isStrict = isStrict,
            canSnooze = false,
            remainingSnoozes = 0,
            requiresMindfulPause = appLimit?.mindfulPauseEnabled == true
        )
    }
}

class RuleRepository(
    private val db: ScreenTimeDatabase,
    private val settingsStore: SettingsStore
) {
    fun getAllLimits(): List<AppLimit> = db.getAllAppLimits()
    fun getLimit(packageName: String): AppLimit? = db.getAppLimit(packageName)
    fun saveLimit(limit: AppLimit) = db.upsertAppLimit(limit)
    fun removeLimit(packageName: String) = db.deleteAppLimit(packageName)

    fun getAllGroups(): List<AppGroup> = db.getAllAppGroups()
    fun saveGroup(group: AppGroup): Long = db.upsertAppGroup(group)
    fun deleteGroup(groupId: Long) = db.deleteAppGroup(groupId)

    fun getAllSchedules(): List<BlockSchedule> = db.getAllBlockSchedules()
    fun saveSchedule(schedule: BlockSchedule): Long = db.upsertBlockSchedule(schedule)
    fun deleteSchedule(scheduleId: Long) = db.deleteBlockSchedule(scheduleId)

    fun getShortFormRules(): Map<String, ShortFormRule> = db.getAllShortFormRules()
    fun saveShortFormRule(rule: ShortFormRule) = db.upsertShortFormRule(rule)

    suspend fun evaluatePackage(
        packageName: String,
        usageByPackageMillis: Map<String, Long>,
        nowMillis: Long = System.currentTimeMillis()
    ): RuleEvaluation = withContext(Dispatchers.IO) {
        val settings = settingsStore.getSettings()
        val dayKey = TimeUtils.dayKey(TimeUtils.logicalDateFor(nowMillis, settings.dayStartHour))
        RuleEvaluator.evaluate(
            packageName = packageName,
            usageByPackageMillis = usageByPackageMillis,
            appLimit = db.getAppLimit(packageName),
            groups = db.getAllAppGroups(),
            schedules = db.getAllBlockSchedules(),
            settings = settings,
            snoozeState = db.getSnoozeState(dayKey, packageName),
            nowMillis = nowMillis
        )
    }

    suspend fun grantGentleSnooze(packageName: String, extraMinutes: Int = 5): Boolean = withContext(Dispatchers.IO) {
        val settings = settingsStore.getSettings()
        val now = System.currentTimeMillis()
        val dayKey = TimeUtils.dayKey(TimeUtils.logicalDateFor(now, settings.dayStartHour))
        val current = db.getSnoozeState(dayKey, packageName)
        if (current.snoozeCount >= settings.maxGentleSnoozesPerDay) return@withContext false

        db.upsertSnoozeState(
            current.copy(
                extraMinutes = current.extraMinutes + extraMinutes,
                snoozeCount = current.snoozeCount + 1
            )
        )
        true
    }

    suspend fun startFocusSession(durationMinutes: Int, packages: Set<String>, groupIds: Set<Long>, label: String = "Focus Session") {
        val endTime = System.currentTimeMillis() + durationMinutes.coerceAtLeast(1) * 60_000L
        settingsStore.setActiveFocusSession(
            FocusSession(endTimeMillis = endTime, packages = packages, groupIds = groupIds, label = label)
        )
    }

    suspend fun stopFocusSession() {
        settingsStore.setActiveFocusSession(null)
    }

    suspend fun getTodayShortFormSeconds(): Int = withContext(Dispatchers.IO) {
        val settings = settingsStore.getSettings()
        val key = TimeUtils.dayKey(TimeUtils.logicalDateFor(System.currentTimeMillis(), settings.dayStartHour))
        db.getShortFormSeconds(key)
    }

    suspend fun recordShortFormSeconds(deltaSeconds: Int): Int = withContext(Dispatchers.IO) {
        val settings = settingsStore.getSettings()
        val key = TimeUtils.dayKey(TimeUtils.logicalDateFor(System.currentTimeMillis(), settings.dayStartHour))
        db.addShortFormSeconds(key, deltaSeconds)
    }

    /**
     * Exports all rules & settings to a portable JSON string for local backup.
     */
    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        val settings = settingsStore.getSettings()
        val root = JSONObject()
        root.put("version", 3)
        root.put("exportedAt", System.currentTimeMillis())

        root.put("settings", JSONObject().apply {
            put("dailyGoalMinutes", settings.dailyGoalMinutes)
            put("dayStartHour", settings.dayStartHour)
            put("enforcementMode", settings.enforcementMode.name)
            put("warnFiveMinutes", settings.warnFiveMinutes)
            put("warnOneMinute", settings.warnOneMinute)
            put("dailyGoalAlert", settings.dailyGoalAlert)
            put("shortFormDailyBudgetMinutes", settings.shortFormDailyBudgetMinutes)
            put("excludedPackages", JSONArray(settings.excludedPackages.toList()))
        })

        val limitsArr = JSONArray()
        for (l in db.getAllAppLimits()) {
            limitsArr.put(JSONObject().apply {
                put("packageName", l.packageName)
                put("dailyLimitMinutes", l.dailyLimitMinutes)
                if (l.weekendLimitMinutes != null) put("weekendLimitMinutes", l.weekendLimitMinutes)
                put("enabled", l.enabled)
                put("mindfulPauseEnabled", l.mindfulPauseEnabled)
                if (l.strictOverride != null) put("strictOverride", l.strictOverride)
            })
        }
        root.put("limits", limitsArr)

        val groupsArr = JSONArray()
        for (g in db.getAllAppGroups()) {
            groupsArr.put(JSONObject().apply {
                put("name", g.name)
                put("dailyLimitMinutes", g.dailyLimitMinutes)
                put("enabled", g.enabled)
                put("packages", JSONArray(g.packages))
            })
        }
        root.put("groups", groupsArr)

        val schedulesArr = JSONArray()
        for (s in db.getAllBlockSchedules()) {
            schedulesArr.put(JSONObject().apply {
                put("name", s.name)
                put("startMinuteOfDay", s.startMinuteOfDay)
                put("endMinuteOfDay", s.endMinuteOfDay)
                put("daysOfWeekMask", s.daysOfWeekMask)
                put("enabled", s.enabled)
                put("packages", JSONArray(s.packages))
                put("groupIds", JSONArray(s.groupIds))
            })
        }
        root.put("schedules", schedulesArr)

        val sfArr = JSONArray()
        for (r in db.getAllShortFormRules().values) {
            sfArr.put(JSONObject().apply {
                put("platformId", r.platformId)
                put("enabled", r.enabled)
                put("action", r.action.name)
            })
        }
        root.put("shortFormRules", sfArr)

        root.toString(2)
    }

    suspend fun importBackupJson(json: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val root = JSONObject(json)
            var count = 0

            root.optJSONObject("settings")?.let { s ->
                if (s.has("dailyGoalMinutes")) settingsStore.setDailyGoalMinutes(s.getInt("dailyGoalMinutes"))
                if (s.has("dayStartHour")) settingsStore.setDayStartHour(s.getInt("dayStartHour"))
                s.optString("enforcementMode").takeIf { it.isNotBlank() }?.let {
                    runCatching { EnforcementMode.valueOf(it) }.getOrNull()?.let { m ->
                        settingsStore.setEnforcementMode(m)
                    }
                }
                settingsStore.setWarningPreferences(
                    warn5m = s.optBoolean("warnFiveMinutes", true),
                    warn1m = s.optBoolean("warnOneMinute", true),
                    goalAlert = s.optBoolean("dailyGoalAlert", true)
                )
                if (s.has("shortFormDailyBudgetMinutes")) {
                    settingsStore.setShortFormDailyBudgetMinutes(s.getInt("shortFormDailyBudgetMinutes"))
                }
                s.optJSONArray("excludedPackages")?.let { arr ->
                    val set = (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }.toSet()
                    settingsStore.setExcludedPackages(set)
                }
            }

            root.optJSONArray("limits")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    db.upsertAppLimit(
                        AppLimit(
                            packageName = o.getString("packageName"),
                            dailyLimitMinutes = o.getInt("dailyLimitMinutes"),
                            weekendLimitMinutes = if (o.has("weekendLimitMinutes")) o.getInt("weekendLimitMinutes") else null,
                            enabled = o.optBoolean("enabled", true),
                            mindfulPauseEnabled = o.optBoolean("mindfulPauseEnabled", false),
                            strictOverride = if (o.has("strictOverride")) o.getBoolean("strictOverride") else null
                        )
                    )
                    count++
                }
            }

            root.optJSONArray("groups")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val pkgsArr = o.optJSONArray("packages")
                    val pkgs = if (pkgsArr != null) {
                        (0 until pkgsArr.length()).map { pkgsArr.getString(it) }
                    } else emptyList()
                    db.upsertAppGroup(
                        AppGroup(
                            name = o.getString("name"),
                            dailyLimitMinutes = o.getInt("dailyLimitMinutes"),
                            enabled = o.optBoolean("enabled", true),
                            packages = pkgs
                        )
                    )
                    count++
                }
            }

            root.optJSONArray("schedules")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val pkgsArr = o.optJSONArray("packages")
                    val pkgs = if (pkgsArr != null) {
                        (0 until pkgsArr.length()).map { pkgsArr.getString(it) }
                    } else emptyList()
                    val groupIdsArr = o.optJSONArray("groupIds")
                    val groupIds = if (groupIdsArr != null) {
                        (0 until groupIdsArr.length()).map { groupIdsArr.getLong(it) }
                    } else emptyList()
                    db.upsertBlockSchedule(
                        BlockSchedule(
                            name = o.getString("name"),
                            startMinuteOfDay = o.getInt("startMinuteOfDay"),
                            endMinuteOfDay = o.getInt("endMinuteOfDay"),
                            daysOfWeekMask = o.optInt("daysOfWeekMask", BlockSchedule.ALL_DAYS_MASK),
                            enabled = o.optBoolean("enabled", true),
                            packages = pkgs,
                            groupIds = groupIds
                        )
                    )
                    count++
                }
            }

            root.optJSONArray("shortFormRules")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val action = runCatching { ShortFormAction.valueOf(o.optString("action")) }
                        .getOrDefault(ShortFormAction.BLOCK_IMMEDIATELY)
                    db.upsertShortFormRule(
                        ShortFormRule(
                            platformId = o.getString("platformId"),
                            enabled = o.optBoolean("enabled", false),
                            action = action
                        )
                    )
                    count++
                }
            }

            count
        }
    }
}
