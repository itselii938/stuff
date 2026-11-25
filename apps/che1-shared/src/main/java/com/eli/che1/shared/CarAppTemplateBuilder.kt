package com.eli.che1.shared

import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import java.util.Locale

/**
 * Stateless Car API Level 1-safe template builders.
 * Strictly obeys:
 * - No @RequiresCarApi(4..7) methods (`setHeader`, `Pane.setImage`, `Row.addAction`, `setEnabled`, `setFlags`).
 * - Max 2 `addText(...)` lines per `Row`.
 * - No `setOnClickListener` on `Row` inside `Pane` (`ROW_CONSTRAINTS_PANE`).
 * - Max 2 actions in `Pane`, max 1 titled action in `ActionStrip`.
 */
object CarAppTemplateBuilder {

    @Suppress("DEPRECATION")
    fun buildDashboardListTemplate(
        state: CarSuiteState,
        nowEpochMs: Long,
        onRefresh: () -> Unit,
        onOpenObd: () -> Unit,
        onOpenTrips: () -> Unit,
        onOpenParking: () -> Unit,
        onQuickSaveParking: () -> Unit,
        onNavigateToParkedCar: () -> Unit
    ): Template {
        val listBuilder = ItemList.Builder()

        // 1. Live Car / OBD Status & DTC Summary
        val snapshot = state.lastObdSnapshot
        val obdTitle = if (snapshot != null) {
            val parts = buildList {
                snapshot.rpm?.let { add("$it RPM") }
                snapshot.speedKmh?.let { add("$it km/h") }
                snapshot.coolantTempC?.let { add("${it}°C") }
                snapshot.batteryVoltage?.let { add(String.format(Locale.US, "%.1fV", it)) }
            }
            val prefix = if (snapshot.isSimulated) "OBD (Demo)" else "OBD-II"
            val summaryText = if (parts.isEmpty()) "Connected" else parts.joinToString(" • ")
            "$prefix: $summaryText"
        } else {
            "OBD-II: No live telemetry"
        }
        val dtcSummary = if (state.dtcCodes.isEmpty()) {
            "0 active DTC fault codes"
        } else {
            val codesPreview = state.dtcCodes.take(3).joinToString(", ") { it.code }
            "${state.dtcCodes.size} DTC(s): $codesPreview"
        }
        listBuilder.addItem(
            Row.Builder()
                .setTitle(obdTitle)
                .addText(dtcSummary)
                .setBrowsable(true)
                .setOnClickListener(onOpenObd)
                .build()
        )

        // 2. Trips & EV Energy Summary
        val summary = CarSuiteAnalytics.summarize(state, nowEpochMs = nowEpochMs)
        val tripsTitle = String.format(
            Locale.US,
            "Trips & EV • %d trips (%.1f km)",
            summary.tripCount,
            summary.totalDistanceKm
        )
        val tripsSubtitle = String.format(
            Locale.US,
            "%.1f kWh • %.1f L • $%.2f • %d due",
            summary.totalEvKwh,
            summary.totalFuelLiters,
            summary.totalCost,
            summary.dueRemindersCount
        )
        listBuilder.addItem(
            Row.Builder()
                .setTitle(tripsTitle)
                .addText(tripsSubtitle)
                .setBrowsable(true)
                .setOnClickListener(onOpenTrips)
                .build()
        )

        // 3. Saved Parking Spot + Elapsed Timer
        val spot = state.parkingSpot
        val parkingTitle = if (spot != null) {
            val zoneLabel = spot.floorOrZone.ifBlank { "Saved Spot" }
            "Parking: $zoneLabel (${spot.formatElapsed(nowEpochMs)})"
        } else {
            "Parking: No active spot"
        }
        val parkingSubtitle = if (spot != null) {
            if (spot.hasValidCoordinates) {
                CarSuiteFormatters.formatCoordinates(spot.latitude, spot.longitude)
            } else {
                spot.note.ifBlank { "Quick timestamped spot" }
            }
        } else {
            "Tap below to save current parking spot"
        }
        listBuilder.addItem(
            Row.Builder()
                .setTitle(parkingTitle)
                .addText(parkingSubtitle)
                .setBrowsable(true)
                .setOnClickListener(onOpenParking)
                .build()
        )

        // 4. Quick Action: Save Parking
        listBuilder.addItem(
            Row.Builder()
                .setTitle("Save Parking Spot")
                .addText("Marks current location or quick timestamped spot")
                .setOnClickListener(onQuickSaveParking)
                .build()
        )

        // 5. Quick Action: Navigate to Parked Car
        val navText = when {
            spot == null -> "Save a parking spot first"
            !spot.hasValidCoordinates -> "Saved spot has floor/note only (no GPS)"
            else -> CarSuiteFormatters.formatCoordinates(spot.latitude, spot.longitude)
        }
        listBuilder.addItem(
            Row.Builder()
                .setTitle("Navigate to Parked Car")
                .addText(navText)
                .setOnClickListener(onNavigateToParkedCar)
                .build()
        )

        val refreshAction = Action.Builder()
            .setTitle("Refresh")
            .setOnClickListener(onRefresh)
            .build()

        return ListTemplate.Builder()
            .setTitle("车 • Car Suite")
            .setHeaderAction(Action.APP_ICON)
            .setActionStrip(ActionStrip.Builder().addAction(refreshAction).build())
            .setSingleList(listBuilder.build())
            .build()
    }

    @Suppress("DEPRECATION")
    fun buildParkingPaneTemplate(
        spot: ParkingSpot?,
        nowEpochMs: Long,
        onNavigate: () -> Unit,
        onClearSpot: () -> Unit,
        onQuickSave: () -> Unit,
        onRefresh: () -> Unit
    ): Template {
        val paneBuilder = Pane.Builder()
        if (spot != null) {
            val zoneText = spot.floorOrZone.ifBlank { "Active Parking Spot" }
            paneBuilder.addRow(
                Row.Builder()
                    .setTitle("Elapsed: ${spot.formatElapsed(nowEpochMs)}")
                    .addText(zoneText)
                    .build()
            )
            val coordText = if (spot.hasValidCoordinates) {
                CarSuiteFormatters.formatCoordinates(spot.latitude, spot.longitude)
            } else {
                "No GPS coordinates saved"
            }
            val noteText = spot.note.ifBlank {
                if (spot.photoPath != null) "Photo attached on phone" else "Saved via Car Suite"
            }
            paneBuilder.addRow(
                Row.Builder()
                    .setTitle(coordText)
                    .addText(noteText)
                    .build()
            )
            if (spot.hasValidCoordinates) {
                paneBuilder.addAction(
                    Action.Builder()
                        .setTitle("Navigate")
                        .setOnClickListener(onNavigate)
                        .build()
                )
            }
            paneBuilder.addAction(
                Action.Builder()
                    .setTitle("Clear Spot")
                    .setOnClickListener(onClearSpot)
                    .build()
            )
        } else {
            paneBuilder.addRow(
                Row.Builder()
                    .setTitle("No Active Parking Spot")
                    .addText("Save a spot from Car Suite or Android Auto")
                    .build()
            )
            paneBuilder.addAction(
                Action.Builder()
                    .setTitle("Save Quick Spot")
                    .setOnClickListener(onQuickSave)
                    .build()
            )
        }

        val refreshAction = Action.Builder()
            .setTitle("Refresh")
            .setOnClickListener(onRefresh)
            .build()

        return PaneTemplate.Builder(paneBuilder.build())
            .setTitle("Parking Spot")
            .setHeaderAction(Action.BACK)
            .setActionStrip(ActionStrip.Builder().addAction(refreshAction).build())
            .build()
    }

    @Suppress("DEPRECATION")
    fun buildObdListTemplate(
        state: CarSuiteState,
        onRefresh: () -> Unit
    ): Template {
        val listBuilder = ItemList.Builder()
        val snapshot = state.lastObdSnapshot
        if (snapshot != null) {
            val modeLabel = if (snapshot.isSimulated) "DEMO / SIMULATED" else "Bluetooth ELM327"
            val deviceLabel = snapshot.deviceName.ifBlank { "OBD-II Adapter" }
            listBuilder.addItem(
                Row.Builder()
                    .setTitle("$deviceLabel ($modeLabel)")
                    .addText(
                        "RPM: ${snapshot.rpm?.toString() ?: "--"} • Speed: ${snapshot.speedKmh?.toString() ?: "--"} km/h"
                    )
                    .build()
            )
            listBuilder.addItem(
                Row.Builder()
                    .setTitle("Coolant: ${snapshot.coolantTempC?.let { "$it °C" } ?: "--"}")
                    .addText(
                        "Battery: ${snapshot.batteryVoltage?.let { String.format(Locale.US, "%.1f V", it) } ?: "--"}"
                    )
                    .build()
            )
        } else {
            listBuilder.addItem(
                Row.Builder()
                    .setTitle("No OBD-II Snapshot")
                    .addText("Connect an ELM327 adapter or Demo Mode on your phone")
                    .build()
            )
        }

        if (state.dtcCodes.isEmpty()) {
            listBuilder.addItem(
                Row.Builder()
                    .setTitle("Diagnostic Trouble Codes")
                    .addText("No active fault codes reported")
                    .build()
            )
        } else {
            state.dtcCodes.take(6).forEach { dtc ->
                listBuilder.addItem(
                    Row.Builder()
                        .setTitle("${dtc.code} (${dtc.category.label})")
                        .addText(dtc.description.ifBlank { "Diagnostic trouble code" })
                        .build()
                )
            }
        }

        val refreshAction = Action.Builder()
            .setTitle("Refresh")
            .setOnClickListener(onRefresh)
            .build()

        return ListTemplate.Builder()
            .setTitle("OBD-II Telemetry")
            .setHeaderAction(Action.BACK)
            .setActionStrip(ActionStrip.Builder().addAction(refreshAction).build())
            .setSingleList(listBuilder.build())
            .build()
    }

    @Suppress("DEPRECATION")
    fun buildTripsListTemplate(
        state: CarSuiteState,
        nowEpochMs: Long,
        onRefresh: () -> Unit
    ): Template {
        val summary = CarSuiteAnalytics.summarize(state, nowEpochMs = nowEpochMs)
        val listBuilder = ItemList.Builder()

        listBuilder.addItem(
            Row.Builder()
                .setTitle(
                    String.format(
                        Locale.US,
                        "Total: %d trips • %.1f km",
                        summary.tripCount,
                        summary.totalDistanceKm
                    )
                )
                .addText(
                    String.format(
                        Locale.US,
                        "EV %.1f kWh • Fuel %.1f L • $%.2f",
                        summary.totalEvKwh,
                        summary.totalFuelLiters,
                        summary.totalCost
                    )
                )
                .build()
        )

        val efficiencyText = buildList {
            summary.kwhPer100Km?.let { add(String.format(Locale.US, "%.1f kWh/100km", it)) }
            summary.litersPer100Km?.let { add(String.format(Locale.US, "%.1f L/100km", it)) }
            summary.costPerKm?.let { add(String.format(Locale.US, "$%.2f/km", it)) }
        }.ifEmpty { listOf("Log trips and charges on phone for efficiency") }.joinToString(" • ")

        listBuilder.addItem(
            Row.Builder()
                .setTitle("Efficiency & Reminders")
                .addText("$efficiencyText • ${summary.dueRemindersCount} due")
                .build()
        )

        state.trips.take(3).forEach { trip ->
            listBuilder.addItem(
                Row.Builder()
                    .setTitle(trip.title.ifBlank { "Trip" })
                    .addText(
                        String.format(
                            Locale.US,
                            "%.1f km • %s",
                            trip.distanceKm,
                            CarSuiteFormatters.formatDurationMinutes(trip.durationMinutes)
                        )
                    )
                    .build()
            )
        }

        val refreshAction = Action.Builder()
            .setTitle("Refresh")
            .setOnClickListener(onRefresh)
            .build()

        return ListTemplate.Builder()
            .setTitle("Trips & EV Summary")
            .setHeaderAction(Action.BACK)
            .setActionStrip(ActionStrip.Builder().addAction(refreshAction).build())
            .setSingleList(listBuilder.build())
            .build()
    }
}
