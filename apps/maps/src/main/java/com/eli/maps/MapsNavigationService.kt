package com.eli.maps

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.IBinder
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.osmdroid.util.GeoPoint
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
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var stepIndex = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        tts = TextToSpeech(this, this)
        locationManager = getSystemService(LocationManager::class.java)
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            NavigationStateHolder.update(false, null)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        stepIndex = 0
        val first = NavigationStateHolder.currentSteps.firstOrNull()
        NavigationStateHolder.update(true, first)
        startForeground(NOTIF_ID, buildNotif(first?.instruction ?: "Navigating…"))
        first?.let { speak(it.instruction) }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            runCatching {
                locationManager?.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000L, 5f, this)
            }
        }
        return START_STICKY
    }

    override fun onLocationChanged(location: Location) {
        val steps = NavigationStateHolder.currentSteps
        if (stepIndex >= steps.size) return
        val currentPt = GeoPoint(location.latitude, location.longitude)
        val next = steps.getOrNull(stepIndex + 1)
        if (next != null && currentPt.distanceToAsDouble(next.location) < 35.0) {
            stepIndex++
            NavigationStateHolder.update(true, next)
            speak(next.instruction)
            val nm = getSystemService(NotificationManager::class.java)
            nm.notify(NOTIF_ID, buildNotif(next.instruction))
        }
    }

    override fun onInit(status: Int) {
        ttsReady = status == TextToSpeech.SUCCESS
        if (ttsReady) tts?.language = Locale.getDefault()
    }

    private fun speak(text: String) {
        if (ttsReady) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nav_$stepIndex")
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Turn-by-turn Navigation", NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun buildNotif(text: String) = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.ic_dialog_map)
        .setContentTitle("Stuff Maps Navigation")
        .setContentText(text)
        .setOngoing(true)
        .build()

    override fun onDestroy() {
        locationManager?.removeUpdates(this)
        tts?.shutdown()
        NavigationStateHolder.update(false, null)
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.eli.maps.STOP_NAV"
        private const val CHANNEL_ID = "stuff_maps_nav"
        private const val NOTIF_ID = 4401
    }
}
