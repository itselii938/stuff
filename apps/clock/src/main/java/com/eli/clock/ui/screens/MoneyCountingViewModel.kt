package com.eli.clock.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.eli.clock.data.AlarmRepository
import com.eli.clock.data.MoneySession
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.Locale

class MoneyCountingViewModel(private val repository: AlarmRepository) : ViewModel() {
    private val _elapsedTime = MutableStateFlow(0L)
    val elapsedTime: StateFlow<Long> = _elapsedTime.asStateFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _earnRate = MutableStateFlow(0.0)
    val earnRate: StateFlow<Double> = _earnRate.asStateFlow()

    private val _isRateSet = MutableStateFlow(false)
    val isRateSet: StateFlow<Boolean> = _isRateSet.asStateFlow()

    private val _targetGoal = MutableStateFlow<Double?>(null)
    val targetGoal: StateFlow<Double?> = _targetGoal.asStateFlow()

    private val _taxRate = MutableStateFlow(0.0)
    val taxRate: StateFlow<Double> = _taxRate.asStateFlow()

    val history: StateFlow<List<MoneySession>> = repository.allMoneySessions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val totalEarned: StateFlow<Double> = history.map { sessions ->
        sessions.filter { !it.isExcluded }.sumOf { it.totalEarned }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    private var timerJob: Job? = null
    private var startTime = 0L
    private var actualStartTime = 0L

    fun setEarnRate(rate: Double, target: Double? = null, tax: Double = 0.0) {
        _earnRate.value = rate
        _targetGoal.value = target
        _taxRate.value = tax.coerceIn(0.0, 100.0)
        _isRateSet.value = true
    }

    fun start() {
        if (_isRunning.value) return
        _isRunning.value = true
        actualStartTime = System.currentTimeMillis()
        startTime = System.currentTimeMillis() - _elapsedTime.value
        timerJob = viewModelScope.launch {
            while (_isRunning.value) {
                _elapsedTime.value = System.currentTimeMillis() - startTime
                delay(10)
            }
        }
    }

    fun pause() {
        _isRunning.value = false
        timerJob?.cancel()
    }

    fun reset() {
        if (_elapsedTime.value > 1000) { // Only save if more than 1 second
            saveSession()
        }
        pause()
        _elapsedTime.value = 0L
        _isRateSet.value = false
        _earnRate.value = 0.0
        _targetGoal.value = null
        _taxRate.value = 0.0
    }

    private fun saveSession() {
        val netEarned = calculateMoney(_elapsedTime.value, _earnRate.value)
        viewModelScope.launch {
            repository.insertMoneySession(
                MoneySession(
                    startTime = actualStartTime,
                    durationMs = _elapsedTime.value,
                    earnRate = _earnRate.value,
                    totalEarned = netEarned
                )
            )
        }
    }

    fun toggleSession(session: MoneySession) {
        viewModelScope.launch {
            repository.updateMoneySession(session.copy(isExcluded = !session.isExcluded))
        }
    }

    fun deleteSession(session: MoneySession) {
        viewModelScope.launch {
            repository.deleteMoneySession(session)
        }
    }

    fun formatTime(ms: Long): String {
        val totalSeconds = ms / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        
        return when {
            hours > 0 -> String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
            minutes > 0 -> String.format(Locale.getDefault(), "%d:%02d", minutes, seconds)
            else -> String.format(Locale.getDefault(), "%d", seconds)
        }
    }

    fun calculateMoney(ms: Long, rate: Double): Double {
        return calculateNetMoney(ms, rate, _taxRate.value)
    }

    companion object {
        fun calculateNetMoney(ms: Long, rate: Double, taxRatePercent: Double): Double {
            val gross = (ms / 3600000.0) * rate
            val clampedTax = taxRatePercent.coerceIn(0.0, 100.0)
            return gross * (1.0 - clampedTax / 100.0)
        }
    }
}

class MoneyCountingViewModelFactory(private val repository: AlarmRepository) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(MoneyCountingViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return MoneyCountingViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
