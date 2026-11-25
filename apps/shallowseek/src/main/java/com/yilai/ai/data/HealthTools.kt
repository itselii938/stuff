package com.yilai.ai.data

import android.Manifest
import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.time.TimeRangeFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Health reads. Steps come from Health Connect when it is installed, and otherwise from the
 * hardware step counter, which is what most phones actually have. Rich data (sleep, heart
 * rate, workouts) would extend the Health Connect branch only.
 */
object HealthTools {

    private fun client(context: Context): HealthConnectClient? =
        when (HealthConnectClient.getSdkStatus(context)) {
            HealthConnectClient.SDK_AVAILABLE -> HealthConnectClient.getOrCreate(context)
            else -> null
        }

    val readPermissions: Set<String> = setOf(
        HealthPermission.getReadPermission(StepsRecord::class)
    )

    fun isAvailable(context: Context): Boolean = client(context) != null

    private suspend fun healthConnectReadable(context: Context): Boolean {
        val hc = client(context) ?: return false
        val granted = runCatching { hc.permissionController.getGrantedPermissions() }.getOrNull().orEmpty()
        return granted.containsAll(readPermissions)
    }

    /**
     * Health Connect permissions are granted through Health Connect's own dialog, which a plain
     * runtime request cannot open. So the JIT ask is ACTIVITY_RECOGNITION (the sensor path), and
     * Health Connect is read only when the user has already granted it there.
     */
    fun requiredPermission(context: Context): String? = Manifest.permission.ACTIVITY_RECOGNITION

    /** Today's step count, or a clear explanation of why it is unavailable. */
    suspend fun stepsToday(context: Context): String {
        val hc = client(context)
        if (hc != null && healthConnectReadable(context)) return stepsFromHealthConnect(hc)
        return stepsFromSensor(context)
            ?: "(no step count available: Health Connect is not installed and this phone " +
                "reports no step counter)"
    }

    private suspend fun stepsFromHealthConnect(hc: HealthConnectClient): String {
        val zone = ZoneId.systemDefault()
        val start = LocalDate.now(zone).atStartOfDay(zone).toInstant()
        val end = Instant.now()
        return runCatching {
            val response = hc.aggregate(
                AggregateRequest(
                    metrics = setOf(StepsRecord.COUNT_TOTAL),
                    timeRangeFilter = TimeRangeFilter.between(start, end)
                )
            )
            val steps = response[StepsRecord.COUNT_TOTAL]
            if (steps == null) "(no step data recorded today)"
            else "Steps today: $steps"
        }.getOrElse { "(could not read health data: ${it.message ?: "unknown error"})" }
    }

    /**
     * TYPE_STEP_COUNTER reports steps since boot, so "today" is a delta against a baseline
     * kept per day. A counter that goes backwards means the phone rebooted; the baseline
     * starts over in that case rather than reporting a negative count.
     */
    private suspend fun stepsFromSensor(context: Context): String? = withContext(Dispatchers.IO) {
        if (!DeviceTools.isGranted(context, Manifest.permission.ACTIVITY_RECOGNITION)) {
            return@withContext "(activity permission not granted, so steps cannot be counted)"
        }
        StepCounter.start(context)

        // A counter that reported recently is the answer; otherwise give it a moment to speak.
        var reading = StepCounter.latest(context)
        val fresh = reading != null && System.currentTimeMillis() - reading.second < 30 * 60 * 1000
        if (!fresh) {
            val deadline = System.currentTimeMillis() + 3_000
            while (reading == null && System.currentTimeMillis() < deadline) {
                delay(200)
                reading = StepCounter.latest(context)
            }
        }
        val (totalSteps, takenAt) = reading
            ?: return@withContext "(this phone's step counter has not reported a value yet, " +
                "and Health Connect is not available)"

        val today = LocalDate.now().toString()
        val prefs = context.getSharedPreferences("health", Context.MODE_PRIVATE)
        val storedDay = prefs.getString("steps_day", null)
        val lastTotal = prefs.getLong("steps_last_total", -1L)

        val rebooted = lastTotal >= 0 && totalSteps < lastTotal
        val firstOfDay = storedDay != today
        val baseline = when {
            rebooted -> 0L                          // counter restarted with the phone
            firstOfDay -> totalSteps                // nothing recorded earlier today is visible
            else -> prefs.getLong("steps_baseline", 0L)
        }
        val steps = (totalSteps - baseline).coerceAtLeast(0)

        prefs.edit()
            .putString("steps_day", today)
            .putLong("steps_last_total", totalSteps)
            .putLong("steps_baseline", baseline)
            .apply()

        val ageMinutes = ((System.currentTimeMillis() - takenAt) / 60_000).toInt()
        val age = if (ageMinutes < 1) "just now" else "$ageMinutes min ago"
        val caveat = if (firstOfDay) {
            " - this is the first read today, so earlier steps are not visible to the app"
        } else {
            ""
        }
        return@withContext "Steps today: $steps (from this phone's step counter, read $age)$caveat"
    }
}
