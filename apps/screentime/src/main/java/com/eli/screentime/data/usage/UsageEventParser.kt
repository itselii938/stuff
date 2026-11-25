package com.eli.screentime.data.usage

import java.time.Instant
import java.time.ZoneId

/**
 * Framework-independent representation of a UsageEvents.Event so the parser is 100% JVM unit-testable.
 */
data class RawUsageEvent(
    val packageName: String,
    val eventType: Int,
    val timestamp: Long
)

data class ParsedAppUsage(
    val packageName: String,
    val usageMillis: Long,
    val launches: Int
)

data class ParsedUsageWindow(
    val apps: Map<String, ParsedAppUsage>,
    val hourlyMillis: LongArray,
    val totalUsageMillis: Long,
    val unlocks: Int,
    val activePackageAtEnd: String?
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ParsedUsageWindow) return false
        return apps == other.apps &&
            hourlyMillis.contentEquals(other.hourlyMillis) &&
            totalUsageMillis == other.totalUsageMillis &&
            unlocks == other.unlocks &&
            activePackageAtEnd == other.activePackageAtEnd
    }

    override fun hashCode(): Int {
        var result = apps.hashCode()
        result = 31 * result + hourlyMillis.contentHashCode()
        result = 31 * result + totalUsageMillis.hashCode()
        result = 31 * result + unlocks
        result = 31 * result + (activePackageAtEnd?.hashCode() ?: 0)
        return result
    }
}

/**
 * Pure Kotlin state machine that reconstructs exact foreground usage sessions, hourly buckets,
 * app launches, and device unlocks from UsageStatsManager.queryEvents().
 *
 * Handles:
 * - Leading-edge sessions (apps opened before windowStart that remain active across windowStart)
 * - Live ongoing sessions (currently open app at windowEnd when screen is on)
 * - Screen-off / keyguard / device shutdown events interrupting active sessions
 * - Clock skew / orphaned pause events / duplicate activity resumes inside the same app
 * - Accurate splitting across wall-clock hour boundaries (00..23)
 */
object UsageEventParser {

    // Mirrors android.app.usage.UsageEvents.Event constants so tests run on plain JVM
    const val ACTIVITY_RESUMED = 1          // MOVE_TO_FOREGROUND
    const val ACTIVITY_PAUSED = 2           // MOVE_TO_BACKGROUND
    const val SCREEN_INTERACTIVE = 15
    const val SCREEN_NON_INTERACTIVE = 16
    const val KEYGUARD_SHOWN = 17
    const val KEYGUARD_HIDDEN = 18
    const val ACTIVITY_STOPPED = 23
    const val DEVICE_SHUTDOWN = 26
    const val DEVICE_STARTUP = 27

    private const val LAUNCH_DEBOUNCE_MILLIS = 1_500L
    private const val MAX_STALE_OPEN_SESSION_MILLIS = 4L * 60L * 60L * 1000L // 4h sanity cap for missing pause/screen-off

    fun parse(
        events: List<RawUsageEvent>,
        windowStart: Long,
        windowEnd: Long,
        nonCountablePackages: Set<String> = emptySet(),
        excludedFromTotalPackages: Set<String> = emptySet(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        isLiveWindow: Boolean = false
    ): ParsedUsageWindow {
        if (windowEnd <= windowStart) {
            return ParsedUsageWindow(emptyMap(), LongArray(24), 0L, 0, null)
        }

        val sorted = events.sortedBy { it.timestamp }
        val appDuration = mutableMapOf<String, Long>()
        val appLaunches = mutableMapOf<String, Int>()
        val hourlyMillis = LongArray(24)

        var activePackage: String? = null
        var activeStart: Long = 0L
        var lastCountedPackage: String? = null
        var lastResumeTimestamp: Long = Long.MIN_VALUE
        var screenInteractive = true
        var keyguardHiddenCount = 0
        var screenInteractiveCount = 0

        fun closeSession(endTime: Long) {
            val pkg = activePackage ?: return
            activePackage = null
            if (endTime <= activeStart) return

            val clippedStart = maxOf(activeStart, windowStart)
            val clippedEnd = minOf(endTime, windowEnd)
            if (clippedEnd <= clippedStart) return

            val duration = clippedEnd - clippedStart
            if (pkg in nonCountablePackages) return

            appDuration[pkg] = (appDuration[pkg] ?: 0L) + duration
            if (pkg !in excludedFromTotalPackages) {
                addToHourlyBuckets(clippedStart, clippedEnd, hourlyMillis, zoneId)
            }
        }

        for (event in sorted) {
            val ts = event.timestamp
            if (ts > windowEnd) break

            when (event.eventType) {
                ACTIVITY_RESUMED -> {
                    val pkg = event.packageName
                    if (pkg.isBlank()) continue

                    if (activePackage != null && activePackage != pkg) {
                        closeSession(ts)
                    }

                    if (activePackage == null) {
                        activePackage = pkg
                        activeStart = ts
                    }

                    // Count launch if within [windowStart, windowEnd] and switching to a distinct app
                    // (or re-opening same app after debounce gap when returning from another app/screen-off)
                    if (ts >= windowStart && pkg !in nonCountablePackages) {
                        val isNewApp = pkg != lastCountedPackage
                        val isAfterGap = (ts - lastResumeTimestamp) > LAUNCH_DEBOUNCE_MILLIS
                        if (isNewApp || isAfterGap) {
                            if (isNewApp) {
                                appLaunches[pkg] = (appLaunches[pkg] ?: 0) + 1
                            }
                        }
                        lastCountedPackage = pkg
                        lastResumeTimestamp = ts
                    } else if (ts >= windowStart && pkg in nonCountablePackages) {
                        // Going to launcher/home resets lastCountedPackage so re-opening the same app counts as a new launch
                        lastCountedPackage = null
                    }
                    screenInteractive = true
                }

                ACTIVITY_PAUSED, ACTIVITY_STOPPED -> {
                    if (activePackage == event.packageName) {
                        closeSession(ts)
                    }
                }

                SCREEN_NON_INTERACTIVE, KEYGUARD_SHOWN, DEVICE_SHUTDOWN -> {
                    closeSession(ts)
                    if (ts >= windowStart) {
                        lastCountedPackage = null
                    }
                    screenInteractive = false
                }

                DEVICE_STARTUP -> {
                    // Any unclosed session prior to startup is orphaned across reboot; drop without counting
                    activePackage = null
                    screenInteractive = false
                }

                SCREEN_INTERACTIVE -> {
                    screenInteractive = true
                    if (ts in windowStart..windowEnd) {
                        screenInteractiveCount++
                    }
                }

                KEYGUARD_HIDDEN -> {
                    screenInteractive = true
                    if (ts in windowStart..windowEnd) {
                        keyguardHiddenCount++
                    }
                }
            }
        }

        // Handle an app still in the foreground at windowEnd
        val stillActivePackage = activePackage
        if (stillActivePackage != null && screenInteractive) {
            val elapsedSinceStart = windowEnd - activeStart
            if (elapsedSinceStart in 1..MAX_STALE_OPEN_SESSION_MILLIS || isLiveWindow) {
                val safeEnd = if (elapsedSinceStart > MAX_STALE_OPEN_SESSION_MILLIS) {
                    activeStart + MAX_STALE_OPEN_SESSION_MILLIS
                } else {
                    windowEnd
                }
                closeSession(safeEnd)
            }
        }

        val allPackages = (appDuration.keys + appLaunches.keys)
        val appsMap = allPackages.associateWith { pkg ->
            ParsedAppUsage(
                packageName = pkg,
                usageMillis = appDuration[pkg] ?: 0L,
                launches = appLaunches[pkg] ?: 0
            )
        }.filterValues { it.usageMillis > 0L || it.launches > 0 }

        val totalUsage = appsMap.values
            .filter { it.packageName !in excludedFromTotalPackages }
            .sumOf { it.usageMillis }

        val unlocks = if (keyguardHiddenCount > 0) keyguardHiddenCount else screenInteractiveCount

        return ParsedUsageWindow(
            apps = appsMap,
            hourlyMillis = hourlyMillis,
            totalUsageMillis = totalUsage,
            unlocks = unlocks,
            activePackageAtEnd = if (screenInteractive) stillActivePackage else null
        )
    }

    private fun addToHourlyBuckets(
        startMillis: Long,
        endMillis: Long,
        hourlyMillis: LongArray,
        zoneId: ZoneId
    ) {
        var cursor = startMillis
        while (cursor < endMillis) {
            val zdt = Instant.ofEpochMilli(cursor).atZone(zoneId)
            val hour = zdt.hour
            val nextHourStart = zdt
                .withMinute(0)
                .withSecond(0)
                .withNano(0)
                .plusHours(1)
                .toInstant()
                .toEpochMilli()
            val sliceEnd = minOf(endMillis, nextHourStart)
            if (sliceEnd > cursor && hour in 0..23) {
                hourlyMillis[hour] += (sliceEnd - cursor)
            }
            cursor = if (sliceEnd > cursor) sliceEnd else endMillis
        }
    }
}
