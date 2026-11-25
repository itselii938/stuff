package com.eli.clock.ui.screens

import android.content.Context
import androidx.lifecycle.ViewModel
import com.eli.clock.logic.StopwatchManager
import kotlinx.coroutines.flow.StateFlow

class StopwatchViewModel : ViewModel() {
    val elapsedTime: StateFlow<Long> = StopwatchManager.elapsedTime
    val isRunning: StateFlow<Boolean> = StopwatchManager.isRunning
    val laps: StateFlow<List<Long>> = StopwatchManager.laps

    fun start(context: Context) {
        StopwatchManager.start(context)
    }

    fun pause(context: Context) {
        StopwatchManager.pause(context)
    }

    fun resume(context: Context) {
        StopwatchManager.resume(context)
    }

    fun lap(context: Context) {
        StopwatchManager.lap(context)
    }

    fun reset(context: Context) {
        StopwatchManager.reset(context)
    }

    fun formatTime(ms: Long): String {
        return StopwatchManager.formatTime(ms)
    }
}
