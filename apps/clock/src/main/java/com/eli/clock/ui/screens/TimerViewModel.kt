package com.eli.clock.ui.screens

import android.content.Context
import androidx.lifecycle.ViewModel
import com.eli.clock.logic.TimerManager
import kotlinx.coroutines.flow.StateFlow

class TimerViewModel : ViewModel() {
    val remainingTime: StateFlow<Long> = TimerManager.remainingTime
    val isRunning: StateFlow<Boolean> = TimerManager.isRunning
    val initialTime: StateFlow<Long> = TimerManager.initialTime

    fun setTime(hours: Int, minutes: Int, seconds: Int) {
        TimerManager.setTime(hours, minutes, seconds)
    }

    fun start(context: Context) {
        TimerManager.start(context)
    }

    fun pause(context: Context) {
        TimerManager.pause(context)
    }

    fun resume(context: Context) {
        TimerManager.resume(context)
    }

    fun cancel(context: Context) {
        TimerManager.cancel(context)
    }

    fun formatTime(ms: Long): String {
        return TimerManager.formatTime(ms)
    }
}
