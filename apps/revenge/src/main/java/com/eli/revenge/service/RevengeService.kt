package com.eli.revenge.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.Build
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.eli.revenge.data.DeviceBattery
import com.eli.revenge.data.DeviceLocation
import com.eli.revenge.data.HeartbeatRequest
import com.eli.revenge.data.local.SettingsManager
import com.eli.revenge.data.remote.RevengeRepository
import com.google.android.gms.location.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlin.time.Duration.Companion.milliseconds

class RevengeService : LifecycleService() {
    private val tag = "RevengeService"
    private lateinit var settingsManager: SettingsManager
    private lateinit var repository: RevengeRepository
    private lateinit var commandExecutor: CommandExecutor
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private var locationCallback: LocationCallback? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private var currentLocation: DeviceLocation? = null

    companion object {
        private const val NOTIFICATION_ID = 1337
        private const val CHANNEL_ID = "revenge_service_channel"
        var isRunning: Boolean
            get() = ServiceStateHolder.isServiceRunning.value
            set(value) = ServiceStateHolder.setRunning(value)
    }

    override fun onCreate() {
        super.onCreate()
        ServiceStateHolder.setRunning(true)
        settingsManager = SettingsManager(this)
        repository = RevengeRepository()
        commandExecutor = CommandExecutor(this)
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        val powerManager = getSystemService(PowerManager::class.java)
        wakeLock = powerManager?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Revenge::ServiceWakeLock")?.apply {
            setReferenceCounted(false)
            acquire(15 * 60 * 1000L)
        }

        createNotificationChannel()

        val hasLocationPerm = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val fgsType = if (hasLocationPerm) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        }

        try {
            startForeground(NOTIFICATION_ID, createNotification(), fgsType)
        } catch (e: Exception) {
            Log.e(tag, "Failed to startForeground with type $fgsType, falling back", e)
            startForeground(NOTIFICATION_ID, createNotification())
        }

        startLocationTracking()
        startHeartbeatLoop()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Revenge Receiver Service",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Maintains connection with server for device location and commands"
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun createNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Revenge Receiver Active")
            .setContentText("Connected to wogongzuo.cloud.run")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .build()
    }

    @SuppressLint("MissingPermission")
    private fun startLocationTracking() {
        val finePerm = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarsePerm = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (finePerm != PackageManager.PERMISSION_GRANTED && coarsePerm != PackageManager.PERMISSION_GRANTED) {
            Log.w(tag, "Location permissions not granted; location tracking disabled")
            return
        }

        val locationRequest = LocationRequest.Builder(
            Priority.PRIORITY_BALANCED_POWER_ACCURACY,
            10_000L
        ).setMinUpdateIntervalMillis(5_000L).build()

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                currentLocation = DeviceLocation(
                    lat = loc.latitude,
                    lng = loc.longitude,
                    accuracy = if (loc.hasAccuracy()) loc.accuracy else null,
                    timestamp = System.currentTimeMillis()
                )
            }
        }

        try {
            fusedLocationClient.requestLocationUpdates(
                locationRequest,
                locationCallback!!,
                Looper.getMainLooper()
            )
        } catch (e: Exception) {
            Log.e(tag, "Error requesting location updates", e)
        }
    }

    private fun getBatteryInfo(): DeviceBattery {
        val ifilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val batteryStatus: Intent? = registerReceiver(null, ifilter)
        val level: Int = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale: Int = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) ((level * 100) / scale) else 0

        val status: Int = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL

        return DeviceBattery(
            level = pct,
            isCharging = isCharging,
            timestamp = System.currentTimeMillis()
        )
    }

    private fun startHeartbeatLoop() {
        lifecycleScope.launch(Dispatchers.IO) {
            while (isActive) {
                val settings = settingsManager.settingsFlow.first()
                if (settings.isLoggedIn) {
                    try {
                        val deviceId = settings.deviceId.ifBlank { settingsManager.getOrCreateDeviceId() }
                        val deviceName = settings.deviceName.ifBlank { settingsManager.getDeviceName() }
                        val battery = getBatteryInfo()

                        val req = HeartbeatRequest(
                            deviceId = deviceId,
                            deviceName = deviceName,
                            location = currentLocation,
                            battery = battery
                        )

                        val res = repository.heartbeat(settings.primaryToken, req)
                        res.onSuccess { hb ->
                            ServiceStateHolder.recordHeartbeat(System.currentTimeMillis())
                            withContext(Dispatchers.Main) {
                                commandExecutor.execute(hb.toggles, hb.settings)
                                if (hb.toggles.vibrate || hb.toggles.alarm || hb.toggles.notifications) {
                                    wakeUpScreen()
                                }
                            }
                        }.onFailure { err ->
                            Log.w(tag, "Heartbeat failed: ${err.message}")
                            ServiceStateHolder.setError(err.message)
                        }
                    } catch (e: Exception) {
                        Log.e(tag, "Heartbeat exception", e)
                        ServiceStateHolder.setError(e.message)
                    }
                } else {
                    ServiceStateHolder.setError("Device not signed in to Primary Account")
                }

                delay(settings.pollIntervalMs.coerceAtLeast(2000L).milliseconds)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun wakeUpScreen() {
        try {
            val powerManager = getSystemService(PowerManager::class.java)
            if (powerManager?.isInteractive == false) {
                val wl = powerManager.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                    "Revenge::WakeUp"
                )
                wl.acquire(3000L)
            }
        } catch (_: Exception) {}
    }

    override fun onDestroy() {
        ServiceStateHolder.setRunning(false)
        locationCallback?.let { fusedLocationClient.removeLocationUpdates(it) }
        wakeLock?.let { if (it.isHeld) it.release() }
        commandExecutor.release()
        super.onDestroy()
    }
}
