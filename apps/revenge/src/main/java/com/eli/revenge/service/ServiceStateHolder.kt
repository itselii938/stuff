package com.eli.revenge.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

object ServiceStateHolder {
    private val _isServiceRunning = MutableStateFlow(false)
    val isServiceRunning = _isServiceRunning.asStateFlow()

    private val _lastHeartbeatTime = MutableStateFlow(0L)
    val lastHeartbeatTime = _lastHeartbeatTime.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError = _lastError.asStateFlow()

    fun setRunning(running: Boolean) {
        _isServiceRunning.value = running
    }

    fun recordHeartbeat(timestamp: Long = System.currentTimeMillis()) {
        _lastHeartbeatTime.value = timestamp
        _lastError.value = null
    }

    fun setError(err: String?) {
        _lastError.value = err
    }
}
