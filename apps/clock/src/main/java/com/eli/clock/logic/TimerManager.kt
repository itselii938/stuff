package com.eli.clock.logic

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

object TimerManager {
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private val _remainingTime = MutableStateFlow(0L)
    val remainingTime: StateFlow<Long> = _remainingTime.asStateFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _initialTime = MutableStateFlow(0L)
    val initialTime: StateFlow<Long> = _initialTime.asStateFlow()

    private var timerJob: Job? = null

    fun setTime(hours: Int, minutes: Int, seconds: Int) {
        val totalMs = (hours * 3600 + minutes * 60 + seconds) * 1000L
        _initialTime.value = totalMs
        _remainingTime.value = totalMs
    }

    fun start(context: Context) {
        if (_remainingTime.value <= 0 || _isRunning.value) return
        _isRunning.value = true

        scheduleTimerNotification(context, _remainingTime.value)
        ClockForegroundService.updateTimer(context, _remainingTime.value, isRunning = true)

        timerJob?.cancel()
        timerJob = scope.launch {
            val endTime = System.currentTimeMillis() + _remainingTime.value
            while (_isRunning.value && _remainingTime.value > 0) {
                _remainingTime.value = (endTime - System.currentTimeMillis()).coerceAtLeast(0)
                if (_remainingTime.value <= 0) {
                    _isRunning.value = false
                    ClockForegroundService.stopTimer(context)
                    break
                }
                delay(100)
            }
        }
    }

    fun pause(context: Context) {
        if (!_isRunning.value) return
        _isRunning.value = false
        timerJob?.cancel()
        cancelTimerNotification(context)
        ClockForegroundService.updateTimer(context, _remainingTime.value, isRunning = false)
    }

    fun resume(context: Context) {
        start(context)
    }

    fun cancel(context: Context) {
        _isRunning.value = false
        timerJob?.cancel()
        cancelTimerNotification(context)
        _remainingTime.value = _initialTime.value
        ClockForegroundService.stopTimer(context)
    }

    private fun scheduleTimerNotification(context: Context, durationMs: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, TimerReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            999,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val triggerTime = System.currentTimeMillis() + durationMs
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        if (canExact) {
            try {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerTime,
                    pendingIntent
                )
                return
            } catch (_: SecurityException) {
                // Fall back to inexact alarm when exact permission is denied at runtime.
            }
        }
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerTime,
            pendingIntent
        )
    }

    private fun cancelTimerNotification(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, TimerReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            999,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(pendingIntent)
    }

    fun formatTime(ms: Long): String {
        val totalSeconds = ms / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return String.format(Locale.getDefault(), "%02d:%02d:%02d", hours, minutes, seconds)
    }
}
