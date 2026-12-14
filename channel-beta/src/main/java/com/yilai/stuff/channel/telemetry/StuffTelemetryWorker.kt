package com.yilai.stuff.channel.telemetry

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.runBlocking
import java.time.Duration
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

private val NZ_ZONE: ZoneId = ZoneId.of("Pacific/Auckland")
private val WINDOW_START = LocalTime.of(20, 0)
private val WINDOW_END = LocalTime.of(6, 0)
private const val WORK_NAME = "stuff-telemetry-nightly"

object StuffTelemetryScheduler {

    /** Nightly window: 20:00 through 06:00, New Zealand time. */
    fun isInWindow(now: ZonedDateTime = ZonedDateTime.now(NZ_ZONE)): Boolean {
        val time = now.toLocalTime()
        return !time.isBefore(WINDOW_START) || time.isBefore(WINDOW_END)
    }

    /** Logical night identifier (e.g. 20:00–05:59 belongs to the evening's date). */
    fun currentNightKey(now: ZonedDateTime = ZonedDateTime.now(NZ_ZONE)): String? {
        val time = now.toLocalTime()
        return when {
            !time.isBefore(WINDOW_START) -> now.toLocalDate().toString()
            time.isBefore(WINDOW_END) -> now.toLocalDate().minusDays(1).toString()
            else -> null
        }
    }

    fun nextWindowStart(
        now: ZonedDateTime = ZonedDateTime.now(NZ_ZONE),
        lastUploadNight: String? = null
    ): ZonedDateTime {
        val curNight = currentNightKey(now)
        if (curNight != null && curNight != lastUploadNight) {
            return now
        }
        val baseDate = if (!now.toLocalTime().isBefore(WINDOW_START)) {
            now.toLocalDate().plusDays(1)
        } else {
            now.toLocalDate()
        }
        return ZonedDateTime.of(baseDate, WINDOW_START, NZ_ZONE)
    }

    fun schedule(context: Context) {
        val lastNight = runBlocking { StuffTelemetry.lastUploadNight(context) }
        val delay = Duration.between(
            ZonedDateTime.now(NZ_ZONE),
            nextWindowStart(lastUploadNight = lastNight)
        ).toMillis().coerceAtLeast(0L)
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
        val nightKey = StuffTelemetryScheduler.currentNightKey()
        if (nightKey == null || nightKey == StuffTelemetry.lastUploadNight(context)) {
            StuffTelemetryScheduler.schedule(context)
            return Result.success()
        }
        if (!networkAllows(context)) {
            return Result.retry()
        }
        val newest = StuffTelemetry.newestEventId(context)
        val report = StuffTelemetry.buildReport(context)
        if (report == null) {
            StuffTelemetry.markNightChecked(context, nightKey)
            StuffTelemetryScheduler.schedule(context)
            return Result.success()
        }
        val uploaded = StuffTelemetry.postReport(context, report)
        if (uploaded) {
            StuffTelemetry.markUploaded(context, nightKey, newest)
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
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return false
        val isWifiOrUnmetered = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        val dataSaverOn = cm.restrictBackgroundStatus ==
            ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
        return isWifiOrUnmetered || !dataSaverOn
    }
}
