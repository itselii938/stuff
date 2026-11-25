package com.eli.clock.logic

import android.content.Context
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

object StopwatchManager {
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private val _elapsedTime = MutableStateFlow(0L)
    val elapsedTime: StateFlow<Long> = _elapsedTime.asStateFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _laps = MutableStateFlow<List<Long>>(emptyList())
    val laps: StateFlow<List<Long>> = _laps.asStateFlow()

    private var timerJob: Job? = null
    private var startTime = 0L

    fun start(context: Context) {
        if (_isRunning.value) return
        _isRunning.value = true
        startTime = System.currentTimeMillis() - _elapsedTime.value

        ClockForegroundService.updateStopwatch(context, _elapsedTime.value, isRunning = true)

        timerJob?.cancel()
        timerJob = scope.launch {
            while (_isRunning.value) {
                _elapsedTime.value = System.currentTimeMillis() - startTime
                delay(10)
            }
        }
    }

    fun pause(context: Context) {
        if (!_isRunning.value) return
        _isRunning.value = false
        timerJob?.cancel()
        ClockForegroundService.updateStopwatch(context, _elapsedTime.value, isRunning = false)
    }

    fun resume(context: Context) {
        start(context)
    }

    fun lap(context: Context) {
        _laps.value = listOf(_elapsedTime.value) + _laps.value
    }

    fun reset(context: Context) {
        _isRunning.value = false
        timerJob?.cancel()
        _elapsedTime.value = 0L
        _laps.value = emptyList()
        ClockForegroundService.stopStopwatch(context)
    }

    fun formatTime(ms: Long): String {
        val hours = ms / 3600000
        val minutes = (ms % 3600000) / 60000
        val seconds = (ms % 60000) / 1000
        val milliseconds = (ms % 1000) / 10

        return when {
            hours > 0 -> String.format(Locale.getDefault(), "%d:%02d:%02d.%02d", hours, minutes, seconds, milliseconds)
            minutes > 0 -> String.format(Locale.getDefault(), "%d:%02d.%02d", minutes, seconds, milliseconds)
            else -> String.format(Locale.getDefault(), "%d.%02d", seconds, milliseconds)
        }
    }
}
