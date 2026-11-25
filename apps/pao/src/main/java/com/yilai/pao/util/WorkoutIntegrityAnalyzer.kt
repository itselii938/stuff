package com.yilai.pao.util

import com.yilai.pao.data.db.LocationPointEntity
import com.yilai.pao.data.db.RunEntity

enum class IntegrityIssue(val title: String, val description: String) {
    TOO_SHORT(
        "Accidental / Too Short",
        "Workout duration (< 30s) or distance (< 40m) is extremely short, likely an accidental tap."
    ),
    STATIC_INDOOR_DRIFT(
        "Stationary GPS Drift",
        "No significant movement (< 50m) despite duration, likely stationary indoor tracking."
    ),
    IMPLAUSIBLE_VEHICLE_SPEED(
        "Implausible Speed",
        "Pace is unrealistically fast (> 35 km/h) for running, likely tracked in a vehicle."
    ),
    EMPTY_DATA(
        "Empty Workout",
        "Zero distance and zero steps recorded."
    )
}

data class WorkoutIntegrityResult(
    val isValid: Boolean,
    val primaryIssue: IntegrityIssue? = null,
    val details: String? = null
)

object WorkoutIntegrityAnalyzer {

    fun analyze(run: RunEntity, points: List<LocationPointEntity> = emptyList()): WorkoutIntegrityResult {
        val durationSec = run.durationMillis / 1000L
        val distanceMeters = run.distanceMeters
        val steps = run.totalSteps
        val avgSpeedMps = if (durationSec > 0) distanceMeters / durationSec else 0.0
        val avgSpeedKmh = avgSpeedMps * 3.6

        // 1. Empty data
        if (distanceMeters <= 0.0 && steps == 0) {
            return WorkoutIntegrityResult(
                isValid = false,
                primaryIssue = IntegrityIssue.EMPTY_DATA,
                details = "No movement or steps recorded."
            )
        }

        // 2. Accidental tap / extremely short
        if (durationSec < 30L || distanceMeters < 40.0) {
            return WorkoutIntegrityResult(
                isValid = false,
                primaryIssue = IntegrityIssue.TOO_SHORT,
                details = "Duration: ${durationSec}s, Distance: ${String.format("%.1f", distanceMeters)}m"
            )
        }

        // 3. Static drift (stationary indoor run)
        if (durationSec >= 60L && distanceMeters < 50.0 && avgSpeedKmh < 2.0 && steps < 30) {
            return WorkoutIntegrityResult(
                isValid = false,
                primaryIssue = IntegrityIssue.STATIC_INDOOR_DRIFT,
                details = "Stationary tracking for ${durationSec / 60}m with only ${String.format("%.1f", distanceMeters)}m movement."
            )
        }

        // 4. Implausible vehicle speed
        if (avgSpeedKmh > 35.0 || (run.maxSpeedMps * 3.6 > 65.0 && steps < 100)) {
            return WorkoutIntegrityResult(
                isValid = false,
                primaryIssue = IntegrityIssue.IMPLAUSIBLE_VEHICLE_SPEED,
                details = "Avg speed ${String.format("%.1f", avgSpeedKmh)} km/h exceeds normal running thresholds."
            )
        }

        return WorkoutIntegrityResult(isValid = true)
    }

    fun getFlaggedRuns(runs: List<RunEntity>): List<Pair<RunEntity, WorkoutIntegrityResult>> {
        return runs.mapNotNull { run ->
            val result = analyze(run)
            if (!result.isValid) run to result else null
        }
    }
}
