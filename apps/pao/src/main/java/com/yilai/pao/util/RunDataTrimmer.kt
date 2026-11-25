package com.yilai.pao.util

import com.yilai.pao.data.db.LocationPointEntity
import com.yilai.pao.data.db.RunEntity
import kotlin.math.roundToInt

data class TrimmedRunResult(
    val updatedRun: RunEntity,
    val trimmedPoints: List<LocationPointEntity>,
    val startPointsTrimmedCount: Int,
    val endPointsTrimmedCount: Int
)

object RunDataTrimmer {

    /**
     * Trims stationary/handling noise at the start and end of a workout.
     * Stationary points are identified by speed < 0.35 m/s (~1.2 km/h).
     */
    fun trimStationaryBuffers(run: RunEntity, points: List<LocationPointEntity>): TrimmedRunResult {
        if (points.size < 4) {
            return TrimmedRunResult(run, points, 0, 0)
        }

        val sortedPoints = points.sortedBy { it.timestampMillis }

        fun effectiveSpeed(idx: Int): Double {
            val pt = sortedPoints[idx]
            if (pt.speedMps > 0.1f) return pt.speedMps.toDouble()
            if (idx > 0) {
                val prev = sortedPoints[idx - 1]
                val dt = (pt.timestampMillis - prev.timestampMillis) / 1000.0
                if (dt > 0.2) {
                    return distanceBetweenMeters(prev.latitude, prev.longitude, pt.latitude, pt.longitude) / dt
                }
            }
            return 0.0
        }

        // Find start trim index (leading stationary points)
        var startIndex = 0
        while (startIndex < sortedPoints.size - 1 && effectiveSpeed(startIndex) < 0.35) {
            startIndex++
        }

        // Find end trim index (trailing stationary points)
        var endIndex = sortedPoints.lastIndex
        while (endIndex > startIndex && effectiveSpeed(endIndex) < 0.35) {
            endIndex--
        }

        val startTrimmedCount = startIndex
        val endTrimmedCount = sortedPoints.lastIndex - endIndex

        if (startTrimmedCount == 0 && endTrimmedCount == 0) {
            return TrimmedRunResult(run, points, 0, 0)
        }

        val trimmedPoints = sortedPoints.subList(startIndex, endIndex + 1)
        if (trimmedPoints.size < 2) {
            return TrimmedRunResult(run, points, 0, 0)
        }

        // Preserve pause exclusions by subtracting only the trimmed buffer durations
        val trimmedLeadingMs = (sortedPoints[startIndex].timestampMillis - sortedPoints.first().timestampMillis).coerceAtLeast(0L)
        val trimmedTrailingMs = (sortedPoints.last().timestampMillis - sortedPoints[endIndex].timestampMillis).coerceAtLeast(0L)
        val newStartTime = trimmedPoints.first().timestampMillis
        val newEndTime = trimmedPoints.last().timestampMillis
        val newDuration = (run.durationMillis - trimmedLeadingMs - trimmedTrailingMs)
            .coerceAtLeast(1000L)
            .coerceAtMost((newEndTime - newStartTime).coerceAtLeast(1000L))

        var newDistanceMeters = 0.0
        var newMaxSpeedMps = 0.0

        for (i in 0 until trimmedPoints.size - 1) {
            val p1 = trimmedPoints[i]
            val p2 = trimmedPoints[i + 1]
            val dist = distanceBetweenMeters(p1.latitude, p1.longitude, p2.latitude, p2.longitude)
            val dt = (p2.timestampMillis - p1.timestampMillis) / 1000.0
            val segSpeed = if (dt > 0.1) dist / dt else p2.speedMps.toDouble()
            if (segSpeed <= 12.5) {
                newDistanceMeters += dist
            }
            val candidateMax = maxOf(p2.speedMps.toDouble(), segSpeed.coerceAtMost(12.5))
            if (candidateMax > newMaxSpeedMps) {
                newMaxSpeedMps = candidateMax
            }
        }

        val newPaceSecPerKm = if (newDistanceMeters >= 10.0 && newDuration >= 1000L) {
            val kilometers = newDistanceMeters / 1000.0
            val durationSec = newDuration / 1000.0
            (durationSec / kilometers).roundToInt()
        } else {
            0
        }

        val newSteps = (trimmedPoints.last().stepCountAtPoint - trimmedPoints.first().stepCountAtPoint).coerceAtLeast(0)
        val activeCadenceSamples = trimmedPoints.map { it.cadenceSpm }.filter { it > 0 }
        val newAvgCadence = if (activeCadenceSamples.isNotEmpty()) {
            activeCadenceSamples.average().roundToInt()
        } else 0

        val activeVertSamples = trimmedPoints.map { it.verticalOscillation }.filter { it > 0.0 }
        val newAvgVert = if (activeVertSamples.isNotEmpty()) {
            activeVertSamples.average()
        } else 0.0

        val newCalories = (newDistanceMeters / 1000.0 * 60 + newSteps * 0.04).roundToInt()

        val updatedRun = run.copy(
            startTimeMillis = newStartTime,
            endTimeMillis = newEndTime,
            durationMillis = newDuration,
            distanceMeters = newDistanceMeters,
            avgPaceSecPerKm = newPaceSecPerKm,
            maxSpeedMps = newMaxSpeedMps,
            totalSteps = if (newSteps > 0) newSteps else run.totalSteps,
            avgCadenceSpm = if (newAvgCadence > 0) newAvgCadence else run.avgCadenceSpm,
            caloriesBurned = newCalories,
            avgVerticalOscillation = newAvgVert
        )

        return TrimmedRunResult(
            updatedRun = updatedRun,
            trimmedPoints = trimmedPoints,
            startPointsTrimmedCount = startTrimmedCount,
            endPointsTrimmedCount = endTrimmedCount
        )
    }

    private fun distanceBetweenMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0 // Earth radius in meters
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
                Math.sin(dLon / 2) * Math.sin(dLon / 2)
        val c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
        return r * c
    }
}
