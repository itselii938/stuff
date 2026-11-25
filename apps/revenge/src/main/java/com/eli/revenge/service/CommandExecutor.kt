package com.eli.revenge.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.CombinedVibration
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.eli.revenge.data.DeviceSettings
import com.eli.revenge.data.DeviceToggles
import com.eli.revenge.receiver.RevengeDeviceAdminReceiver
import kotlinx.coroutines.*
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds

class CommandExecutor(private val context: Context) {
    private val tag = "CommandExecutor"
    private val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    private val adminComponent = ComponentName(context, RevengeDeviceAdminReceiver::class.java)

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        vm?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private val supervisorJob = SupervisorJob()
    private val scope = CoroutineScope(Dispatchers.Main + supervisorJob)

    private var vibrationJob: Job? = null
    private var notifJob: Job? = null
    private var sirenPlayer: MediaPlayer? = null

    // Track original system states for restoration
    private var originalRingVolume: Int? = null
    private var originalAlarmVolume: Int? = null
    private var originalNotifVolume: Int? = null
    private var originalMusicVolume: Int? = null
    private var originalBrightness: Int? = null
    private var originalTimeout: Int? = null

    private val chaosChannelId = "revenge_chaos_channel"

    init {
        createChaosChannel()
    }

    private fun createChaosChannel() {
        val channel = NotificationChannel(
            chaosChannelId,
            "Security & Locator Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "High priority device locator and security notifications"
            enableLights(true)
            enableVibration(true)
        }
        notificationManager.createNotificationChannel(channel)
    }

    fun execute(toggles: DeviceToggles, settings: DeviceSettings) {
        if (toggles.emergencyStop) {
            stopAll()
            return
        }

        // DND Override
        if (toggles.dndOverride) {
            applyDndOverride()
        }

        // Max Volume
        if (toggles.volumeMax || toggles.alarm) {
            maxVolume()
        } else {
            restoreVolume()
        }

        // Screen Lock
        if (toggles.screenLock) {
            triggerScreenLock()
        }

        // Alarm Siren
        if (toggles.alarm) {
            startSiren()
        } else {
            stopSiren()
        }

        // Vibration
        if (toggles.vibrate) {
            startVibration()
        } else {
            stopVibration()
        }

        // Notification Alert Loop
        if (toggles.notifications) {
            startNotifLoop(settings.notificationFrequencyMs, settings.notificationMessage)
        } else {
            stopNotifLoop()
        }
    }

    private fun applyDndOverride() {
        try {
            if (notificationManager.isNotificationPolicyAccessGranted) {
                notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
            }
        } catch (e: Exception) {
            Log.w(tag, "Failed to set DND filter", e)
        }
    }

    private fun triggerScreenLock() {
        try {
            if (dpm.isAdminActive(adminComponent)) {
                dpm.lockNow()
            }
        } catch (e: Exception) {
            Log.w(tag, "Device admin lockNow failed", e)
        }
    }

    private fun maxVolume() {
        try {
            if (originalRingVolume == null) {
                originalRingVolume = audioManager.getStreamVolume(AudioManager.STREAM_RING)
                originalAlarmVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
                originalNotifVolume = audioManager.getStreamVolume(AudioManager.STREAM_NOTIFICATION)
                originalMusicVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            }

            audioManager.setStreamVolume(
                AudioManager.STREAM_ALARM,
                audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM),
                0
            )
            audioManager.setStreamVolume(
                AudioManager.STREAM_RING,
                audioManager.getStreamMaxVolume(AudioManager.STREAM_RING),
                0
            )
            audioManager.setStreamVolume(
                AudioManager.STREAM_NOTIFICATION,
                audioManager.getStreamMaxVolume(AudioManager.STREAM_NOTIFICATION),
                0
            )
            audioManager.setStreamVolume(
                AudioManager.STREAM_MUSIC,
                audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
                0
            )
        } catch (e: Exception) {
            Log.w(tag, "maxVolume error", e)
        }
    }

    private fun restoreVolume() {
        try {
            originalRingVolume?.let { audioManager.setStreamVolume(AudioManager.STREAM_RING, it, 0) }
            originalAlarmVolume?.let { audioManager.setStreamVolume(AudioManager.STREAM_ALARM, it, 0) }
            originalNotifVolume?.let { audioManager.setStreamVolume(AudioManager.STREAM_NOTIFICATION, it, 0) }
            originalMusicVolume?.let { audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, it, 0) }
            originalRingVolume = null
            originalAlarmVolume = null
            originalNotifVolume = null
            originalMusicVolume = null
        } catch (e: Exception) {
            Log.w(tag, "restoreVolume error", e)
        }
    }

    private fun startSiren() {
        if (sirenPlayer != null) return
        try {
            val alertUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

            sirenPlayer = MediaPlayer().apply {
                setDataSource(context, alertUri)
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                isLooping = true
                prepare()
                start()
            }
        } catch (e: Exception) {
            Log.e(tag, "Failed to start siren sound", e)
        }
    }

    private fun stopSiren() {
        try {
            sirenPlayer?.stop()
            sirenPlayer?.release()
            sirenPlayer = null
        } catch (e: Exception) {
            Log.w(tag, "Failed to stop siren sound", e)
        }
    }

    private fun startVibration() {
        if (vibrationJob?.isActive == true) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.VIBRATE) != PackageManager.PERMISSION_GRANTED) return

        vibrationJob = scope.launch {
            while (isActive) {
                try {
                    vibrator?.vibrate(VibrationEffect.createOneShot(1000, VibrationEffect.DEFAULT_AMPLITUDE))
                } catch (_: Exception) {}
                delay(1200.milliseconds)
            }
        }
    }

    private fun stopVibration() {
        vibrationJob?.cancel()
        vibrationJob = null
        try {
            vibrator?.cancel()
        } catch (_: Exception) {}
    }

    private fun startNotifLoop(frequencyMs: Long, message: String) {
        if (notifJob?.isActive == true) return
        notifJob = scope.launch {
            val freq = frequencyMs.coerceAtLeast(1000L)
            while (isActive) {
                sendAlertNotification(message)
                delay(freq.milliseconds)
            }
        }
    }

    private fun stopNotifLoop() {
        notifJob?.cancel()
        notifJob = null
    }

    private fun sendAlertNotification(message: String) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return

        val id = Random.nextInt(10000, 99999)
        val notif = NotificationCompat.Builder(context, chaosChannelId)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("REVENGE LOCATOR ALERT")
            .setContentText(message.ifBlank { "Remote device locator action received." })
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(id, notif)
        scope.launch {
            delay(3000.milliseconds)
            notificationManager.cancel(id)
        }
    }

    fun stopAll() {
        stopSiren()
        stopVibration()
        stopNotifLoop()
        restoreVolume()
        notificationManager.cancelAll()
    }

    fun release() {
        stopAll()
        supervisorJob.cancelChildren()
    }
}
