package com.yilai.pao.data.repository

import com.yilai.pao.data.db.LocationPointEntity
import com.yilai.pao.data.db.RunEntity
import com.yilai.pao.data.db.RunRepository
import com.yilai.pao.network.DeepSeekApiService
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

class InsightsRepository(
    private val runRepository: RunRepository,
    private val settingsRepository: SettingsRepository,
    private val apiService: DeepSeekApiService = DeepSeekApiService()
) {

    private val dateFormatter = SimpleDateFormat("dd MMM yyyy HH:mm", Locale.UK)

    // Static system prompts ensure 100% prefix cache hits on DeepSeek API for cost optimisation & lower latency
    companion object {
        private const val SYSTEM_PROMPT_SINGLE_RUN = """
            You are an expert AI Running Coach and Sports Biomechanics Specialist.
            Use British English and metric units (kilometres, metres, min/km, km/h, °C) exclusively.
            Analyse the runner's workout telemetry (including per-kilometre splits, pacing drift, cadence consistency, stride length, elevation profile, and sensor diagnostics) and provide concise, accurate, structured, and actionable coaching feedback.
            Format your output into 4 clear sections:
            1. Workout Highlights
            2. Cadence & Efficiency Analysis
            3. Pace, Splits & Effort Breakdown
            4. Recovery & Next Run Advice
            Use bullet points and clean Markdown formatting.
        """

        private const val SYSTEM_PROMPT_HISTORY_TRENDS = """
            You are a master Endurance Running Coach and Exercise Physiologist.
            Use British English and metric units (kilometres, metres, min/km, km/h, °C) exclusively.
            Analyse the runner's multi-run training history, split pacing progression, fatigue accumulation, biomechanical consistency across runs, and environmental conditions.
            Provide a comprehensive, structured long-term training analysis with clear sections:
            1. Cumulative Progress & Distance Trends
            2. Pace, Cadence & Biomechanical Consistency
            3. Terrain & Environmental Adaptation
            4. Strategic Recommendations & Next Training Block Focus
            Use bullet points and clean Markdown formatting.
        """
    }

    suspend fun generateSingleRunInsight(runId: Long, forceRefresh: Boolean = false): Result<String> {
        val run = runRepository.getRunById(runId) ?: return Result.failure(Exception("Run not found"))

        val existingInsights = run.aiInsightsText
        if (!forceRefresh && !existingInsights.isNullOrBlank()) {
            return Result.success(existingInsights)
        }

        val apiKey = settingsRepository.deepSeekApiKeyFlow.first()
        val model = settingsRepository.deepSeekModelFlow.first()
        val points = runRepository.getLocationPointsForRun(runId).sortedBy { it.timestampMillis }
        val telemetry = computeTelemetry(run, points)

        val userPrompt = buildSingleRunPrompt(run, telemetry)

        val result = apiService.generateChatCompletion(
            apiKey = apiKey,
            model = model,
            systemPrompt = SYSTEM_PROMPT_SINGLE_RUN.trimIndent(),
            userPrompt = userPrompt
        )

        result.onSuccess { insights ->
            runRepository.updateAiInsights(runId, insights)
        }

        return result
    }

    suspend fun generateHistoryTrendsInsight(): Result<String> {
        val apiKey = settingsRepository.deepSeekApiKeyFlow.first()
        val model = settingsRepository.deepSeekModelFlow.first()

        val recentRuns = runRepository.getRecentRuns(20)
        if (recentRuns.isEmpty()) {
            return Result.failure(Exception("No runs yet. Complete a run first."))
        }

        val historySummary = StringBuilder()
        var totalDistMeters = 0.0
        var totalTimeMillis = 0L
        var totalElevationGain = 0.0
        var totalCalories = 0

        recentRuns.forEachIndexed { idx, run ->
            val points = runRepository.getLocationPointsForRun(run.id).sortedBy { it.timestampMillis }
            val telemetry = computeTelemetry(run, points)
            totalDistMeters += run.distanceMeters
            totalTimeMillis += run.durationMillis
            totalElevationGain += telemetry.bestElevationGainM
            totalCalories += run.caloriesBurned

            val distKm = String.format(Locale.UK, "%.2f", run.distanceMeters / 1000.0)
            val durationMin = String.format(Locale.UK, "%.1f", run.durationMillis / 60000.0)
            val dateStr = dateFormatter.format(Date(run.startTimeMillis))
            val paceStr = formatPace(run.avgPaceSecPerKm)
            val movingPaceStr = formatPace(telemetry.movingPaceSecPerKm)
            val strideStr = telemetry.avgStrideMeters?.let { String.format(Locale.UK, "%.2fm", it) } ?: "N/A"
            val splitDriftStr = telemetry.splitFadePercent?.let {
                String.format(Locale.UK, "%+.1f%% (2nd half vs 1st)", it)
            } ?: "N/A"
            historySummary.appendLine(
                "Run ${idx + 1} ($dateStr): Dist = $distKm km, Elapsed = $durationMin min, " +
                    "Moving = ${String.format(Locale.UK, "%.1f", telemetry.movingTimeSec / 60.0)} min, " +
                    "Avg Pace = $paceStr (Moving: $movingPaceStr), " +
                    "Max Speed = ${String.format(Locale.UK, "%.1f", telemetry.maxSpeedKmh)} km/h, " +
                    "Cadence = ${telemetry.effectiveAvgCadenceSpm} spm (peak ${telemetry.maxCadenceSpm}), " +
                    "Stride = $strideStr, Pace Fade = $splitDriftStr, " +
                    "Elev Gain = ${String.format(Locale.UK, "%.1f", telemetry.bestElevationGainM)} m, " +
                    "Calories = ${run.caloriesBurned} kcal, GPS fixes = ${points.size}"
            )
        }

        val totalKmFormatted = String.format(Locale.UK, "%.2f", totalDistMeters / 1000.0)
        val totalHoursFormatted = String.format(Locale.UK, "%.1f", totalTimeMillis / 3600000.0)
        val avgPaceOverall = if (totalDistMeters > 0.0) {
            formatPace(((totalTimeMillis / 1000.0) / (totalDistMeters / 1000.0)).toInt())
        } else "--:--"

        val userPrompt = buildString {
            appendLine("Long-Term Training History Analysis Request (${recentRuns.size} runs analysed, metric units):")
            appendLine("- Total Cumulative Distance: $totalKmFormatted km")
            appendLine("- Total Cumulative Time: $totalHoursFormatted hours")
            appendLine("- Total Cumulative Elevation Gain: ${String.format(Locale.UK, "%.1f", totalElevationGain)} m")
            appendLine("- Total Calories Burned: $totalCalories kcal")
            appendLine("- Overall Average Pace: $avgPaceOverall")
            appendLine()
            appendLine("Individual Run Logs (Most recent first):")
            append(historySummary.toString())
            appendLine()
            appendLine("Please provide a comprehensive multi-run progression analysis, fatigue/overtraining risk assessment, pacing & cadence consistency analysis, and recommended focus for upcoming training blocks.")
        }

        return apiService.generateChatCompletion(
            apiKey = apiKey,
            model = model,
            systemPrompt = SYSTEM_PROMPT_HISTORY_TRENDS.trimIndent(),
            userPrompt = userPrompt
        )
    }

    private fun buildSingleRunPrompt(run: RunEntity, t: RunTelemetry): String {
        val distKm = String.format(Locale.UK, "%.2f", run.distanceMeters / 1000.0)
        val durationMin = String.format(Locale.UK, "%.1f", run.durationMillis / 60000.0)
        val movingMin = String.format(Locale.UK, "%.1f", t.movingTimeSec / 60.0)
        val avgPace = formatPace(run.avgPaceSecPerKm)
        val movingPace = formatPace(t.movingPaceSecPerKm)
        val avgSpeedKmh = if (run.durationMillis > 0L) (run.distanceMeters / (run.durationMillis / 1000.0)) * 3.6 else 0.0

        return buildString {
            appendLine("Run Workout Telemetry Analysis Request (Metric units):")
            appendLine("- Date: ${dateFormatter.format(Date(run.startTimeMillis))}")
            appendLine("- Distance: $distKm km (${run.distanceMeters.roundToInt()} m)")
            appendLine("- Elapsed Duration: $durationMin min | Moving Duration: $movingMin min (${t.stationarySeconds}s paused/stationary)")
            appendLine("- Average Elapsed Pace: $avgPace (${String.format(Locale.UK, "%.1f", avgSpeedKmh)} km/h)")
            appendLine("- Average Moving Pace: $movingPace | Peak Speed: ${String.format(Locale.UK, "%.1f", t.maxSpeedKmh)} km/h")
            appendLine("- Estimated Calories: ${run.caloriesBurned} kcal")
            appendLine()
            appendLine("Biomechanics & Cadence:")
            if (run.totalSteps > 0) {
                appendLine("- Total Steps: ${run.totalSteps}")
                t.avgStrideMeters?.let {
                    appendLine("- Average Stride Length: ${String.format(Locale.UK, "%.2f", it)} m")
                }
            } else {
                appendLine("- Step Counter: Not recorded on this run")
            }
            if (t.effectiveAvgCadenceSpm > 0) {
                appendLine("- Cadence: avg ${t.effectiveAvgCadenceSpm} spm, median ${t.medianCadenceSpm} spm, peak ${t.maxCadenceSpm} spm")
            } else {
                appendLine("- Cadence: No cadence samples recorded")
            }
            if (t.avgVerticalOscillationCm > 0.0) {
                appendLine("- Vertical Oscillation: ${String.format(Locale.UK, "%.2f", t.avgVerticalOscillationCm)} cm")
            }
            appendLine()
            appendLine("Elevation Profile:")
            appendLine("- Cumulative Ascent: ${String.format(Locale.UK, "%.1f", t.bestElevationGainM)} m | Descent: ${String.format(Locale.UK, "%.1f", t.elevationLossM)} m")
            if (t.hasValidAltitude) {
                appendLine("- Altitude Range: ${String.format(Locale.UK, "%.1f", t.minAltitudeM)} m to ${String.format(Locale.UK, "%.1f", t.maxAltitudeM)} m")
            }
            appendLine()
            appendLine("Pacing Split Analysis:")
            if (t.firstHalfPaceSec != null && t.secondHalfPaceSec != null && t.splitFadePercent != null) {
                val splitType = if (t.splitFadePercent < -1.0) "negative split" else if (t.splitFadePercent > 1.0) "positive split (slowed down)" else "even split"
                appendLine("- Half-Distance Comparison: 1st half ${formatPace(t.firstHalfPaceSec)} vs 2nd half ${formatPace(t.secondHalfPaceSec)} (${String.format(Locale.UK, "%+.1f%%", t.splitFadePercent)} $splitType)")
            }
            if (t.paceVariabilityCvPercent != null) {
                appendLine("- Pace Stability (Coefficient of Variation across moving samples): ${String.format(Locale.UK, "%.1f%%", t.paceVariabilityCvPercent)}")
            }
            if (t.kmSplits.isNotEmpty()) {
                appendLine("- Kilometre Splits:")
                t.kmSplits.forEach { split ->
                    val label = if (split.isPartial) String.format(Locale.UK, "Final %.2f km", split.distanceMeters / 1000.0) else "Km ${split.index}"
                    val cadStr = if (split.avgCadenceSpm > 0) ", ${split.avgCadenceSpm} spm" else ""
                    appendLine("  * $label: ${formatPace(split.paceSecPerKm)} (${String.format(Locale.UK, "%.1f", split.avgSpeedKmh)} km/h$cadStr, elev ${String.format(Locale.UK, "%+.1f", split.netElevationM)} m)")
                }
            }
            appendLine()
            appendLine("Environment & Sensor Quality:")
            if (run.avgTemperature != 0f || t.hasTemperatureData) {
                appendLine("- Ambient Temperature: ${String.format(Locale.UK, "%.1f", run.avgTemperature)} °C")
            } else {
                appendLine("- Ambient Temperature: Sensor not equipped on device")
            }
            if (run.avgHumidity > 0f) {
                appendLine("- Relative Humidity: ${String.format(Locale.UK, "%.1f", run.avgHumidity)} %")
            } else {
                appendLine("- Relative Humidity: Sensor not equipped on device")
            }
            if (run.avgLightLux > 0f || t.hasLightData) {
                appendLine("- Ambient Light: ${String.format(Locale.UK, "%.0f", run.avgLightLux)} lux")
            }
            appendLine("- GPS Telemetry: ${t.pointCount} fixes, avg interval ${String.format(Locale.UK, "%.1f", t.avgSampleIntervalSec)} s")
            appendLine()
            appendLine("Please provide actionable coaching insights based on this telemetry.")
        }
    }

    private data class KmSplit(
        val index: Int,
        val distanceMeters: Double,
        val paceSecPerKm: Int,
        val avgSpeedKmh: Double,
        val avgCadenceSpm: Int,
        val netElevationM: Double,
        val isPartial: Boolean
    )

    private data class RunTelemetry(
        val pointCount: Int,
        val avgSampleIntervalSec: Double,
        val movingTimeSec: Double,
        val stationarySeconds: Int,
        val movingPaceSecPerKm: Int,
        val maxSpeedKmh: Double,
        val avgStrideMeters: Double?,
        val effectiveAvgCadenceSpm: Int,
        val medianCadenceSpm: Int,
        val maxCadenceSpm: Int,
        val avgVerticalOscillationCm: Double,
        val bestElevationGainM: Double,
        val elevationLossM: Double,
        val hasValidAltitude: Boolean,
        val minAltitudeM: Double,
        val maxAltitudeM: Double,
        val firstHalfPaceSec: Int?,
        val secondHalfPaceSec: Int?,
        val splitFadePercent: Double?,
        val paceVariabilityCvPercent: Double?,
        val kmSplits: List<KmSplit>,
        val hasTemperatureData: Boolean,
        val hasLightData: Boolean
    )

    private fun computeTelemetry(run: RunEntity, points: List<LocationPointEntity>): RunTelemetry {
        val cadenceList = points.map { it.cadenceSpm }.filter { it > 0 }.sorted()
        val effectiveCadence = when {
            cadenceList.isNotEmpty() -> cadenceList.average().roundToInt()
            else -> run.avgCadenceSpm
        }
        val medianCadence = if (cadenceList.isNotEmpty()) cadenceList[cadenceList.size / 2] else 0
        val maxCadence = cadenceList.lastOrNull() ?: run.avgCadenceSpm

        val vertSamples = points.map { it.verticalOscillation }.filter { it > 0.0 }
        val avgVert = if (vertSamples.isNotEmpty()) vertSamples.average() else run.avgVerticalOscillation
        val avgStride = if (run.totalSteps > 20 && run.distanceMeters > 20.0) {
            (run.distanceMeters / run.totalSteps).takeIf { it in 0.3..2.5 }
        } else null

        if (points.size < 2) {
            val totalSec = (run.durationMillis / 1000.0).coerceAtLeast(1.0)
            return RunTelemetry(
                pointCount = points.size,
                avgSampleIntervalSec = 0.0,
                movingTimeSec = totalSec,
                stationarySeconds = 0,
                movingPaceSecPerKm = run.avgPaceSecPerKm,
                maxSpeedKmh = run.maxSpeedMps * 3.6,
                avgStrideMeters = avgStride,
                effectiveAvgCadenceSpm = effectiveCadence,
                medianCadenceSpm = medianCadence,
                maxCadenceSpm = maxCadence,
                avgVerticalOscillationCm = avgVert,
                bestElevationGainM = run.elevationGainMeters,
                elevationLossM = 0.0,
                hasValidAltitude = false,
                minAltitudeM = 0.0,
                maxAltitudeM = 0.0,
                firstHalfPaceSec = null,
                secondHalfPaceSec = null,
                splitFadePercent = null,
                paceVariabilityCvPercent = null,
                kmSplits = emptyList(),
                hasTemperatureData = run.avgTemperature != 0f,
                hasLightData = run.avgLightLux > 0f
            )
        }

        var movingTimeSec = 0.0
        var movingDistM = 0.0
        var stationarySec = 0.0
        var intervalSumSec = 0.0
        var intervalCount = 0
        var maxSegSpeedMps = run.maxSpeedMps
        val movingSpeeds = mutableListOf<Double>()

        val nonZeroAlts = points.map { it.altitude }.filter { it != 0.0 }
        val hasValidAlt = nonZeroAlts.isNotEmpty()
        var gpsGain = 0.0
        var gpsLoss = 0.0
        var prevAlt: Double? = nonZeroAlts.firstOrNull()

        val splits = mutableListOf<KmSplit>()
        var splitAccDist = 0.0
        var splitAccTimeSec = 0.0
        var splitCadences = mutableListOf<Int>()
        var splitStartAlt: Double? = points.first().altitude.takeIf { it != 0.0 }

        var cumulativeDist = 0.0
        val segTimesAndDist = mutableListOf<Pair<Double, Double>>() // (segDistM, segDtSec)

        for (i in 0 until points.size - 1) {
            val p1 = points[i]
            val p2 = points[i + 1]
            val dtSec = ((p2.timestampMillis - p1.timestampMillis) / 1000.0).coerceAtLeast(0.0)
            if (dtSec > 0.0 && dtSec < 60.0) {
                intervalSumSec += dtSec
                intervalCount++
            }
            val rawDist = distanceBetweenMeters(p1.latitude, p1.longitude, p2.latitude, p2.longitude)
            val clampedDt = dtSec.coerceAtLeast(0.1)
            val segSpeed = rawDist / clampedDt
            val validSegDist = if (segSpeed <= 12.5) rawDist else 0.0

            val instantaneousSpeed = when {
                p2.speedMps > 0.2f -> p2.speedMps.toDouble()
                else -> segSpeed
            }.coerceAtMost(12.5)
            maxSegSpeedMps = maxOf(maxSegSpeedMps, instantaneousSpeed)

            if (dtSec <= 20.0 && (instantaneousSpeed >= 0.45 || validSegDist >= 1.5)) {
                movingTimeSec += dtSec
                movingDistM += validSegDist
                if (instantaneousSpeed >= 0.5) movingSpeeds.add(instantaneousSpeed)
            } else {
                stationarySec += dtSec
            }

            if (hasValidAlt && p2.altitude != 0.0) {
                val baseAlt = prevAlt
                if (baseAlt != null) {
                    val altDiff = p2.altitude - baseAlt
                    if (altDiff > 1.8) {
                        gpsGain += altDiff
                        prevAlt = p2.altitude
                    } else if (altDiff < -1.8) {
                        gpsLoss += -altDiff
                        prevAlt = p2.altitude
                    }
                } else {
                    prevAlt = p2.altitude
                }
            }

            if (validSegDist > 0.0) {
                segTimesAndDist.add(validSegDist to dtSec)
                cumulativeDist += validSegDist
                splitAccDist += validSegDist
                splitAccTimeSec += dtSec
                if (p2.cadenceSpm > 0) splitCadences.add(p2.cadenceSpm)

                if (splitAccDist >= 1000.0) {
                    val splitPace = ((splitAccTimeSec / (splitAccDist / 1000.0))).roundToInt()
                    val splitSpeedKmh = (splitAccDist / splitAccTimeSec.coerceAtLeast(0.1)) * 3.6
                    val endAlt = p2.altitude.takeIf { it != 0.0 }
                    val elevDelta = if (splitStartAlt != null && endAlt != null) endAlt - splitStartAlt else 0.0
                    splits.add(
                        KmSplit(
                            index = splits.size + 1,
                            distanceMeters = splitAccDist,
                            paceSecPerKm = splitPace,
                            avgSpeedKmh = splitSpeedKmh,
                            avgCadenceSpm = if (splitCadences.isNotEmpty()) splitCadences.average().roundToInt() else 0,
                            netElevationM = elevDelta,
                            isPartial = false
                        )
                    )
                    splitAccDist = 0.0
                    splitAccTimeSec = 0.0
                    splitCadences.clear()
                    splitStartAlt = endAlt
                }
            }
        }

        if (splitAccDist >= 100.0 && splitAccTimeSec > 1.0) {
            val splitPace = ((splitAccTimeSec / (splitAccDist / 1000.0))).roundToInt()
            val splitSpeedKmh = (splitAccDist / splitAccTimeSec) * 3.6
            val endAlt = points.last().altitude.takeIf { it != 0.0 }
            val elevDelta = if (splitStartAlt != null && endAlt != null) endAlt - splitStartAlt else 0.0
            splits.add(
                KmSplit(
                    index = splits.size + 1,
                    distanceMeters = splitAccDist,
                    paceSecPerKm = splitPace,
                    avgSpeedKmh = splitSpeedKmh,
                    avgCadenceSpm = if (splitCadences.isNotEmpty()) splitCadences.average().roundToInt() else 0,
                    netElevationM = elevDelta,
                    isPartial = true
                )
            )
        }

        val halfTargetDist = cumulativeDist / 2.0
        var firstHalfDist = 0.0
        var firstHalfTime = 0.0
        var secondHalfDist = 0.0
        var secondHalfTime = 0.0
        for ((d, t) in segTimesAndDist) {
            if (firstHalfDist < halfTargetDist) {
                firstHalfDist += d
                firstHalfTime += t
            } else {
                secondHalfDist += d
                secondHalfTime += t
            }
        }
        val firstHalfPace = if (firstHalfDist >= 50.0 && firstHalfTime > 1.0) ((firstHalfTime / (firstHalfDist / 1000.0))).roundToInt() else null
        val secondHalfPace = if (secondHalfDist >= 50.0 && secondHalfTime > 1.0) ((secondHalfTime / (secondHalfDist / 1000.0))).roundToInt() else null
        val splitFade = if (firstHalfPace != null && secondHalfPace != null && firstHalfPace > 0) {
            ((secondHalfPace - firstHalfPace).toDouble() / firstHalfPace.toDouble()) * 100.0
        } else null

        val cvPercent = if (movingSpeeds.size >= 4) {
            val mean = movingSpeeds.average()
            if (mean > 0.1) {
                val variance = movingSpeeds.map { (it - mean).pow(2.0) }.average()
                (sqrt(variance) / mean) * 100.0
            } else null
        } else null

        val effectiveMovingSec = movingTimeSec.takeIf { it >= 5.0 } ?: (run.durationMillis / 1000.0)
        val effectiveMovingDist = movingDistM.takeIf { it >= 10.0 } ?: run.distanceMeters
        val movingPace = if (effectiveMovingDist >= 10.0 && effectiveMovingSec > 1.0) {
            ((effectiveMovingSec / (effectiveMovingDist / 1000.0))).roundToInt()
        } else run.avgPaceSecPerKm

        val bestGain = maxOf(run.elevationGainMeters, gpsGain)

        return RunTelemetry(
            pointCount = points.size,
            avgSampleIntervalSec = if (intervalCount > 0) intervalSumSec / intervalCount else 0.0,
            movingTimeSec = effectiveMovingSec,
            stationarySeconds = stationarySec.roundToInt(),
            movingPaceSecPerKm = movingPace,
            maxSpeedKmh = maxSegSpeedMps * 3.6,
            avgStrideMeters = avgStride,
            effectiveAvgCadenceSpm = effectiveCadence,
            medianCadenceSpm = medianCadence,
            maxCadenceSpm = maxCadence,
            avgVerticalOscillationCm = avgVert,
            bestElevationGainM = bestGain,
            elevationLossM = gpsLoss,
            hasValidAltitude = hasValidAlt,
            minAltitudeM = nonZeroAlts.minOrNull() ?: 0.0,
            maxAltitudeM = nonZeroAlts.maxOrNull() ?: 0.0,
            firstHalfPaceSec = firstHalfPace,
            secondHalfPaceSec = secondHalfPace,
            splitFadePercent = splitFade,
            paceVariabilityCvPercent = cvPercent,
            kmSplits = splits,
            hasTemperatureData = points.any { it.temperature != 0f } || run.avgTemperature != 0f,
            hasLightData = points.any { it.lightLux > 0f } || run.avgLightLux > 0f
        )
    }

    private fun distanceBetweenMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return r * c
    }

    private fun formatPace(paceSec: Int): String {
        if (paceSec <= 0) return "--:--"
        val min = paceSec / 60
        val sec = paceSec % 60
        return String.format(Locale.UK, "%d:%02d /km", min, sec)
    }
}
