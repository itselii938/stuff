package com.yilai.pao.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Binder
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.yilai.pao.MainActivity
import com.yilai.pao.R
import com.yilai.pao.data.db.LocationPointEntity
import com.yilai.pao.data.db.RunEntity
import com.yilai.pao.data.db.RunRepository
import com.yilai.pao.util.RunDataTrimmer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.ArrayDeque
import kotlin.math.roundToInt

enum class TrackingStatus {
    STOPPED, RUNNING, PAUSED
}

data class RunTrackingState(
    val status: TrackingStatus = TrackingStatus.STOPPED,
    val currentRunId: Long = 0L,
    val startTimeMillis: Long = 0L,
    val durationMillis: Long = 0L,
    val distanceMeters: Double = 0.0,
    val currentPaceSecPerKm: Int = 0,
    val avgPaceSecPerKm: Int = 0,
    val maxSpeedMps: Double = 0.0,
    val steps: Int = 0,
    val cadenceSpm: Int = 0,
    val elevationGainMeters: Double = 0.0,
    val caloriesBurned: Int = 0,
    val verticalOscillation: Double = 0.0,
    val temperature: Float = 0f,
    val humidity: Float = 0f,
    val lightLux: Float = 0f,
    val locationPoints: List<LocationPointEntity> = emptyList()
)

class RunTrackingService : Service() {

    inner class LocalBinder : Binder() {
        fun getService(): RunTrackingService = this@RunTrackingService
    }

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var sensorHelper: SensorManagerHelper
    private lateinit var locationClient: LocationClient
    private lateinit var runRepository: RunRepository

    private var timerJob: Job? = null
    private var locationJob: Job? = null
    private val sensorJobs = mutableListOf<Job>()

    private var lastSmoothedLat: Double? = null
    private var lastSmoothedLng: Double? = null
    private var lastLocationTimestamp: Long = 0L
    private var lastStepTimestampAtFix: Long = 0L
    private var lastObservedSteps: Int = 0
    private var lastGpsAltitudeMeters: Double? = null
    private var gpsElevationGainMeters: Double = 0.0

    // Rolling window for live pace calculation (10 seconds)
    private val recentLocationFixes = ArrayDeque<Pair<Long, Double>>()

    companion object {
        const val ACTION_START = "ACTION_START"
        const val ACTION_PAUSE = "ACTION_PAUSE"
        const val ACTION_RESUME = "ACTION_RESUME"
        const val ACTION_STOP = "ACTION_STOP"

        const val CHANNEL_ID = "pao_run_tracking_channel"
        const val NOTIFICATION_ID = 1001

        private val _trackingState = MutableStateFlow(RunTrackingState())
        val trackingState: StateFlow<RunTrackingState> = _trackingState.asStateFlow()
    }

    override fun onCreate() {
        super.onCreate()
        sensorHelper = SensorManagerHelper(applicationContext)
        locationClient = LocationClient(applicationContext)
        runRepository = RunRepository.getInstance(applicationContext)
        createNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startTracking()
            ACTION_PAUSE -> pauseTracking()
            ACTION_RESUME -> resumeTracking()
            ACTION_STOP -> stopTracking()
        }
        return START_NOT_STICKY
    }

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    private fun startTracking() {
        if (_trackingState.value.status == TrackingStatus.RUNNING) return
        if (!hasLocationPermission()) {
            _trackingState.value = RunTrackingState(status = TrackingStatus.STOPPED)
            stopSelf()
            return
        }

        val startTime = System.currentTimeMillis()
        sensorHelper.reset()
        sensorHelper.startListening()

        lastSmoothedLat = null
        lastSmoothedLng = null
        lastLocationTimestamp = 0L
        lastStepTimestampAtFix = 0L
        lastObservedSteps = 0
        lastGpsAltitudeMeters = null
        gpsElevationGainMeters = 0.0
        recentLocationFixes.clear()

        _trackingState.value = RunTrackingState(
            status = TrackingStatus.RUNNING,
            startTimeMillis = startTime
        )

        try {
            startForeground(NOTIFICATION_ID, buildNotification())
        } catch (_: SecurityException) {
            sensorHelper.stopListening()
            _trackingState.value = RunTrackingState(status = TrackingStatus.STOPPED)
            stopSelf()
            return
        }

        startTimer()
        observeSensorsAndLocation()
    }

    private fun pauseTracking() {
        if (_trackingState.value.status != TrackingStatus.RUNNING) return
        _trackingState.value = _trackingState.value.copy(status = TrackingStatus.PAUSED)
        timerJob?.cancel()
        updateNotification()
    }

    private fun resumeTracking() {
        if (_trackingState.value.status != TrackingStatus.PAUSED) return
        _trackingState.value = _trackingState.value.copy(status = TrackingStatus.RUNNING)
        startTimer()
        updateNotification()
    }

    private fun stopTracking() {
        val currentState = _trackingState.value
        if (currentState.status == TrackingStatus.STOPPED) return

        timerJob?.cancel()
        locationJob?.cancel()
        sensorJobs.forEach { it.cancel() }
        sensorJobs.clear()
        sensorHelper.stopListening()

        val finalDuration = currentState.durationMillis
        val finalDistance = currentState.distanceMeters
        val finalPace = calculatePaceSecPerKm(finalDuration, finalDistance)
        val finalEndTime = System.currentTimeMillis()

        val rawPointsToSave = currentState.locationPoints.toList()
        val avgVert = if (rawPointsToSave.isNotEmpty()) rawPointsToSave.map { it.verticalOscillation }.average() else 0.0
        val avgTemp = if (rawPointsToSave.isNotEmpty()) rawPointsToSave.map { it.temperature }.average().toFloat() else currentState.temperature
        val avgHum = currentState.humidity
        val avgLight = if (rawPointsToSave.isNotEmpty()) rawPointsToSave.map { it.lightLux }.average().toFloat() else currentState.lightLux

        val rawRunEntity = RunEntity(
            startTimeMillis = currentState.startTimeMillis,
            endTimeMillis = finalEndTime,
            durationMillis = finalDuration,
            distanceMeters = finalDistance,
            avgPaceSecPerKm = finalPace,
            maxSpeedMps = currentState.maxSpeedMps,
            totalSteps = currentState.steps,
            avgCadenceSpm = currentState.cadenceSpm,
            elevationGainMeters = currentState.elevationGainMeters,
            caloriesBurned = estimateCalories(finalDistance, currentState.steps),
            avgVerticalOscillation = avgVert,
            avgTemperature = avgTemp,
            avgHumidity = avgHum,
            avgLightLux = avgLight,
            isCompleted = true
        )

        // Post-process & trim start/end stationary handling buffers
        val trimmedResult = RunDataTrimmer.trimStationaryBuffers(rawRunEntity, rawPointsToSave)
        val runEntityToSave = trimmedResult.updatedRun
        val pointsToSave = trimmedResult.trimmedPoints

        _trackingState.value = RunTrackingState(status = TrackingStatus.STOPPED)
        stopForeground(STOP_FOREGROUND_REMOVE)

        // Save session inside a transaction and await completion before stopping service
        serviceScope.launch(NonCancellable + Dispatchers.IO) {
            try {
                runRepository.insertRunWithPoints(runEntityToSave, pointsToSave)
            } finally {
                withContext(Dispatchers.Main) {
                    stopSelf()
                }
            }
        }
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = serviceScope.launch {
            while (_trackingState.value.status == TrackingStatus.RUNNING) {
                delay(1000L)
                val newDuration = _trackingState.value.durationMillis + 1000L
                val currentDist = _trackingState.value.distanceMeters
                val avgPace = calculatePaceSecPerKm(newDuration, currentDist)
                _trackingState.value = _trackingState.value.copy(
                    durationMillis = newDuration,
                    avgPaceSecPerKm = avgPace
                )
                if (newDuration % 5000L == 0L) {
                    updateNotification()
                }
            }
        }
    }

    private fun observeSensorsAndLocation() {
        sensorJobs.forEach { it.cancel() }
        sensorJobs.clear()

        sensorJobs += sensorHelper.stepCountState.onEach { steps ->
            if (_trackingState.value.status == TrackingStatus.RUNNING) {
                if (steps > lastObservedSteps) {
                    lastObservedSteps = steps
                    lastStepTimestampAtFix = System.currentTimeMillis()
                }
                _trackingState.value = _trackingState.value.copy(
                    steps = steps,
                    caloriesBurned = estimateCalories(_trackingState.value.distanceMeters, steps)
                )
            }
        }.launchIn(serviceScope)

        sensorJobs += sensorHelper.cadenceState.onEach { cadence ->
            if (_trackingState.value.status == TrackingStatus.RUNNING) {
                _trackingState.value = _trackingState.value.copy(cadenceSpm = cadence)
            }
        }.launchIn(serviceScope)

        sensorJobs += sensorHelper.altitudeChangeState.onEach { altitude ->
            if (_trackingState.value.status == TrackingStatus.RUNNING) {
                _trackingState.value = _trackingState.value.copy(elevationGainMeters = altitude)
            }
        }.launchIn(serviceScope)

        sensorJobs += sensorHelper.verticalOscillationState.onEach { vert ->
            if (_trackingState.value.status == TrackingStatus.RUNNING) {
                _trackingState.value = _trackingState.value.copy(verticalOscillation = vert)
            }
        }.launchIn(serviceScope)

        sensorJobs += sensorHelper.temperatureState.onEach { temp ->
            if (_trackingState.value.status == TrackingStatus.RUNNING) {
                _trackingState.value = _trackingState.value.copy(temperature = temp)
            }
        }.launchIn(serviceScope)

        sensorJobs += sensorHelper.humidityState.onEach { hum ->
            if (_trackingState.value.status == TrackingStatus.RUNNING) {
                _trackingState.value = _trackingState.value.copy(humidity = hum)
            }
        }.launchIn(serviceScope)

        sensorJobs += sensorHelper.lightState.onEach { light ->
            if (_trackingState.value.status == TrackingStatus.RUNNING) {
                _trackingState.value = _trackingState.value.copy(lightLux = light)
            }
        }.launchIn(serviceScope)

        locationJob?.cancel()
        locationJob = locationClient.getLocationUpdates().onEach { location ->
            if (_trackingState.value.status == TrackingStatus.RUNNING) {
                processNewLocation(location)
            }
        }.launchIn(serviceScope)
    }

    private fun processNewLocation(location: Location) {
        if (!location.latitude.isFinite() || !location.longitude.isFinite()) return
        if (location.latitude == 0.0 && location.longitude == 0.0) return
        if (!location.hasAccuracy() || location.accuracy > 25.0f) return

        // Discard stale cached fixes delivered on startup (older than 15 seconds)
        val elapsedAgeNs = android.os.SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos
        if (elapsedAgeNs > 15_000_000_000L) return

        val now = System.currentTimeMillis().coerceAtLeast(lastLocationTimestamp + 50L)
        val rawLat = location.latitude
        val rawLng = location.longitude
        val prevLat = lastSmoothedLat
        val prevLng = lastSmoothedLng

        // Adaptive smoothing based on GPS accuracy so turns and corners are not cut short
        val alpha = when {
            location.accuracy <= 8.0f -> 0.85
            location.accuracy <= 15.0f -> 0.65
            else -> 0.45
        }
        val smoothedLat: Double
        val smoothedLng: Double
        if (prevLat == null || prevLng == null) {
            smoothedLat = rawLat
            smoothedLng = rawLng
        } else {
            smoothedLat = alpha * rawLat + (1.0 - alpha) * prevLat
            smoothedLng = alpha * rawLng + (1.0 - alpha) * prevLng
        }

        val timeDeltaSec = if (lastLocationTimestamp > 0L) (now - lastLocationTimestamp) / 1000.0 else 0.0
        var addedDistance = 0.0
        if (prevLat != null && prevLng != null && timeDeltaSec > 0.1) {
            val dist = distanceBetweenMeters(prevLat, prevLng, smoothedLat, smoothedLng)
            val impliedSpeed = dist / timeDeltaSec
            val minStepThreshold = maxOf(1.5, location.accuracy * 0.20)
            val recentSteps = !sensorHelper.hasStepSensor || (now - lastStepTimestampAtFix) <= 8_000L
            val gpsReportsStationary = location.hasSpeed() && location.speed < 0.35f && !recentSteps

            // Reject impossible spikes (> 12.5 m/s = 45 km/h) and stationary pocket drift
            if (dist >= minStepThreshold && impliedSpeed <= 12.5 && !gpsReportsStationary) {
                addedDistance = dist
            }
        }

        lastSmoothedLat = smoothedLat
        lastSmoothedLng = smoothedLng
        lastLocationTimestamp = now

        val currentState = _trackingState.value
        val newTotalDistance = currentState.distanceMeters + addedDistance

        recentLocationFixes.addLast(now to newTotalDistance)
        while (recentLocationFixes.isNotEmpty() && (now - recentLocationFixes.peekFirst()!!.first) > 10_000L) {
            recentLocationFixes.removeFirst()
        }

        val livePaceSecPerKm = calculateLivePaceFromWindow()
        val trustworthyLocationSpeed = location.hasSpeed() &&
            location.speed > 0.2f &&
            (!location.hasSpeedAccuracy() || location.speedAccuracyMetersPerSecond <= 3.0f)
        val computedSpeedMps = when {
            trustworthyLocationSpeed -> location.speed.toDouble()
            addedDistance > 0.0 && timeDeltaSec > 0.2 -> (addedDistance / timeDeltaSec).coerceAtMost(12.5)
            else -> 0.0
        }
        val maxSpeed = maxOf(currentState.maxSpeedMps, computedSpeedMps)

        // Fallback to GPS altitude ascent when the phone has no barometer sensor
        var updatedElevationGain = currentState.elevationGainMeters
        if (!sensorHelper.hasPressureSensor &&
            location.hasAltitude() &&
            (!location.hasVerticalAccuracy() || location.verticalAccuracyMeters <= 15.0f)
        ) {
            val alt = location.altitude
            val prevAlt = lastGpsAltitudeMeters
            if (prevAlt == null) {
                lastGpsAltitudeMeters = alt
            } else {
                val diff = alt - prevAlt
                if (diff > 1.8) {
                    gpsElevationGainMeters += diff
                    lastGpsAltitudeMeters = alt
                } else if (diff < -1.8) {
                    lastGpsAltitudeMeters = alt
                }
            }
            updatedElevationGain = maxOf(updatedElevationGain, gpsElevationGainMeters)
        }

        val pointEntity = LocationPointEntity(
            runId = 0L,
            timestampMillis = now,
            latitude = smoothedLat,
            longitude = smoothedLng,
            altitude = if (location.hasAltitude()) location.altitude else 0.0,
            speedMps = computedSpeedMps.toFloat(),
            stepCountAtPoint = currentState.steps,
            cadenceSpm = currentState.cadenceSpm,
            verticalOscillation = currentState.verticalOscillation,
            temperature = if (sensorHelper.hasTemperatureSensor) currentState.temperature else 0f,
            lightLux = if (sensorHelper.hasLightSensor) currentState.lightLux else 0f
        )

        val updatedPoints = currentState.locationPoints + pointEntity

        _trackingState.value = currentState.copy(
            distanceMeters = newTotalDistance,
            maxSpeedMps = maxSpeed,
            currentPaceSecPerKm = livePaceSecPerKm,
            avgPaceSecPerKm = calculatePaceSecPerKm(currentState.durationMillis, newTotalDistance),
            elevationGainMeters = updatedElevationGain,
            locationPoints = updatedPoints
        )
    }

    private fun calculateLivePaceFromWindow(): Int {
        if (recentLocationFixes.size < 2) return 0
        val oldest = recentLocationFixes.peekFirst()!!
        val newest = recentLocationFixes.peekLast()!!

        val timeDeltaSec = (newest.first - oldest.first) / 1000.0
        val distDeltaMeters = newest.second - oldest.second

        if (timeDeltaSec < 2.0 || distDeltaMeters < 1.0) return 0
        val speedMps = distDeltaMeters / timeDeltaSec
        if (speedMps < 0.4) return 0 // < 1.4 km/h considered stationary

        return (1000.0 / speedMps).roundToInt()
    }

    private fun calculatePaceSecPerKm(durationMillis: Long, distanceMeters: Double): Int {
        if (distanceMeters < 10.0 || durationMillis < 1000L) return 0
        val kilometers = distanceMeters / 1000.0
        val durationSec = durationMillis / 1000.0
        return (durationSec / kilometers).roundToInt()
    }

    private fun estimateCalories(distanceMeters: Double, steps: Int): Int {
        val km = distanceMeters / 1000.0
        return (km * 60 + steps * 0.04).roundToInt()
    }

    private fun distanceBetweenMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
                Math.sin(dLon / 2) * Math.sin(dLon / 2)
        val c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
        return r * c
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Run Tracking",
            NotificationManager.IMPORTANCE_LOW
        )
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): android.app.Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val state = _trackingState.value
        val distKm = String.format("%.2f km", state.distanceMeters / 1000.0)
        val durationSec = state.durationMillis / 1000L
        val timeStr = String.format("%02d:%02d", durationSec / 60, durationSec % 60)

        val title = if (state.status == TrackingStatus.PAUSED) "Run Paused" else "Tracking Run..."
        val contentText = "$distKm  |  $timeStr  |  Pace: ${formatPace(state.avgPaceSecPerKm)}"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(contentText)
            .setSmallIcon(R.drawable.ic_miniapp_pao_foreground)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun formatPace(paceSec: Int): String {
        if (paceSec <= 0) return "--:--"
        val min = paceSec / 60
        val sec = paceSec % 60
        return String.format("%d:%02d /km", min, sec)
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }
}
