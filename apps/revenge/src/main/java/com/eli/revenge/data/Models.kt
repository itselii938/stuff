package com.eli.revenge.data

import kotlinx.serialization.Serializable

@Serializable
data class DeviceLocation(
    val lat: Double,
    val lng: Double,
    val accuracy: Float? = null,
    val timestamp: Long = System.currentTimeMillis()
)

@Serializable
data class DeviceBattery(
    val level: Int,
    val isCharging: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

@Serializable
data class DeviceToggles(
    val emergencyStop: Boolean = false,
    val vibrate: Boolean = false,
    val notifications: Boolean = false,
    val volumeMax: Boolean = false,
    val alarm: Boolean = false,
    val screenLock: Boolean = false,
    val dndOverride: Boolean = false
)

@Serializable
data class DeviceSettings(
    val notificationFrequencyMs: Long = 5000L,
    val notificationMessage: String = "Device Location Active"
)

@Serializable
data class RevengeDevice(
    val id: String,
    val name: String,
    val lastSeen: Long = 0L,
    val isOnline: Boolean = false,
    val batteryPct: Int = 0,
    val location: DeviceLocation? = null,
    val battery: DeviceBattery? = null,
    val toggles: DeviceToggles = DeviceToggles(),
    val settings: DeviceSettings = DeviceSettings()
)

// Auth Models
@Serializable
data class AuthRequest(
    val username: String,
    val password: String,
    val mode: String = "primary" // "primary" or "temp"
)

@Serializable
data class AuthResponse(
    val ok: Boolean,
    val token: String? = null,
    val username: String? = null,
    val mode: String? = null,
    val error: String? = null,
    val expires_in: Long? = null
)

// Heartbeat Models
@Serializable
data class HeartbeatRequest(
    val deviceId: String,
    val deviceName: String,
    val location: DeviceLocation? = null,
    val battery: DeviceBattery? = null
)

@Serializable
data class HeartbeatResponse(
    val ok: Boolean,
    val deviceId: String? = null,
    val toggles: DeviceToggles = DeviceToggles(),
    val settings: DeviceSettings = DeviceSettings(),
    val serverTime: Long = 0L,
    val error: String? = null
)

// State Models
@Serializable
data class StateResponse(
    val ok: Boolean,
    val username: String? = null,
    val devices: Map<String, RevengeDevice> = emptyMap(),
    val error: String? = null
)

// Command Models
@Serializable
data class CommandRequest(
    val deviceId: String,
    val toggles: Map<String, Boolean>? = null,
    val settings: Map<String, Long>? = null
)

@Serializable
data class CommandResponse(
    val ok: Boolean,
    val device: RevengeDevice? = null,
    val error: String? = null
)

@Serializable
data class GenericResponse(
    val ok: Boolean,
    val error: String? = null,
    val message: String? = null
)

// OTA Models (ota-wogongzuo.cloud.run)
@Serializable
data class OtaCheckResponse(
    val versionCode: Int,
    val versionName: String = "",
    val sha256: String = "",
    val downloadUrl: String = "",
    val releaseNotes: String? = null
)
