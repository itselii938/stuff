package com.eli.recorder

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.yilai.stuff.core.StuffCapsuleAction
import com.yilai.stuff.core.StuffLiveCapsule
import com.yilai.stuff.core.StuffLiveCapsuleStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class RecorderForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var recorder: MediaRecorder? = null
    private var activeOutFile: File? = null
    private var tickerJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        when (intent?.action) {
            ACTION_START -> startRecordingInternal()
            ACTION_PAUSE -> pauseRecordingInternal()
            ACTION_RESUME -> resumeRecordingInternal()
            ACTION_STOP -> stopRecordingInternal()
        }
        return START_NOT_STICKY
    }

    private fun startRecordingInternal() {
        if (_isRecording.value) return
        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            _errorMessage.value = "Microphone permission is required to record."
            stopSelf()
            return
        }
        promoteForeground()
        val recDir = File(filesDir, "recordings").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.UK).format(Date())
        val out = File(recDir, "Voice_$stamp.m4a")
        val mr = MediaRecorder(this)
        val ok = runCatching {
            mr.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(128_000)
                setAudioSamplingRate(44_100)
                setOutputFile(out.absolutePath)
                prepare()
                start()
            }
        }.isSuccess

        if (!ok) {
            runCatching { mr.release() }
            runCatching { if (out.exists()) out.delete() }
            _errorMessage.value = "Unable to start recording."
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }

        recorder = mr
        activeOutFile = out
        _elapsedMs.value = 0L
        _amplitude.value = 0.05f
        _isPaused.value = false
        _isRecording.value = true

        updateNotification()
        publishCapsule()
        startTicker()
    }

    private fun pauseRecordingInternal() {
        if (!_isRecording.value || _isPaused.value) return
        runCatching { recorder?.pause() }
        _isPaused.value = true
        updateNotification()
        publishCapsule()
    }

    private fun resumeRecordingInternal() {
        if (!_isRecording.value || !_isPaused.value) return
        runCatching { recorder?.resume() }
        _isPaused.value = false
        updateNotification()
        publishCapsule()
    }

    private fun stopRecordingInternal() {
        tickerJob?.cancel()
        tickerJob = null
        val stopOk = runCatching { recorder?.stop() }.isSuccess
        runCatching { recorder?.release() }
        recorder = null
        val out = activeOutFile
        activeOutFile = null
        if (!stopOk && out != null && out.exists()) {
            runCatching { out.delete() }
            _errorMessage.value = "Recording too short to save."
        }
        _isRecording.value = false
        _isPaused.value = false
        _elapsedMs.value = 0L
        _amplitude.value = 0.05f
        _completedVersion.value = _completedVersion.value + 1
        StuffLiveCapsuleStore.remove(this, CAPSULE_ID)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            while (_isRecording.value) {
                delay(100L)
                if (!_isPaused.value) {
                    _elapsedMs.value = _elapsedMs.value + 100L
                    val amp = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
                    _amplitude.value = RecorderLogic.normalizeAmplitude(amp)
                }
            }
        }
    }

    private fun promoteForeground() {
        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notif)
        }
    }

    private fun updateNotification() {
        getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopPi = PendingIntent.getService(
            this,
            1,
            Intent(this, RecorderForegroundService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val paused = _isPaused.value
        val togglePi = PendingIntent.getService(
            this,
            2,
            Intent(this, RecorderForegroundService::class.java).apply {
                action = if (paused) ACTION_RESUME else ACTION_PAUSE
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(if (paused) "Recording paused" else "Recording voice memo")
            .setContentText("Tap to return to Voice Recorder")
            .setContentIntent(pi)
            .addAction(0, if (paused) "Resume" else "Pause", togglePi)
            .addAction(0, "Stop", stopPi)
            .setOngoing(true)
            .build()
    }

    private fun publishCapsule() {
        val paused = _isPaused.value
        val elapsed = _elapsedMs.value
        StuffLiveCapsuleStore.upsert(
            this,
            StuffLiveCapsule(
                id = CAPSULE_ID,
                appId = "recorder",
                priority = 90,
                title = "Recording",
                subtitle = if (paused) "Paused" else "Voice memo",
                iconKey = "mic",
                accentArgb = 0xFFFF5A6E,
                chronometerBaseMs = if (!paused) System.currentTimeMillis() - elapsed else elapsed,
                chronometerCountDown = false,
                isRunning = !paused,
                actions = listOf(
                    StuffCapsuleAction(
                        id = "rec_toggle",
                        label = if (paused) "Resume" else "Pause",
                        iconKey = if (paused) "play" else "pause",
                        serviceClass = RecorderForegroundService::class.java.name,
                        action = if (paused) ACTION_RESUME else ACTION_PAUSE
                    ),
                    StuffCapsuleAction(
                        id = "rec_stop",
                        label = "Stop",
                        iconKey = "stop",
                        serviceClass = RecorderForegroundService::class.java.name,
                        action = ACTION_STOP
                    )
                )
            )
        )
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Voice Recording", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    override fun onDestroy() {
        tickerJob?.cancel()
        runCatching { recorder?.release() }
        recorder = null
        StuffLiveCapsuleStore.remove(this, CAPSULE_ID)
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.eli.recorder.ACTION_START"
        const val ACTION_PAUSE = "com.eli.recorder.ACTION_PAUSE"
        const val ACTION_RESUME = "com.eli.recorder.ACTION_RESUME"
        const val ACTION_STOP = "com.eli.recorder.ACTION_STOP"
        private const val CHANNEL_ID = "stuff_recorder_channel"
        private const val NOTIFICATION_ID = 4301
        private const val CAPSULE_ID = "recorder"

        private val _isRecording = MutableStateFlow(false)
        val isRecording: StateFlow<Boolean> = _isRecording

        private val _isPaused = MutableStateFlow(false)
        val isPaused: StateFlow<Boolean> = _isPaused

        private val _elapsedMs = MutableStateFlow(0L)
        val elapsedMs: StateFlow<Long> = _elapsedMs

        private val _amplitude = MutableStateFlow(0.05f)
        val amplitude: StateFlow<Float> = _amplitude

        private val _completedVersion = MutableStateFlow(0)
        val completedVersion: StateFlow<Int> = _completedVersion

        private val _errorMessage = MutableStateFlow<String?>(null)
        val errorMessage: StateFlow<String?> = _errorMessage

        fun clearError() {
            _errorMessage.value = null
        }

        fun start(context: Context): Boolean {
            val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (!hasMic) {
                _errorMessage.value = "Microphone permission is required to record."
                return false
            }
            val intent = Intent(context, RecorderForegroundService::class.java).apply { action = ACTION_START }
            ContextCompat.startForegroundService(context, intent)
            return true
        }

        fun pause(context: Context) {
            context.startService(Intent(context, RecorderForegroundService::class.java).apply { action = ACTION_PAUSE })
        }

        fun resume(context: Context) {
            context.startService(Intent(context, RecorderForegroundService::class.java).apply { action = ACTION_RESUME })
        }

        fun stop(context: Context) {
            context.startService(Intent(context, RecorderForegroundService::class.java).apply { action = ACTION_STOP })
        }
    }
}
