package com.yilai.ai.data

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper

/**
 * Keeps one step-counter listener alive for the process and caches the last reading.
 *
 * Reading the counter synchronously on demand does not work on every device: this sensor is
 * reported on change, so a phone that has not moved since boot answers nothing at all. A
 * long-lived listener sees the value the moment it is reported and keeps it on disk for later
 * questions.
 */
object StepCounter : SensorEventListener {

    private const val PREFS = "health"
    private const val KEY_TOTAL = "step_counter_total"
    private const val KEY_AT = "step_counter_at"

    @Volatile private var started = false
    @Volatile private var appContext: Context? = null

    fun start(context: Context) {
        if (started) return
        if (!DeviceTools.isGranted(context, android.Manifest.permission.ACTIVITY_RECOGNITION)) return
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        val sensor = manager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: return
        // Set before registering: the first event can arrive immediately, and dropping it
        // would mean waiting for the next step before anything is cached.
        appContext = context.applicationContext
        started = manager.registerListener(
            this,
            sensor,
            SensorManager.SENSOR_DELAY_NORMAL,
            Handler(Looper.getMainLooper()),
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onSensorChanged(event: SensorEvent) {
        val total = event.values.firstOrNull()?.toLong() ?: return
        val context = appContext ?: return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_TOTAL, total)
            .putLong(KEY_AT, System.currentTimeMillis())
            .apply()
    }

    /** Last counter reading and when it was taken, or null if the sensor never reported. */
    fun latest(context: Context): Pair<Long, Long>? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val total = prefs.getLong(KEY_TOTAL, -1L)
        val at = prefs.getLong(KEY_AT, 0L)
        if (total < 0 || at <= 0) return null
        return total to at
    }
}
