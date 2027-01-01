package com.eli.clock.logic

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.eli.clock.MainActivity
import com.eli.clock.R

class ClockForegroundService : Service() {

    private var isStopwatchActive = false
    private var isTimerActive = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createNotificationChannel()

        val action = intent?.action
        when (action) {
            ACTION_STOPWATCH_UPDATE -> {
                val elapsedTime = intent.getLongExtra(EXTRA_ELAPSED_TIME, 0L)
                val isRunning = intent.getBooleanExtra(EXTRA_IS_RUNNING, false)
                isStopwatchActive = true
                stopwatchRunningInProcess = true
                updateForegroundAndNotifications(stopwatchElapsed = elapsedTime, isStopwatchRunning = isRunning)
            }
            ACTION_STOPWATCH_PAUSE -> {
                StopwatchManager.pause(this)
            }
            ACTION_STOPWATCH_RESUME -> {
                StopwatchManager.resume(this)
            }
            ACTION_STOPWATCH_LAP -> {
                StopwatchManager.lap(this)
            }
            ACTION_STOPWATCH_RESET -> {
                StopwatchManager.reset(this)
            }
            ACTION_STOPWATCH_STOP -> {
                isStopwatchActive = false
                stopwatchRunningInProcess = false
                com.yilai.stuff.core.StuffLiveCapsuleStore.remove(this, "clock_stopwatch")
                val notificationManager = getSystemService(NotificationManager::class.java)
                notificationManager.cancel(NOTIFICATION_ID_STOPWATCH)
                checkStopSelf()
            }
            ACTION_TIMER_UPDATE -> {
                val remainingTime = intent.getLongExtra(EXTRA_REMAINING_TIME, 0L)
                val isRunning = intent.getBooleanExtra(EXTRA_IS_RUNNING, false)
                isTimerActive = true
                timerRunningInProcess = true
                updateForegroundAndNotifications(timerRemaining = remainingTime, isTimerRunning = isRunning)
            }
            ACTION_TIMER_PAUSE -> {
                TimerManager.pause(this)
            }
            ACTION_TIMER_RESUME -> {
                TimerManager.resume(this)
            }
            ACTION_TIMER_CANCEL -> {
                TimerManager.cancel(this)
            }
            ACTION_TIMER_STOP -> {
                isTimerActive = false
                timerRunningInProcess = false
                com.yilai.stuff.core.StuffLiveCapsuleStore.remove(this, "clock_timer")
                val notificationManager = getSystemService(NotificationManager::class.java)
                notificationManager.cancel(NOTIFICATION_ID_TIMER)
                checkStopSelf()
            }
        }

        return START_NOT_STICKY
    }

    private fun updateForegroundAndNotifications(
        stopwatchElapsed: Long = StopwatchManager.elapsedTime.value,
        isStopwatchRunning: Boolean = StopwatchManager.isRunning.value,
        timerRemaining: Long = TimerManager.remainingTime.value,
        isTimerRunning: Boolean = TimerManager.isRunning.value
    ) {
        val notificationManager = getSystemService(NotificationManager::class.java)

        if (isStopwatchActive && isTimerActive) {
            val swNotif = buildStopwatchNotification(stopwatchElapsed, isStopwatchRunning)
            val tmNotif = buildTimerNotification(timerRemaining, isTimerRunning)
            promoteToForeground(NOTIFICATION_ID_STOPWATCH, swNotif)
            notificationManager.notify(NOTIFICATION_ID_TIMER, tmNotif)
        } else if (isStopwatchActive) {
            val swNotif = buildStopwatchNotification(stopwatchElapsed, isStopwatchRunning)
            promoteToForeground(NOTIFICATION_ID_STOPWATCH, swNotif)
            notificationManager.cancel(NOTIFICATION_ID_TIMER)
        } else if (isTimerActive) {
            val tmNotif = buildTimerNotification(timerRemaining, isTimerRunning)
            promoteToForeground(NOTIFICATION_ID_TIMER, tmNotif)
            notificationManager.cancel(NOTIFICATION_ID_STOPWATCH)
        }

        if (isTimerActive) {
            val totalDurationMs = TimerManager.initialTime.value.takeIf { it > 0L }
            val timerProgress = totalDurationMs?.let { (timerRemaining.toFloat() / it.toFloat()).coerceIn(0f, 1f) }
            com.yilai.stuff.core.StuffLiveCapsuleStore.upsert(
                this,
                com.yilai.stuff.core.StuffLiveCapsule(
                    id = "clock_timer",
                    appId = "clock",
                    priority = 85,
                    title = "Timer",
                    subtitle = if (isTimerRunning) "Counting down" else "Paused",
                    iconKey = "timer",
                    accentArgb = 0xFFF59E0B,
                    progress = timerProgress,
                    durationMs = totalDurationMs,
                    chronometerBaseMs = if (isTimerRunning) System.currentTimeMillis() + timerRemaining else timerRemaining,
                    chronometerCountDown = true,
                    isRunning = isTimerRunning,
                    actions = listOf(
                        com.yilai.stuff.core.StuffCapsuleAction(
                            id = "timer_toggle",
                            label = if (isTimerRunning) "Pause" else "Resume",
                            iconKey = if (isTimerRunning) "pause" else "play",
                            serviceClass = ClockForegroundService::class.java.name,
                            action = if (isTimerRunning) ACTION_TIMER_PAUSE else ACTION_TIMER_RESUME
                        ),
                        com.yilai.stuff.core.StuffCapsuleAction(
                            id = "timer_cancel",
                            label = "Cancel",
                            iconKey = "stop",
                            serviceClass = ClockForegroundService::class.java.name,
                            action = ACTION_TIMER_CANCEL
                        )
                    )
                )
            )
        }
        if (isStopwatchActive) {
            com.yilai.stuff.core.StuffLiveCapsuleStore.upsert(
                this,
                com.yilai.stuff.core.StuffLiveCapsule(
                    id = "clock_stopwatch",
                    appId = "clock",
                    priority = 60,
                    title = "Stopwatch",
                    subtitle = if (isStopwatchRunning) "Running" else "Paused",
                    iconKey = "stopwatch",
                    accentArgb = 0xFF38BDF8,
                    chronometerBaseMs = if (isStopwatchRunning) System.currentTimeMillis() - stopwatchElapsed else stopwatchElapsed,
                    chronometerCountDown = false,
                    isRunning = isStopwatchRunning,
                    actions = listOf(
                        com.yilai.stuff.core.StuffCapsuleAction(
                            id = "sw_toggle",
                            label = if (isStopwatchRunning) "Pause" else "Resume",
                            iconKey = if (isStopwatchRunning) "pause" else "play",
                            serviceClass = ClockForegroundService::class.java.name,
                            action = if (isStopwatchRunning) ACTION_STOPWATCH_PAUSE else ACTION_STOPWATCH_RESUME
                        ),
                        com.yilai.stuff.core.StuffCapsuleAction(
                            id = "sw_reset",
                            label = "Reset",
                            iconKey = "reset",
                            serviceClass = ClockForegroundService::class.java.name,
                            action = ACTION_STOPWATCH_RESET
                        )
                    )
                )
            )
        }
    }

    private fun promoteToForeground(notificationId: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(notificationId, notification)
        }
    }

    private fun checkStopSelf() {
        if (!isStopwatchActive && !isTimerActive) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun buildStopwatchNotification(elapsedTime: Long, isRunning: Boolean): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_miniapp_clock_foreground)
            .setContentTitle("Stopwatch")
            .setOngoing(isRunning)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)

        if (isRunning) {
            val baseTime = SystemClock.elapsedRealtime() - elapsedTime
            builder.setUsesChronometer(true)
                .setWhen(baseTime)

            val pausePendingIntent = createServicePendingIntent(this, ACTION_STOPWATCH_PAUSE, 101)
            val lapPendingIntent = createServicePendingIntent(this, ACTION_STOPWATCH_LAP, 102)

            builder.addAction(0, "Pause", pausePendingIntent)
            builder.addAction(0, "Lap", lapPendingIntent)
        } else {
            builder.setUsesChronometer(false)
                .setContentText(StopwatchManager.formatTime(elapsedTime))

            val resumePendingIntent = createServicePendingIntent(this, ACTION_STOPWATCH_RESUME, 103)
            val resetPendingIntent = createServicePendingIntent(this, ACTION_STOPWATCH_RESET, 104)

            builder.addAction(0, "Resume", resumePendingIntent)
            builder.addAction(0, "Cancel", resetPendingIntent)
        }

        return builder.build()
    }

    private fun buildTimerNotification(remainingTime: Long, isRunning: Boolean): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_miniapp_clock_foreground)
            .setContentTitle("Timer")
            .setOngoing(isRunning)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)

        if (isRunning) {
            val baseTime = SystemClock.elapsedRealtime() + remainingTime
            builder.setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setWhen(baseTime)

            val pausePendingIntent = createServicePendingIntent(this, ACTION_TIMER_PAUSE, 201)
            val cancelPendingIntent = createServicePendingIntent(this, ACTION_TIMER_CANCEL, 202)

            builder.addAction(0, "Pause", pausePendingIntent)
            builder.addAction(0, "Cancel", cancelPendingIntent)
        } else {
            builder.setUsesChronometer(false)
                .setContentText(TimerManager.formatTime(remainingTime))

            val resumePendingIntent = createServicePendingIntent(this, ACTION_TIMER_RESUME, 203)
            val cancelPendingIntent = createServicePendingIntent(this, ACTION_TIMER_CANCEL, 204)

            builder.addAction(0, "Resume", resumePendingIntent)
            builder.addAction(0, "Cancel", cancelPendingIntent)
        }

        return builder.build()
    }

    private fun createServicePendingIntent(context: Context, action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, ClockForegroundService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createNotificationChannel() {
        val serviceChannel = NotificationChannel(
            CHANNEL_ID,
            "Active Timers and Stopwatches",
            NotificationManager.IMPORTANCE_DEFAULT
        )
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(serviceChannel)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_ID = "clock_foreground_channel"
        const val NOTIFICATION_ID_STOPWATCH = 1001
        const val NOTIFICATION_ID_TIMER = 1002

        const val ACTION_STOPWATCH_UPDATE = "ACTION_STOPWATCH_UPDATE"
        const val ACTION_STOPWATCH_PAUSE = "ACTION_STOPWATCH_PAUSE"
        const val ACTION_STOPWATCH_RESUME = "ACTION_STOPWATCH_RESUME"
        const val ACTION_STOPWATCH_LAP = "ACTION_STOPWATCH_LAP"
        const val ACTION_STOPWATCH_RESET = "ACTION_STOPWATCH_RESET"
        const val ACTION_STOPWATCH_STOP = "ACTION_STOPWATCH_STOP"

        const val ACTION_TIMER_UPDATE = "ACTION_TIMER_UPDATE"
        const val ACTION_TIMER_PAUSE = "ACTION_TIMER_PAUSE"
        const val ACTION_TIMER_RESUME = "ACTION_TIMER_RESUME"
        const val ACTION_TIMER_CANCEL = "ACTION_TIMER_CANCEL"
        const val ACTION_TIMER_STOP = "ACTION_TIMER_STOP"

        const val EXTRA_ELAPSED_TIME = "EXTRA_ELAPSED_TIME"
        const val EXTRA_REMAINING_TIME = "EXTRA_REMAINING_TIME"
        const val EXTRA_IS_RUNNING = "EXTRA_IS_RUNNING"

        @Volatile
        private var stopwatchRunningInProcess = false

        @Volatile
        private var timerRunningInProcess = false

        fun updateStopwatch(context: Context, elapsedTime: Long, isRunning: Boolean) {
            stopwatchRunningInProcess = true
            val intent = Intent(context, ClockForegroundService::class.java).apply {
                action = ACTION_STOPWATCH_UPDATE
                putExtra(EXTRA_ELAPSED_TIME, elapsedTime)
                putExtra(EXTRA_IS_RUNNING, isRunning)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stopStopwatch(context: Context) {
            stopwatchRunningInProcess = false
            com.yilai.stuff.core.StuffLiveCapsuleStore.remove(context, "clock_stopwatch")
            if (!timerRunningInProcess) {
                runCatching {
                    context.getSystemService(NotificationManager::class.java)
                        ?.cancel(NOTIFICATION_ID_STOPWATCH)
                }
                runCatching { context.stopService(Intent(context, ClockForegroundService::class.java)) }
                return
            }
            val intent = Intent(context, ClockForegroundService::class.java).apply {
                action = ACTION_STOPWATCH_STOP
            }
            runCatching { context.startService(intent) }
        }

        fun updateTimer(context: Context, remainingTime: Long, isRunning: Boolean) {
            timerRunningInProcess = true
            val intent = Intent(context, ClockForegroundService::class.java).apply {
                action = ACTION_TIMER_UPDATE
                putExtra(EXTRA_REMAINING_TIME, remainingTime)
                putExtra(EXTRA_IS_RUNNING, isRunning)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stopTimer(context: Context) {
            timerRunningInProcess = false
            com.yilai.stuff.core.StuffLiveCapsuleStore.remove(context, "clock_timer")
            if (!stopwatchRunningInProcess) {
                runCatching {
                    context.getSystemService(NotificationManager::class.java)
                        ?.cancel(NOTIFICATION_ID_TIMER)
                }
                runCatching { context.stopService(Intent(context, ClockForegroundService::class.java)) }
                return
            }
            val intent = Intent(context, ClockForegroundService::class.java).apply {
                action = ACTION_TIMER_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}
