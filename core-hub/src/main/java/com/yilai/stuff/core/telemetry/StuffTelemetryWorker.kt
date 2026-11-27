package com.yilai.stuff.core.telemetry

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

private val NZ_ZONE: ZoneId = ZoneId.of("Pacific/Auckland")
private val WINDOW_START = LocalTime.of(20, 0)
private val WINDOW_END = LocalTime.of(6, 0)
private const val WORK_NAME = "stuff-telemetry-weekly"

object StuffTelemetryScheduler {

    /** Friday 20:00 through Saturday 06:00, New Zealand time. */
    fun isInWindow(now: ZonedDateTime = ZonedDateTime.now(NZ_ZONE)): Boolean {
        val day = now.dayOfWeek
        val time = now.toLocalTime()
        return (day == DayOfWeek.FRIDAY && !time.isBefore(WINDOW_START)) ||
            (day == DayOfWeek.SATURDAY && time.isBefore(WINDOW_END))
    }

    fun nextWindowStart(now: ZonedDateTime = ZonedDateTime.now(NZ_ZONE)): ZonedDateTime {
        if (isInWindow(now)) return now
        var candidate = now.with(WINDOW_START)
        val daysAhead = (DayOfWeek.FRIDAY.value - now.dayOfWeek.value + 7) % 7
        candidate = candidate.plusDays(daysAhead.toLong())
        if (!candidate.isAfter(now)) candidate = candidate.plusWeeks(1)
        return candidate
    }

    fun schedule(context: Context) {
        val delay = Duration.between(ZonedDateTime.now(NZ_ZONE), nextWindowStart()).toMillis()
            .coerceAtLeast(0L)
        val request = OneTimeWorkRequestBuilder<StuffTelemetryWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }
}

class StuffTelemetryWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        if (!StuffTelemetry.isOptedIn(context)) return Result.success()
        if (!StuffTelemetryScheduler.isInWindow()) {
            StuffTelemetryScheduler.schedule(context)
            return Result.success()
        }
        if (!networkAllows(context)) {
            // Still inside the window; let WorkManager back off and try again.
            return Result.retry()
        }
        val report = StuffTelemetry.buildReport(context) ?: return Result.success()
        val newest = StuffTelemetry.newestEventId(context)
        val uploaded = StuffTelemetry.postReport(context, report)
        if (uploaded) {
            StuffTelemetry.markUploaded(context, report.optString("week"), newest)
        } else {
            return Result.retry()
        }
        StuffTelemetryScheduler.schedule(context)
        return Result.success()
    }

    private fun networkAllows(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        val unmetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        val dataSaverOn = cm.restrictBackgroundStatus ==
            ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
        return unmetered || !dataSaverOn
    }
}
