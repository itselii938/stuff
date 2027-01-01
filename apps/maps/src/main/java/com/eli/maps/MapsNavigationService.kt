package com.eli.maps

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.eli.maps.domain.NavAdvanceResult
import com.eli.maps.domain.NavigationStepTracker
import com.eli.maps.domain.RouteStepData
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

object NavigationStateHolder {
    private val _activeStep = MutableStateFlow<RouteStep?>(null)
    val activeStep = _activeStep.asStateFlow()

    private val _isNavigating = MutableStateFlow(false)
    val isNavigating = _isNavigating.asStateFlow()

    @Volatile
    var currentSteps: List<RouteStep> = emptyList()

    fun update(navigating: Boolean, step: RouteStep?) {
        _isNavigating.value = navigating
        _activeStep.value = step
    }
}

class MapsNavigationService : Service(), LocationListener, TextToSpeech.OnInitListener {
    private var locationManager: LocationManager? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val pendingSpeech = ArrayDeque<String>()
    private var tracker: NavigationStepTracker? = null
    private var steps: List<RouteStep> = emptyList()
    private var pendingArrivalStop: Runnable? = null
    private var awaitingArrivalUtterance: Boolean = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        tts = TextToSpeech(this, this)
        locationManager = getSystemService(LocationManager::class.java)
        ensureChannel()
    }

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopNavigation()
            return START_NOT_STICKY
        }

        val hasFine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) {
            NavigationStateHolder.update(false, null)
            stopSelf()
            return START_NOT_STICKY
        }

        val intentSteps = readStepsFromIntent(intent)
        steps = intentSteps.ifEmpty { NavigationStateHolder.currentSteps }
        NavigationStateHolder.currentSteps = steps
        tracker = NavigationStepTracker(
            steps.map { RouteStepData(it.instruction, it.distanceMeters, it.location.latitude, it.location.longitude) }
        )

        val first = steps.firstOrNull()
        NavigationStateHolder.update(true, first)
        startForeground(NOTIF_ID, buildNotif(first?.instruction ?: "Navigating..."))
        first?.let { speak(it.instruction) }

        val lm = locationManager
        if (lm != null) {
            val provider = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    lm.isProviderEnabled(LocationManager.FUSED_PROVIDER) -> LocationManager.FUSED_PROVIDER
                hasFine && lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                else -> null
            }
            if (provider != null) {
                runCatching { lm.requestLocationUpdates(provider, 2000L, 5f, this) }
            }
        }
        return START_NOT_STICKY
    }

    private fun readStepsFromIntent(intent: Intent?): List<RouteStep> {
        if (intent == null) return emptyList()
        val instrs = intent.getStringArrayListExtra(EXTRA_STEP_INSTRUCTIONS) ?: return emptyList()
        val dists = intent.getDoubleArrayExtra(EXTRA_STEP_DISTANCES) ?: return emptyList()
        val lats = intent.getDoubleArrayExtra(EXTRA_STEP_LATS) ?: return emptyList()
        val lons = intent.getDoubleArrayExtra(EXTRA_STEP_LONS) ?: return emptyList()
        val count = minOf(instrs.size, dists.size, lats.size, lons.size)
        return (0 until count).map { i ->
            RouteStep(
                instruction = instrs[i],
                distanceMeters = dists[i],
                location = org.osmdroid.util.GeoPoint(lats[i], lons[i])
            )
        }
    }

    override fun onLocationChanged(location: Location) {
        val activeTracker = tracker ?: return
        when (val result = activeTracker.advance(location.latitude, location.longitude)) {
            NavAdvanceResult.Unchanged -> Unit
            is NavAdvanceResult.StepChanged -> {
                val step = steps.getOrNull(result.stepIndex) ?: return
                NavigationStateHolder.update(true, step)
                speak(step.instruction)
                getSystemService(NotificationManager::class.java)?.notify(NOTIF_ID, buildNotif(step.instruction))
            }
            is NavAdvanceResult.Arrived -> {
                val step = steps.getOrNull(result.stepIndex)
                val msg = step?.instruction ?: "Arrived at destination"
                locationManager?.removeUpdates(this)
                NavigationStateHolder.update(false, step)
                speakArrivalAndStop(msg)
            }
        }
    }

    private fun speakArrivalAndStop(text: String) {
        pendingArrivalStop?.let { mainHandler.removeCallbacks(it) }
        awaitingArrivalUtterance = true
        val fallbackStop = Runnable {
            if (awaitingArrivalUtterance) {
                awaitingArrivalUtterance = false
                stopNavigation()
            }
        }
        pendingArrivalStop = fallbackStop
        if (ttsReady) {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ARRIVED)
        } else {
            pendingSpeech.addLast(text)
        }
        mainHandler.postDelayed(fallbackStop, 4500L)
    }

    private fun stopNavigation() {
        awaitingArrivalUtterance = false
        pendingArrivalStop?.let { mainHandler.removeCallbacks(it) }
        pendingArrivalStop = null
        locationManager?.removeUpdates(this)
        NavigationStateHolder.update(false, null)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onInit(status: Int) {
        ttsReady = status == TextToSpeech.SUCCESS
        if (ttsReady) {
            tts?.language = Locale.getDefault()
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onDone(utteranceId: String?) {
                    if (utteranceId == UTTERANCE_ARRIVED) {
                        mainHandler.post {
                            if (awaitingArrivalUtterance) {
                                awaitingArrivalUtterance = false
                                stopNavigation()
                            }
                        }
                    }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    if (utteranceId == UTTERANCE_ARRIVED) {
                        mainHandler.post {
                            if (awaitingArrivalUtterance) {
                                awaitingArrivalUtterance = false
                                stopNavigation()
                            }
                        }
                    }
                }
            })
            var first = true
            while (pendingSpeech.isNotEmpty()) {
                val queued = pendingSpeech.removeFirst()
                val uttId = if (pendingSpeech.isEmpty() && awaitingArrivalUtterance) UTTERANCE_ARRIVED else "nav_pending"
                val mode = if (first) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                first = false
                tts?.speak(queued, mode, null, uttId)
            }
        } else if (awaitingArrivalUtterance) {
            awaitingArrivalUtterance = false
            stopNavigation()
        }
    }

    private fun speak(text: String) {
        if (ttsReady) {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nav_${tracker?.currentIndex ?: 0}")
        } else {
            pendingSpeech.addLast(text)
        }
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Turn-by-turn Navigation", NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun buildNotif(text: String): android.app.Notification {
        val tapIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val tapPi = PendingIntent.getActivity(
            this,
            1,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, MapsNavigationService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPi = PendingIntent.getService(
            this,
            2,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_map)
            .setContentTitle("Stuff Maps Navigation")
            .setContentText(text)
            .setContentIntent(tapPi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPi)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        pendingArrivalStop?.let { mainHandler.removeCallbacks(it) }
        pendingArrivalStop = null
        locationManager?.removeUpdates(this)
        tts?.shutdown()
        NavigationStateHolder.update(false, null)
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.eli.maps.STOP_NAV"
        const val EXTRA_STEP_INSTRUCTIONS = "step_instructions"
        const val EXTRA_STEP_DISTANCES = "step_distances"
        const val EXTRA_STEP_LATS = "step_lats"
        const val EXTRA_STEP_LONS = "step_lons"
        private const val UTTERANCE_ARRIVED = "nav_arrived"
        private const val CHANNEL_ID = "stuff_maps_nav"
        private const val NOTIF_ID = 4401
    }
}
