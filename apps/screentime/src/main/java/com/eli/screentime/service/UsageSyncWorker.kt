package com.eli.screentime.service

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.eli.screentime.ScreenTimeApp
import com.eli.screentime.widget.WidgetUpdater
import java.util.concurrent.TimeUnit

/**
 * Periodically snapshots raw UsageEvents into SQLite so history persists permanently
 * beyond Android's ~3-7 day UsageEvents buffer, and refreshes home screen widgets.
 */
class UsageSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? ScreenTimeApp ?: return Result.success()
        if (!app.isUserUnlocked()) return Result.retry()

        return runCatching {
            app.usageRepository.syncRecentDays(daysBack = 7)
            WidgetUpdater.updateAll(applicationContext)
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "screentime_usage_sync"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<UsageSyncWorker>(3, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
