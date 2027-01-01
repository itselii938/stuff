package com.eli.clock.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.eli.clock.data.Alarm
import com.eli.clock.data.AlarmRepository
import com.eli.clock.data.WorldClock
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.*

class ClockViewModel(private val repository: AlarmRepository) : ViewModel() {

    val worldClocks: StateFlow<List<WorldClock>> = repository.allWorldClocks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val nextAlarm: StateFlow<Alarm?> = repository.enabledAlarms
        .map { alarms ->
            calculateNextAlarm(alarms)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private fun calculateNextAlarm(alarms: List<Alarm>): Alarm? {
        if (alarms.isEmpty()) return null
        
        val now = Calendar.getInstance()
        val currentDay = now.get(Calendar.DAY_OF_WEEK)
        val currentHour = now.get(Calendar.HOUR_OF_DAY)
        val currentMinute = now.get(Calendar.MINUTE)

        return alarms.minByOrNull { alarm ->
            calculateMinutesUntil(alarm, currentDay, currentHour, currentMinute)
        }
    }

    private fun calculateMinutesUntil(alarm: Alarm, currentDay: Int, currentHour: Int, currentMinute: Int): Int {
        val alarmDays = if (alarm.daysOfWeek.isEmpty()) {
            listOf(currentDay, (currentDay % 7) + 1) // Check today and tomorrow
        } else {
            alarm.daysOfWeek.split(",").mapNotNull { it.trim().toIntOrNull() }
                .ifEmpty { listOf(currentDay, (currentDay % 7) + 1) }
        }

        var minDiff = Int.MAX_VALUE
        for (day in alarmDays) {
            var dayDiff = day - currentDay
            if (dayDiff < 0 || (dayDiff == 0 && (alarm.hour < currentHour || (alarm.hour == currentHour && alarm.minute <= currentMinute)))) {
                dayDiff += 7
            }
            val totalMinutes = dayDiff * 24 * 60 + (alarm.hour - currentHour) * 60 + (alarm.minute - currentMinute)
            if (totalMinutes < minDiff) minDiff = totalMinutes
        }
        return minDiff
    }

    fun addWorldClock(cityName: String, timeZoneId: String) {
        viewModelScope.launch {
            repository.insertWorldClock(WorldClock(cityName = cityName, timeZoneId = timeZoneId))
        }
    }

    fun removeWorldClock(worldClock: WorldClock) {
        viewModelScope.launch {
            repository.deleteWorldClock(worldClock)
        }
    }
}

class ClockViewModelFactory(private val repository: AlarmRepository) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(ClockViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return ClockViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
