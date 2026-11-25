package com.eli.che1.shared

import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.abs

@Serializable
data class ParkingSpot(
    val id: String = "active",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val hasValidCoordinates: Boolean = true,
    val accuracyMeters: Float? = null,
    val floorOrZone: String = "",
    val note: String = "",
    val photoPath: String? = null,
    val savedAtEpochMs: Long
) {
    fun elapsedMillis(nowEpochMs: Long = System.currentTimeMillis()): Long =
        (nowEpochMs - savedAtEpochMs).coerceAtLeast(0L)

    fun formatElapsed(nowEpochMs: Long = System.currentTimeMillis()): String =
        CarSuiteFormatters.formatElapsedDuration(elapsedMillis(nowEpochMs))
}

@Serializable
data class ObdSnapshot(
    val rpm: Int? = null,
    val speedKmh: Int? = null,
    val coolantTempC: Int? = null,
    val batteryVoltage: Double? = null,
    val deviceName: String = "",
    val isSimulated: Boolean = false,
    val updatedAtEpochMs: Long = 0L
)

@Serializable
enum class DtcCategory(val label: String) {
    POWERTRAIN("Powertrain"),
    CHASSIS("Chassis"),
    BODY("Body"),
    NETWORK("Network")
}

@Serializable
data class DtcCode(
    val code: String,
    val category: DtcCategory,
    val description: String = ""
)

@Serializable
data class TripRecord(
    val id: String,
    val title: String = "",
    val distanceKm: Double,
    val startOdometerKm: Double? = null,
    val endOdometerKm: Double? = null,
    val durationMinutes: Int = 0,
    val notes: String = "",
    val timestampEpochMs: Long
)

@Serializable
enum class EnergyEntryType(val label: String, val unit: String) {
    EV_CHARGE("EV Charge", "kWh"),
    FUEL("Fuel", "L")
}

@Serializable
data class EnergyLogEntry(
    val id: String,
    val type: EnergyEntryType,
    val amount: Double,
    val cost: Double,
    val odometerKm: Double? = null,
    val stationOrNote: String = "",
    val timestampEpochMs: Long
)

@Serializable
data class MaintenanceReminder(
    val id: String,
    val title: String,
    val intervalKm: Int? = null,
    val intervalDays: Int? = null,
    val lastServiceOdometerKm: Double? = null,
    val lastServiceEpochMs: Long? = null,
    val dueOdometerKm: Double? = null,
    val dueEpochMs: Long? = null,
    val completed: Boolean = false,
    val notes: String = ""
) {
    fun isDue(currentOdometerKm: Double?, nowEpochMs: Long = System.currentTimeMillis()): Boolean {
        if (completed) return false
        val byOdometer = dueOdometerKm != null && currentOdometerKm != null && currentOdometerKm >= dueOdometerKm
        val byDate = dueEpochMs != null && nowEpochMs >= dueEpochMs
        return byOdometer || byDate
    }
}

@Serializable
data class CarSuiteState(
    val version: Int = 1,
    val revision: Long = 0L,
    val parkingSpot: ParkingSpot? = null,
    val lastObdSnapshot: ObdSnapshot? = null,
    val dtcCodes: List<DtcCode> = emptyList(),
    val trips: List<TripRecord> = emptyList(),
    val energyLogs: List<EnergyLogEntry> = emptyList(),
    val maintenanceReminders: List<MaintenanceReminder> = emptyList()
)

data class CarSuiteSummary(
    val tripCount: Int,
    val totalDistanceKm: Double,
    val totalDurationMinutes: Int,
    val totalEvKwh: Double,
    val totalFuelLiters: Double,
    val totalCost: Double,
    val kwhPer100Km: Double?,
    val litersPer100Km: Double?,
    val costPerKm: Double?,
    val dueRemindersCount: Int,
    val latestOdometerKm: Double?
)

object CarSuiteAnalytics {
    fun inferLatestOdometerKm(state: CarSuiteState): Double? {
        val candidates = buildList {
            state.trips.forEach { trip ->
                trip.endOdometerKm?.let(::add)
                trip.startOdometerKm?.let(::add)
            }
            state.energyLogs.forEach { entry ->
                entry.odometerKm?.let(::add)
            }
        }
        return candidates.maxOrNull()
    }

    fun summarize(
        state: CarSuiteState,
        currentOdometerKm: Double? = inferLatestOdometerKm(state),
        nowEpochMs: Long = System.currentTimeMillis()
    ): CarSuiteSummary {
        val totalDistance = state.trips.sumOf { it.distanceKm.coerceAtLeast(0.0) }
        val totalDuration = state.trips.sumOf { it.durationMinutes.coerceAtLeast(0) }
        val evKwh = state.energyLogs
            .filter { it.type == EnergyEntryType.EV_CHARGE }
            .sumOf { it.amount.coerceAtLeast(0.0) }
        val fuelLiters = state.energyLogs
            .filter { it.type == EnergyEntryType.FUEL }
            .sumOf { it.amount.coerceAtLeast(0.0) }
        val totalCost = state.energyLogs.sumOf { it.cost.coerceAtLeast(0.0) }

        val kwhPer100Km = if (totalDistance > 0.0 && evKwh > 0.0) {
            (evKwh / totalDistance) * 100.0
        } else {
            null
        }
        val litersPer100Km = if (totalDistance > 0.0 && fuelLiters > 0.0) {
            (fuelLiters / totalDistance) * 100.0
        } else {
            null
        }
        val costPerKm = if (totalDistance > 0.0 && totalCost > 0.0) {
            totalCost / totalDistance
        } else {
            null
        }
        val dueRemindersCount = state.maintenanceReminders.count {
            it.isDue(currentOdometerKm = currentOdometerKm, nowEpochMs = nowEpochMs)
        }

        return CarSuiteSummary(
            tripCount = state.trips.size,
            totalDistanceKm = totalDistance,
            totalDurationMinutes = totalDuration,
            totalEvKwh = evKwh,
            totalFuelLiters = fuelLiters,
            totalCost = totalCost,
            kwhPer100Km = kwhPer100Km,
            litersPer100Km = litersPer100Km,
            costPerKm = costPerKm,
            dueRemindersCount = dueRemindersCount,
            latestOdometerKm = currentOdometerKm
        )
    }
}

object CarSuiteFormatters {
    fun formatElapsedDuration(elapsedMs: Long): String {
        val totalSeconds = (elapsedMs.coerceAtLeast(0L)) / 1000L
        val days = totalSeconds / 86_400L
        val hours = (totalSeconds % 86_400L) / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        return when {
            days > 0 -> String.format(Locale.US, "%dd %02dh %02dm", days, hours, minutes)
            hours > 0 -> String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
            else -> String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatDurationMinutes(minutes: Int): String {
        val safe = minutes.coerceAtLeast(0)
        val hrs = safe / 60
        val mins = safe % 60
        return if (hrs > 0) {
            String.format(Locale.US, "%dh %02dm", hrs, mins)
        } else {
            String.format(Locale.US, "%dm", mins)
        }
    }

    fun formatCoordinates(latitude: Double, longitude: Double): String {
        val latDir = if (latitude >= 0.0) "N" else "S"
        val lngDir = if (longitude >= 0.0) "E" else "W"
        return String.format(
            Locale.US,
            "%.5f°%s, %.5f°%s",
            abs(latitude),
            latDir,
            abs(longitude),
            lngDir
        )
    }
}
