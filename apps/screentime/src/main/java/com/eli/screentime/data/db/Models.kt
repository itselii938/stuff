package com.eli.screentime.data.db

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

enum class EnforcementMode {
    STRICT,
    GENTLE
}

enum class ShortFormAction {
    BLOCK_IMMEDIATELY,
    DAILY_BUDGET
}

data class DailyAppUsage(
    val dayKey: String,
    val packageName: String,
    val usageMillis: Long,
    val launches: Int
)

data class HourlyUsage(
    val dayKey: String,
    val hour: Int,
    val usageMillis: Long
)

data class DailyDeviceStats(
    val dayKey: String,
    val unlocks: Int,
    val totalUsageMillis: Long,
    val shortFormSeconds: Int
)

data class AppLimit(
    val packageName: String,
    val dailyLimitMinutes: Int,
    val weekendLimitMinutes: Int? = null,
    val enabled: Boolean = true,
    val mindfulPauseEnabled: Boolean = false,
    val strictOverride: Boolean? = null
) {
    fun effectiveLimitMinutes(date: LocalDate): Int {
        val isWeekend = date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY
        return if (isWeekend && weekendLimitMinutes != null) weekendLimitMinutes else dailyLimitMinutes
    }
}

data class AppGroup(
    val id: Long = 0L,
    val name: String,
    val dailyLimitMinutes: Int,
    val enabled: Boolean = true,
    val packages: List<String> = emptyList()
)

data class BlockSchedule(
    val id: Long = 0L,
    val name: String,
    val startMinuteOfDay: Int,
    val endMinuteOfDay: Int,
    /** Bitmask: bit 0 = Monday .. bit 6 = Sunday */
    val daysOfWeekMask: Int = ALL_DAYS_MASK,
    val enabled: Boolean = true,
    val packages: List<String> = emptyList(),
    val groupIds: List<Long> = emptyList()
) {
    fun isActiveAt(dateTime: ZonedDateTime): Boolean {
        if (!enabled) return false
        val minuteOfDay = dateTime.hour * 60 + dateTime.minute
        return if (startMinuteOfDay <= endMinuteOfDay) {
            val todayBit = dayBit(dateTime.dayOfWeek)
            (daysOfWeekMask and todayBit) != 0 &&
                minuteOfDay >= startMinuteOfDay &&
                minuteOfDay < endMinuteOfDay
        } else {
            // Overnight schedule e.g. 23:00 -> 07:00
            val todayBit = dayBit(dateTime.dayOfWeek)
            val yesterdayBit = dayBit(dateTime.minusDays(1).dayOfWeek)
            ((daysOfWeekMask and todayBit) != 0 && minuteOfDay >= startMinuteOfDay) ||
                ((daysOfWeekMask and yesterdayBit) != 0 && minuteOfDay < endMinuteOfDay)
        }
    }

    companion object {
        const val ALL_DAYS_MASK = 0b1111111
        const val WEEKDAYS_MASK = 0b0011111
        const val WEEKENDS_MASK = 0b1100000

        fun dayBit(dayOfWeek: DayOfWeek): Int = 1 shl (dayOfWeek.value - 1)
    }
}

data class FocusSession(
    val endTimeMillis: Long,
    val packages: Set<String>,
    val groupIds: Set<Long>,
    val label: String = "Focus Session"
) {
    fun isActive(nowMillis: Long = System.currentTimeMillis()): Boolean = endTimeMillis > nowMillis
    fun remainingMillis(nowMillis: Long = System.currentTimeMillis()): Long =
        (endTimeMillis - nowMillis).coerceAtLeast(0L)
}

data class ShortFormRule(
    val platformId: String,
    val enabled: Boolean = false,
    val action: ShortFormAction = ShortFormAction.BLOCK_IMMEDIATELY
)

data class SnoozeState(
    val dayKey: String,
    val packageName: String,
    val extraMinutes: Int = 0,
    val snoozeCount: Int = 0,
    val ignoreUntilMillis: Long = 0L
)

data class AppSettings(
    val dailyGoalMinutes: Int = 180,
    val dayStartHour: Int = 0,
    val enforcementMode: EnforcementMode = EnforcementMode.STRICT,
    val pinHash: String? = null,
    val warnFiveMinutes: Boolean = true,
    val warnOneMinute: Boolean = true,
    val dailyGoalAlert: Boolean = true,
    val excludedPackages: Set<String> = emptySet(),
    val shortFormDailyBudgetMinutes: Int = 15,
    val activeFocusSession: FocusSession? = null,
    val maxGentleSnoozesPerDay: Int = 2
) {
    val hasPin: Boolean get() = !pinHash.isNullOrBlank()
}

data class InstalledApp(
    val packageName: String,
    val label: String,
    val isSystemApp: Boolean
)

data class AppUsageSummary(
    val packageName: String,
    val label: String,
    val usageMillis: Long,
    val launches: Int,
    val limitMinutes: Int? = null,
    val groupName: String? = null,
    val groupLimitMinutes: Int? = null,
    val groupUsageMillis: Long = 0L,
    val isExcluded: Boolean = false,
    val isBlockedNow: Boolean = false,
    val mindfulPauseEnabled: Boolean = false
) {
    val usageMinutes: Int get() = (usageMillis / 60_000L).toInt()
}

data class DayUsageSummary(
    val dayKey: String,
    val date: LocalDate,
    val totalMillis: Long,
    val unlocks: Int,
    val totalLaunches: Int,
    val shortFormSeconds: Int,
    val hourlyMillis: LongArray,
    val apps: List<AppUsageSummary>
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DayUsageSummary) return false
        return dayKey == other.dayKey &&
            date == other.date &&
            totalMillis == other.totalMillis &&
            unlocks == other.unlocks &&
            totalLaunches == other.totalLaunches &&
            shortFormSeconds == other.shortFormSeconds &&
            hourlyMillis.contentEquals(other.hourlyMillis) &&
            apps == other.apps
    }

    override fun hashCode(): Int {
        var result = dayKey.hashCode()
        result = 31 * result + date.hashCode()
        result = 31 * result + totalMillis.hashCode()
        result = 31 * result + unlocks
        result = 31 * result + totalLaunches
        result = 31 * result + shortFormSeconds
        result = 31 * result + hourlyMillis.contentHashCode()
        result = 31 * result + apps.hashCode()
        return result
    }
}

object TimeUtils {
    fun formatDuration(millis: Long, includeSecondsWhenShort: Boolean = false): String {
        val safeMillis = millis.coerceAtLeast(0L)
        val totalSeconds = safeMillis / 1000L
        val totalMinutes = totalSeconds / 60L
        if (totalMinutes == 0L) {
            return when {
                totalSeconds == 0L -> "0m"
                includeSecondsWhenShort -> "${totalSeconds}s"
                else -> "<1m"
            }
        }
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return when {
            hours > 0 && minutes > 0 -> "${hours}h ${minutes}m"
            hours > 0 -> "${hours}h"
            else -> "${minutes}m"
        }
    }

    fun formatMinutes(minutes: Int): String = formatDuration(minutes.coerceAtLeast(0) * 60_000L)

    fun formatMinuteOfDay(minuteOfDay: Int): String {
        val clamped = minuteOfDay.coerceIn(0, 23 * 60 + 59)
        val h = clamped / 60
        val m = clamped % 60
        return "%02d:%02d".format(h, m)
    }

    /**
     * Computes the logical calendar date given a custom dayStartHour (0..5).
     * For example, with dayStartHour = 4, 02:30 AM on Nov 20 still belongs to logical day Nov 19.
     */
    fun logicalDateFor(
        epochMillis: Long,
        dayStartHour: Int,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): LocalDate {
        val zdt = Instant.ofEpochMilli(epochMillis).atZone(zoneId)
        val safeHour = dayStartHour.coerceIn(0, 5)
        return if (zdt.hour < safeHour) zdt.toLocalDate().minusDays(1) else zdt.toLocalDate()
    }

    fun logicalDayBounds(
        date: LocalDate,
        dayStartHour: Int,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Pair<Long, Long> {
        val safeHour = dayStartHour.coerceIn(0, 5)
        val start = ZonedDateTime.of(date, LocalTime.of(safeHour, 0), zoneId)
        val end = ZonedDateTime.of(date.plusDays(1), LocalTime.of(safeHour, 0), zoneId)
        return start.toInstant().toEpochMilli() to end.toInstant().toEpochMilli()
    }

    fun dayKey(date: LocalDate): String = date.toString()

    fun parseDayKey(dayKey: String): LocalDate = LocalDate.parse(dayKey)
}
