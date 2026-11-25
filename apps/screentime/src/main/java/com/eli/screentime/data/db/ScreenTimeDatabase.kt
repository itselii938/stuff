package com.eli.screentime.data.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Local SQLite persistence for permanent multi-month usage history, app limits,
 * app groups, recurring block schedules, short-form rules, and daily snooze logs.
 * Uses WAL mode and emits a monotonic version counter on mutations for reactive UI updates.
 */
class ScreenTimeDatabase(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DB_NAME,
    null,
    DB_VERSION
) {
    private val _changeVersion = MutableStateFlow(0L)
    val changeVersion: StateFlow<Long> = _changeVersion.asStateFlow()

    private fun notifyChanged() {
        _changeVersion.value = _changeVersion.value + 1L
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE daily_app_usage (
                day_key TEXT NOT NULL,
                package_name TEXT NOT NULL,
                usage_millis INTEGER NOT NULL,
                launches INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (day_key, package_name)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_daily_app_usage_pkg ON daily_app_usage(package_name, day_key)")

        db.execSQL(
            """
            CREATE TABLE hourly_usage (
                day_key TEXT NOT NULL,
                hour INTEGER NOT NULL,
                usage_millis INTEGER NOT NULL,
                PRIMARY KEY (day_key, hour)
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE daily_device_stats (
                day_key TEXT PRIMARY KEY,
                unlocks INTEGER NOT NULL DEFAULT 0,
                total_usage_millis INTEGER NOT NULL DEFAULT 0,
                short_form_seconds INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE app_limits (
                package_name TEXT PRIMARY KEY,
                daily_limit_minutes INTEGER NOT NULL,
                weekend_limit_minutes INTEGER,
                enabled INTEGER NOT NULL DEFAULT 1,
                mindful_pause INTEGER NOT NULL DEFAULT 0,
                strict_override INTEGER
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE app_groups (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                daily_limit_minutes INTEGER NOT NULL,
                enabled INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE app_group_members (
                group_id INTEGER NOT NULL REFERENCES app_groups(id) ON DELETE CASCADE,
                package_name TEXT NOT NULL,
                PRIMARY KEY (group_id, package_name)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_group_members_pkg ON app_group_members(package_name)")

        db.execSQL(
            """
            CREATE TABLE block_schedules (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                start_minute INTEGER NOT NULL,
                end_minute INTEGER NOT NULL,
                days_mask INTEGER NOT NULL,
                enabled INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE schedule_targets (
                schedule_id INTEGER NOT NULL REFERENCES block_schedules(id) ON DELETE CASCADE,
                target_type TEXT NOT NULL,
                target_id TEXT NOT NULL,
                PRIMARY KEY (schedule_id, target_type, target_id)
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE short_form_rules (
                platform_id TEXT PRIMARY KEY,
                enabled INTEGER NOT NULL DEFAULT 0,
                action TEXT NOT NULL DEFAULT 'BLOCK_IMMEDIATELY'
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE snooze_logs (
                day_key TEXT NOT NULL,
                package_name TEXT NOT NULL,
                extra_minutes INTEGER NOT NULL DEFAULT 0,
                snooze_count INTEGER NOT NULL DEFAULT 0,
                ignore_until_millis INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (day_key, package_name)
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Initial v1 schema
    }

    // -------------------------------------------------------------------------
    // Usage Snapshots
    // -------------------------------------------------------------------------

    fun upsertDaySnapshot(
        dayKey: String,
        apps: List<DailyAppUsage>,
        hourlyMillis: LongArray,
        unlocks: Int,
        totalUsageMillis: Long
    ) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val existingShortForm = getShortFormSecondsInternal(db, dayKey)

            db.delete("daily_app_usage", "day_key = ?", arrayOf(dayKey))
            for (app in apps) {
                val cv = ContentValues().apply {
                    put("day_key", dayKey)
                    put("package_name", app.packageName)
                    put("usage_millis", app.usageMillis)
                    put("launches", app.launches)
                }
                db.insertWithOnConflict("daily_app_usage", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }

            db.delete("hourly_usage", "day_key = ?", arrayOf(dayKey))
            for (h in 0 until minOf(24, hourlyMillis.size)) {
                if (hourlyMillis[h] > 0L) {
                    val cv = ContentValues().apply {
                        put("day_key", dayKey)
                        put("hour", h)
                        put("usage_millis", hourlyMillis[h])
                    }
                    db.insertWithOnConflict("hourly_usage", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                }
            }

            val statsCv = ContentValues().apply {
                put("day_key", dayKey)
                put("unlocks", unlocks)
                put("total_usage_millis", totalUsageMillis)
                put("short_form_seconds", existingShortForm)
            }
            db.insertWithOnConflict("daily_device_stats", null, statsCv, SQLiteDatabase.CONFLICT_REPLACE)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        notifyChanged()
    }

    private fun getShortFormSecondsInternal(db: SQLiteDatabase, dayKey: String): Int {
        db.rawQuery(
            "SELECT short_form_seconds FROM daily_device_stats WHERE day_key = ?",
            arrayOf(dayKey)
        ).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    fun getShortFormSeconds(dayKey: String): Int {
        return getShortFormSecondsInternal(readableDatabase, dayKey)
    }

    fun addShortFormSeconds(dayKey: String, deltaSeconds: Int): Int {
        if (deltaSeconds <= 0) return getShortFormSeconds(dayKey)
        val db = writableDatabase
        var updated = 0
        db.beginTransaction()
        try {
            val current = getShortFormSecondsInternal(db, dayKey)
            updated = current + deltaSeconds
            db.execSQL(
                """
                INSERT INTO daily_device_stats (day_key, unlocks, total_usage_millis, short_form_seconds)
                VALUES (?, 0, 0, ?)
                ON CONFLICT(day_key) DO UPDATE SET short_form_seconds = ?
                """.trimIndent(),
                arrayOf<Any>(dayKey, updated, updated)
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        notifyChanged()
        return updated
    }

    fun getDailyAppUsage(dayKey: String): List<DailyAppUsage> {
        val list = mutableListOf<DailyAppUsage>()
        readableDatabase.rawQuery(
            "SELECT day_key, package_name, usage_millis, launches FROM daily_app_usage WHERE day_key = ? ORDER BY usage_millis DESC",
            arrayOf(dayKey)
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    DailyAppUsage(
                        dayKey = c.getString(0),
                        packageName = c.getString(1),
                        usageMillis = c.getLong(2),
                        launches = c.getInt(3)
                    )
                )
            }
        }
        return list
    }

    fun getAppUsageHistory(packageName: String, startDayKey: String, endDayKey: String): Map<String, DailyAppUsage> {
        val result = mutableMapOf<String, DailyAppUsage>()
        readableDatabase.rawQuery(
            """
            SELECT day_key, package_name, usage_millis, launches
            FROM daily_app_usage
            WHERE package_name = ? AND day_key >= ? AND day_key <= ?
            ORDER BY day_key ASC
            """.trimIndent(),
            arrayOf(packageName, startDayKey, endDayKey)
        ).use { c ->
            while (c.moveToNext()) {
                val item = DailyAppUsage(c.getString(0), c.getString(1), c.getLong(2), c.getInt(3))
                result[item.dayKey] = item
            }
        }
        return result
    }

    fun getHourlyUsage(dayKey: String): LongArray {
        val result = LongArray(24)
        readableDatabase.rawQuery(
            "SELECT hour, usage_millis FROM hourly_usage WHERE day_key = ?",
            arrayOf(dayKey)
        ).use { c ->
            while (c.moveToNext()) {
                val hour = c.getInt(0)
                if (hour in 0..23) result[hour] = c.getLong(1)
            }
        }
        return result
    }

    fun getDeviceStats(dayKey: String): DailyDeviceStats? {
        readableDatabase.rawQuery(
            "SELECT day_key, unlocks, total_usage_millis, short_form_seconds FROM daily_device_stats WHERE day_key = ?",
            arrayOf(dayKey)
        ).use { c ->
            return if (c.moveToFirst()) {
                DailyDeviceStats(c.getString(0), c.getInt(1), c.getLong(2), c.getInt(3))
            } else null
        }
    }

    fun getDeviceStatsRange(startDayKey: String, endDayKey: String): Map<String, DailyDeviceStats> {
        val map = mutableMapOf<String, DailyDeviceStats>()
        readableDatabase.rawQuery(
            """
            SELECT day_key, unlocks, total_usage_millis, short_form_seconds
            FROM daily_device_stats
            WHERE day_key >= ? AND day_key <= ?
            """.trimIndent(),
            arrayOf(startDayKey, endDayKey)
        ).use { c ->
            while (c.moveToNext()) {
                val s = DailyDeviceStats(c.getString(0), c.getInt(1), c.getLong(2), c.getInt(3))
                map[s.dayKey] = s
            }
        }
        return map
    }

    // -------------------------------------------------------------------------
    // App Limits
    // -------------------------------------------------------------------------

    fun upsertAppLimit(limit: AppLimit) {
        val cv = ContentValues().apply {
            put("package_name", limit.packageName)
            put("daily_limit_minutes", limit.dailyLimitMinutes)
            if (limit.weekendLimitMinutes != null) put("weekend_limit_minutes", limit.weekendLimitMinutes)
            else putNull("weekend_limit_minutes")
            put("enabled", if (limit.enabled) 1 else 0)
            put("mindful_pause", if (limit.mindfulPauseEnabled) 1 else 0)
            if (limit.strictOverride != null) put("strict_override", if (limit.strictOverride) 1 else 0)
            else putNull("strict_override")
        }
        writableDatabase.insertWithOnConflict("app_limits", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        notifyChanged()
    }

    fun deleteAppLimit(packageName: String) {
        writableDatabase.delete("app_limits", "package_name = ?", arrayOf(packageName))
        notifyChanged()
    }

    fun getAppLimit(packageName: String): AppLimit? {
        readableDatabase.rawQuery(
            "SELECT package_name, daily_limit_minutes, weekend_limit_minutes, enabled, mindful_pause, strict_override FROM app_limits WHERE package_name = ?",
            arrayOf(packageName)
        ).use { c ->
            return if (c.moveToFirst()) readAppLimit(c) else null
        }
    }

    fun getAllAppLimits(): List<AppLimit> {
        val list = mutableListOf<AppLimit>()
        readableDatabase.rawQuery(
            "SELECT package_name, daily_limit_minutes, weekend_limit_minutes, enabled, mindful_pause, strict_override FROM app_limits ORDER BY package_name ASC",
            null
        ).use { c ->
            while (c.moveToNext()) list.add(readAppLimit(c))
        }
        return list
    }

    private fun readAppLimit(c: android.database.Cursor): AppLimit {
        return AppLimit(
            packageName = c.getString(0),
            dailyLimitMinutes = c.getInt(1),
            weekendLimitMinutes = if (c.isNull(2)) null else c.getInt(2),
            enabled = c.getInt(3) != 0,
            mindfulPauseEnabled = c.getInt(4) != 0,
            strictOverride = if (c.isNull(5)) null else (c.getInt(5) != 0)
        )
    }

    // -------------------------------------------------------------------------
    // App Groups
    // -------------------------------------------------------------------------

    fun upsertAppGroup(group: AppGroup): Long {
        val db = writableDatabase
        var groupId = group.id
        db.beginTransaction()
        try {
            val cv = ContentValues().apply {
                put("name", group.name)
                put("daily_limit_minutes", group.dailyLimitMinutes)
                put("enabled", if (group.enabled) 1 else 0)
            }
            if (groupId > 0L) {
                db.update("app_groups", cv, "id = ?", arrayOf(groupId.toString()))
                db.delete("app_group_members", "group_id = ?", arrayOf(groupId.toString()))
            } else {
                groupId = db.insert("app_groups", null, cv)
            }
            for (pkg in group.packages.distinct()) {
                val mcv = ContentValues().apply {
                    put("group_id", groupId)
                    put("package_name", pkg)
                }
                db.insertWithOnConflict("app_group_members", null, mcv, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        notifyChanged()
        return groupId
    }

    fun deleteAppGroup(groupId: Long) {
        writableDatabase.delete("app_groups", "id = ?", arrayOf(groupId.toString()))
        notifyChanged()
    }

    fun getAllAppGroups(): List<AppGroup> {
        val groups = mutableListOf<AppGroup>()
        val db = readableDatabase
        val membersMap = mutableMapOf<Long, MutableList<String>>()
        db.rawQuery("SELECT group_id, package_name FROM app_group_members ORDER BY package_name ASC", null).use { c ->
            while (c.moveToNext()) {
                membersMap.getOrPut(c.getLong(0)) { mutableListOf() }.add(c.getString(1))
            }
        }
        db.rawQuery("SELECT id, name, daily_limit_minutes, enabled FROM app_groups ORDER BY name ASC", null).use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                groups.add(
                    AppGroup(
                        id = id,
                        name = c.getString(1),
                        dailyLimitMinutes = c.getInt(2),
                        enabled = c.getInt(3) != 0,
                        packages = membersMap[id].orEmpty()
                    )
                )
            }
        }
        return groups
    }

    // -------------------------------------------------------------------------
    // Block Schedules
    // -------------------------------------------------------------------------

    fun upsertBlockSchedule(schedule: BlockSchedule): Long {
        val db = writableDatabase
        var scheduleId = schedule.id
        db.beginTransaction()
        try {
            val cv = ContentValues().apply {
                put("name", schedule.name)
                put("start_minute", schedule.startMinuteOfDay)
                put("end_minute", schedule.endMinuteOfDay)
                put("days_mask", schedule.daysOfWeekMask)
                put("enabled", if (schedule.enabled) 1 else 0)
            }
            if (scheduleId > 0L) {
                db.update("block_schedules", cv, "id = ?", arrayOf(scheduleId.toString()))
                db.delete("schedule_targets", "schedule_id = ?", arrayOf(scheduleId.toString()))
            } else {
                scheduleId = db.insert("block_schedules", null, cv)
            }
            for (pkg in schedule.packages.distinct()) {
                val tcv = ContentValues().apply {
                    put("schedule_id", scheduleId)
                    put("target_type", "APP")
                    put("target_id", pkg)
                }
                db.insertWithOnConflict("schedule_targets", null, tcv, SQLiteDatabase.CONFLICT_REPLACE)
            }
            for (gid in schedule.groupIds.distinct()) {
                val tcv = ContentValues().apply {
                    put("schedule_id", scheduleId)
                    put("target_type", "GROUP")
                    put("target_id", gid.toString())
                }
                db.insertWithOnConflict("schedule_targets", null, tcv, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        notifyChanged()
        return scheduleId
    }

    fun deleteBlockSchedule(scheduleId: Long) {
        writableDatabase.delete("block_schedules", "id = ?", arrayOf(scheduleId.toString()))
        notifyChanged()
    }

    fun getAllBlockSchedules(): List<BlockSchedule> {
        val db = readableDatabase
        val pkgTargets = mutableMapOf<Long, MutableList<String>>()
        val groupTargets = mutableMapOf<Long, MutableList<Long>>()
        db.rawQuery("SELECT schedule_id, target_type, target_id FROM schedule_targets", null).use { c ->
            while (c.moveToNext()) {
                val sid = c.getLong(0)
                val type = c.getString(1)
                val tid = c.getString(2)
                if (type == "APP") {
                    pkgTargets.getOrPut(sid) { mutableListOf() }.add(tid)
                } else if (type == "GROUP") {
                    tid.toLongOrNull()?.let { groupTargets.getOrPut(sid) { mutableListOf() }.add(it) }
                }
            }
        }
        val list = mutableListOf<BlockSchedule>()
        db.rawQuery(
            "SELECT id, name, start_minute, end_minute, days_mask, enabled FROM block_schedules ORDER BY start_minute ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                list.add(
                    BlockSchedule(
                        id = id,
                        name = c.getString(1),
                        startMinuteOfDay = c.getInt(2),
                        endMinuteOfDay = c.getInt(3),
                        daysOfWeekMask = c.getInt(4),
                        enabled = c.getInt(5) != 0,
                        packages = pkgTargets[id].orEmpty(),
                        groupIds = groupTargets[id].orEmpty()
                    )
                )
            }
        }
        return list
    }

    // -------------------------------------------------------------------------
    // Short-Form Rules
    // -------------------------------------------------------------------------

    fun upsertShortFormRule(rule: ShortFormRule) {
        val cv = ContentValues().apply {
            put("platform_id", rule.platformId)
            put("enabled", if (rule.enabled) 1 else 0)
            put("action", rule.action.name)
        }
        writableDatabase.insertWithOnConflict("short_form_rules", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        notifyChanged()
    }

    fun getAllShortFormRules(): Map<String, ShortFormRule> {
        val map = mutableMapOf<String, ShortFormRule>()
        readableDatabase.rawQuery("SELECT platform_id, enabled, action FROM short_form_rules", null).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                val enabled = c.getInt(1) != 0
                val action = runCatching { ShortFormAction.valueOf(c.getString(2)) }
                    .getOrDefault(ShortFormAction.BLOCK_IMMEDIATELY)
                map[id] = ShortFormRule(id, enabled, action)
            }
        }
        return map
    }

    // -------------------------------------------------------------------------
    // Snooze Logs
    // -------------------------------------------------------------------------

    fun getSnoozeState(dayKey: String, packageName: String): SnoozeState {
        readableDatabase.rawQuery(
            "SELECT extra_minutes, snooze_count, ignore_until_millis FROM snooze_logs WHERE day_key = ? AND package_name = ?",
            arrayOf(dayKey, packageName)
        ).use { c ->
            return if (c.moveToFirst()) {
                SnoozeState(dayKey, packageName, c.getInt(0), c.getInt(1), c.getLong(2))
            } else {
                SnoozeState(dayKey, packageName)
            }
        }
    }

    fun upsertSnoozeState(state: SnoozeState) {
        val cv = ContentValues().apply {
            put("day_key", state.dayKey)
            put("package_name", state.packageName)
            put("extra_minutes", state.extraMinutes)
            put("snooze_count", state.snoozeCount)
            put("ignore_until_millis", state.ignoreUntilMillis)
        }
        writableDatabase.insertWithOnConflict("snooze_logs", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        notifyChanged()
    }

    fun pruneOldSnoozes(keepFromDayKey: String) {
        writableDatabase.delete("snooze_logs", "day_key < ?", arrayOf(keepFromDayKey))
    }

    companion object {
        private const val DB_NAME = "screentime_v3.db"
        private const val DB_VERSION = 1
    }
}
