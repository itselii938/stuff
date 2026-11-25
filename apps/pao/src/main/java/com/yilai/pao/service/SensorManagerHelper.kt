package com.yilai.pao.service

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.ArrayDeque
import kotlin.math.pow
import kotlin.math.sqrt

class SensorManagerHelper(context: Context) : SensorEventListener {

    private val sensorManager =
        context.getSystemService(Context.SENSOR_SERVICE) as SensorManager

    private val stepCounterSensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
    private val stepDetectorSensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
    private val pressureSensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_PRESSURE)

    // Motion & Biomechanics Sensors
    private val linearAccelerationSensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val accelerometerSensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyroscopeSensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val rotationVectorSensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

    // Environmental Sensors
    private val ambientTemperatureSensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_AMBIENT_TEMPERATURE)
    private val relativeHumiditySensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_RELATIVE_HUMIDITY)
    private val lightSensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)

    val hasPressureSensor: Boolean get() = pressureSensor != null
    val hasTemperatureSensor: Boolean get() = ambientTemperatureSensor != null
    val hasHumiditySensor: Boolean get() = relativeHumiditySensor != null
    val hasLightSensor: Boolean get() = lightSensor != null
    val hasStepSensor: Boolean get() = stepCounterSensor != null || stepDetectorSensor != null

    private val _stepCountState = MutableStateFlow(0)
    val stepCountState: StateFlow<Int> = _stepCountState.asStateFlow()

    private val _cadenceState = MutableStateFlow(0) // Steps Per Minute
    val cadenceState: StateFlow<Int> = _cadenceState.asStateFlow()

    private val _altitudeChangeState = MutableStateFlow(0.0) // Cumulative Positive Ascent Meters
    val altitudeChangeState: StateFlow<Double> = _altitudeChangeState.asStateFlow()

    private val _verticalOscillationState = MutableStateFlow(0.0) // cm
    val verticalOscillationState: StateFlow<Double> = _verticalOscillationState.asStateFlow()

    private val _rotationRateState = MutableStateFlow(0f) // rad/s
    val rotationRateState: StateFlow<Float> = _rotationRateState.asStateFlow()

    private val _temperatureState = MutableStateFlow(0f) // °C
    val temperatureState: StateFlow<Float> = _temperatureState.asStateFlow()

    private val _humidityState = MutableStateFlow(0f) // %
    val humidityState: StateFlow<Float> = _humidityState.asStateFlow()

    private val _lightState = MutableStateFlow(0f) // lux
    val lightState: StateFlow<Float> = _lightState.asStateFlow()

    private var initialStepCounterValue = -1
    private var lastFilteredAltitude = -1.0
    private var cumulativeAscentMeters = 0.0

    // Rotation matrix for earth-frame transformation
    private val rotationMatrix = FloatArray(9)
    private val rotationVectorValues = FloatArray(5)
    private var hasRotationMatrix = false

    // Exponential moving average for vertical oscillation
    private var smoothedVerticalOscillation = 0.0

    private val stepTimestamps = ArrayDeque<Long>()
    private val cadenceWindowMillis = 15_000L // 15 seconds window

    fun startListening() {
        stepCounterSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
        stepDetectorSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_FASTEST)
        }
        pressureSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }

        linearAccelerationSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        } ?: accelerometerSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }

        gyroscopeSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
        rotationVectorSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }

        ambientTemperatureSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
        relativeHumiditySensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
        lightSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    fun stopListening() {
        sensorManager.unregisterListener(this)
    }

    fun reset() {
        initialStepCounterValue = -1
        lastFilteredAltitude = -1.0
        cumulativeAscentMeters = 0.0
        hasRotationMatrix = false
        smoothedVerticalOscillation = 0.0

        _stepCountState.value = 0
        _cadenceState.value = 0
        _altitudeChangeState.value = 0.0
        _verticalOscillationState.value = 0.0
        _rotationRateState.value = 0f
        _temperatureState.value = 0f
        _humidityState.value = 0f
        _lightState.value = 0f
        stepTimestamps.clear()
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null) return

        when (event.sensor.type) {
            Sensor.TYPE_STEP_COUNTER -> {
                val totalStepsOnDevice = event.values[0].toInt()
                if (initialStepCounterValue < 0) {
                    initialStepCounterValue = totalStepsOnDevice
                }
                val currentSessionSteps = (totalStepsOnDevice - initialStepCounterValue).coerceAtLeast(0)
                _stepCountState.value = currentSessionSteps
            }

            Sensor.TYPE_STEP_DETECTOR -> {
                val now = System.currentTimeMillis()
                stepTimestamps.addLast(now)
                cleanOldStepTimestamps(now)
                calculateCadence()
                if (stepCounterSensor == null) {
                    _stepCountState.value += 1
                }
            }

            Sensor.TYPE_ROTATION_VECTOR -> {
                System.arraycopy(event.values, 0, rotationVectorValues, 0, event.values.size.coerceAtMost(5))
                SensorManager.getRotationMatrixFromVector(rotationMatrix, rotationVectorValues)
                hasRotationMatrix = true
            }

            Sensor.TYPE_LINEAR_ACCELERATION, Sensor.TYPE_ACCELEROMETER -> {
                val ax = event.values[0]
                val ay = event.values[1]
                val az = event.values[2]

                val earthVertAccel: Double = if (hasRotationMatrix && event.sensor.type == Sensor.TYPE_LINEAR_ACCELERATION) {
                    // Transform device acceleration to Earth frame using rotation matrix
                    // R[2]*ax + R[5]*ay + R[8]*az is the Earth Z-axis vertical component
                    val r = rotationMatrix
                    val zAccel = r[2] * ax + r[5] * ay + r[8] * az
                    kotlin.math.abs(zAccel.toDouble())
                } else {
                    val magnitude = sqrt((ax * ax + ay * ay + az * az).toDouble())
                    (magnitude - 9.81).coerceAtLeast(0.0)
                }

                // Pocket-invariant vertical oscillation calculation (cm)
                val instantVertOscCm = earthVertAccel * 1.8
                smoothedVerticalOscillation = 0.85 * smoothedVerticalOscillation + 0.15 * instantVertOscCm
                _verticalOscillationState.value = smoothedVerticalOscillation.coerceIn(0.0, 25.0)
            }

            Sensor.TYPE_PRESSURE -> {
                val pressureHpa = event.values[0]
                val currentAltitudeMeters = 44330.0 * (1.0 - (pressureHpa / 1013.25f).toDouble().pow(1.0 / 5.255))

                if (lastFilteredAltitude < 0.0) {
                    lastFilteredAltitude = currentAltitudeMeters
                } else {
                    val diff = currentAltitudeMeters - lastFilteredAltitude
                    // Hysteresis noise threshold (0.6m) to ignore body heat / pocket pressure fluctuation
                    if (diff > 0.6) {
                        cumulativeAscentMeters += diff
                        lastFilteredAltitude = currentAltitudeMeters
                        _altitudeChangeState.value = cumulativeAscentMeters
                    } else if (diff < -0.6) {
                        lastFilteredAltitude = currentAltitudeMeters
                    }
                }
            }

            Sensor.TYPE_GYROSCOPE -> {
                val gx = event.values[0]
                val gy = event.values[1]
                val gz = event.values[2]
                val rotationRate = sqrt((gx * gx + gy * gy + gz * gz).toDouble()).toFloat()
                _rotationRateState.value = rotationRate
            }

            Sensor.TYPE_AMBIENT_TEMPERATURE -> {
                _temperatureState.value = event.values[0]
            }

            Sensor.TYPE_RELATIVE_HUMIDITY -> {
                _humidityState.value = event.values[0]
            }

            Sensor.TYPE_LIGHT -> {
                _lightState.value = event.values[0]
            }
        }
    }

    private fun cleanOldStepTimestamps(nowMillis: Long) {
        val cutoff = nowMillis - cadenceWindowMillis
        while (stepTimestamps.isNotEmpty() && stepTimestamps.peekFirst()!! < cutoff) {
            stepTimestamps.removeFirst()
        }
    }

    private fun calculateCadence() {
        val stepsInWindow = stepTimestamps.size
        if (stepsInWindow == 0) {
            _cadenceState.value = 0
            return
        }
        val minutesInWindow = cadenceWindowMillis / 60_000.0
        val spm = (stepsInWindow / minutesInWindow).toInt()
        _cadenceState.value = spm
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
