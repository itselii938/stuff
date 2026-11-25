package com.eli.revenge.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.eli.revenge.data.*
import com.eli.revenge.data.local.SettingsManager
import com.eli.revenge.data.local.UserSettings
import com.eli.revenge.data.remote.RevengeRepository
import com.eli.revenge.service.ServiceStateHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.milliseconds

data class SessionState(
    val username: String = "",
    val token: String = "",
    val isTemp: Boolean = false,
    val isLoggedIn: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    val settingsManager = SettingsManager(application)
    val repository = RevengeRepository()
    val updateManager = UpdateManager(application)

    private val json = Json { ignoreUnknownKeys = true }

    // Service state
    val isServiceRunning = ServiceStateHolder.isServiceRunning
    val lastHeartbeatTime = ServiceStateHolder.lastHeartbeatTime
    val serviceError = ServiceStateHolder.lastError

    // Persistent Primary settings
    val settings = settingsManager.settingsFlow.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        UserSettings()
    )

    // Temporary Controller Session (in-memory only, for borrowing another user's phone)
    private val _tempUsername = MutableStateFlow<String?>(null)
    private val _tempToken = MutableStateFlow<String?>(null)
    val isTempActive = _tempToken.map { !it.isNullOrBlank() }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        false
    )

    // Active session used by the UI (Controller, Map)
    val currentSession: StateFlow<SessionState> = combine(
        settings,
        _tempUsername,
        _tempToken
    ) { primary, tempUser, tempTok ->
        if (!tempTok.isNullOrBlank() && !tempUser.isNullOrBlank()) {
            SessionState(
                username = tempUser,
                token = tempTok,
                isTemp = true,
                isLoggedIn = true
            )
        } else if (primary.isLoggedIn) {
            SessionState(
                username = primary.primaryUsername,
                token = primary.primaryToken,
                isTemp = false,
                isLoggedIn = true
            )
        } else {
            SessionState(
                username = "",
                token = "",
                isTemp = false,
                isLoggedIn = false
            )
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        SessionState()
    )

    // Devices loaded for the active session
    private val _devices = MutableStateFlow<Map<String, RevengeDevice>>(emptyMap())
    val devices = _devices.asStateFlow()

    private val _uiError = MutableStateFlow<String?>(null)
    val uiError = _uiError.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading = _isLoading.asStateFlow()

    private var pollJob: Job? = null

    init {
        // Eagerly ensure deviceId exists
        viewModelScope.launch {
            settingsManager.getOrCreateDeviceId()
        }

        // Restart polling whenever the active session token changes
        viewModelScope.launch {
            currentSession.collectLatest { session ->
                pollJob?.cancel()
                if (session.isLoggedIn && session.token.isNotBlank()) {
                    pollJob = launch(Dispatchers.IO) {
                        pollDeviceState(session.token)
                    }
                } else {
                    _devices.value = emptyMap()
                }
            }
        }

        // Check for updates on startup
        viewModelScope.launch {
            delay(1000)
            updateManager.checkForUpdates()
        }
    }

    private suspend fun pollDeviceState(token: String) {
        while (true) {
            val res = repository.getState(token)
            res.onSuccess { state ->
                _devices.value = state.devices
                _uiError.value = null
            }.onFailure { err ->
                _uiError.value = err.message
            }
            val interval = settings.value.pollIntervalMs.coerceAtLeast(2000L)
            delay(interval.milliseconds)
        }
    }

    fun clearUiError() {
        _uiError.value = null
    }

    // --- Authentication Actions ---

    fun registerPrimary(username: String, pass: String, onComplete: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            _isLoading.value = true
            val res = repository.register(AuthRequest(username, pass, mode = "primary"))
            _isLoading.value = false
            res.onSuccess { auth ->
                if (auth.token != null) {
                    settingsManager.savePrimaryAccount(auth.username ?: username, auth.token)
                    onComplete(true, null)
                } else {
                    onComplete(false, "No token returned")
                }
            }.onFailure { err ->
                onComplete(false, err.message)
            }
        }
    }

    fun loginPrimary(username: String, pass: String, onComplete: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            _isLoading.value = true
            val res = repository.login(AuthRequest(username, pass, mode = "primary"))
            _isLoading.value = false
            res.onSuccess { auth ->
                if (auth.token != null) {
                    settingsManager.savePrimaryAccount(auth.username ?: username, auth.token)
                    onComplete(true, null)
                } else {
                    onComplete(false, "No token returned")
                }
            }.onFailure { err ->
                onComplete(false, err.message)
            }
        }
    }

    fun logoutPrimary() {
        viewModelScope.launch {
            val token = settings.value.primaryToken
            if (token.isNotBlank()) {
                repository.logout(token)
            }
            settingsManager.clearPrimaryAccount()
        }
    }

    fun loginTemp(username: String, pass: String, onComplete: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            _isLoading.value = true
            val res = repository.login(AuthRequest(username, pass, mode = "temp"))
            _isLoading.value = false
            res.onSuccess { auth ->
                if (auth.token != null) {
                    _tempUsername.value = auth.username ?: username
                    _tempToken.value = auth.token
                    onComplete(true, null)
                } else {
                    onComplete(false, "No token returned")
                }
            }.onFailure { err ->
                onComplete(false, err.message)
            }
        }
    }

    fun exitTempSession() {
        viewModelScope.launch {
            val token = _tempToken.value
            if (!token.isNullOrBlank()) {
                repository.logout(token)
            }
            _tempToken.value = null
            _tempUsername.value = null
        }
    }

    // --- Device Commands ---

    fun updateTogglesForDevice(
        deviceId: String,
        toggles: Map<String, Boolean>
    ) {
        val token = currentSession.value.token
        if (token.isBlank()) return

        viewModelScope.launch(Dispatchers.IO) {
            val req = CommandRequest(deviceId = deviceId, toggles = toggles)
            val res = repository.updateCommand(token, req)
            res.onSuccess { resp ->
                resp.device?.let { updated ->
                    val current = _devices.value.toMutableMap()
                    current[deviceId] = updated
                    _devices.value = current
                }
            }.onFailure { err ->
                _uiError.value = "Command failed: ${err.message}"
            }
        }
    }

    fun emergencyStopDevices(deviceIds: List<String>) {
        val stopToggles = mapOf(
            "emergencyStop" to true,
            "vibrate" to false,
            "notifications" to false,
            "volumeMax" to false,
            "alarm" to false,
            "screenLock" to false
        )
        deviceIds.forEach { id ->
            updateTogglesForDevice(id, stopToggles)
        }
    }

    fun maxChaosDevices(deviceIds: List<String>) {
        val chaosToggles = mapOf(
            "emergencyStop" to false,
            "vibrate" to true,
            "notifications" to true,
            "volumeMax" to true,
            "alarm" to true
        )
        deviceIds.forEach { id ->
            updateTogglesForDevice(id, chaosToggles)
        }
    }

    fun removeDevice(deviceId: String) {
        val token = currentSession.value.token
        if (token.isBlank()) return

        viewModelScope.launch(Dispatchers.IO) {
            val res = repository.removeDevice(token, deviceId)
            res.onSuccess {
                val current = _devices.value.toMutableMap()
                current.remove(deviceId)
                _devices.value = current
            }.onFailure { err ->
                _uiError.value = "Failed to remove device: ${err.message}"
            }
        }
    }

    fun updateSettings(deviceName: String, pollMs: Long, notifMs: Long) {
        viewModelScope.launch {
            settingsManager.updateDeviceName(deviceName)
            settingsManager.updatePollInterval(pollMs)
            settingsManager.updateNotifFrequency(notifMs)
        }
    }
}
