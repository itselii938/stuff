package com.eli.che1.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EvStation
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eli.che1.CarSuiteUiState
import com.eli.che1.shared.CarSuiteFormatters
import com.eli.che1.shared.EnergyEntryType
import com.eli.che1.shared.EnergyLogEntry
import com.eli.che1.shared.MaintenanceReminder
import com.eli.che1.shared.TripRecord
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffStateView
import com.yilai.stuff.core.StuffFloatingPillRow
import com.yilai.stuff.core.StuffGlassSegmentTab
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class TripsEvSubTab(val label: String) {
    TRIPS("Trips"),
    ENERGY("Charging & Fuel"),
    MAINTENANCE("Maintenance")
}

private val DATE_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.UK)

private fun formatTimestamp(epochMs: Long): String = runCatching {
    Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(DATE_FORMATTER)
}.getOrDefault("")

@Composable
fun TripsEvTab(
    uiState: CarSuiteUiState,
    onUpsertTrip: (
        existingId: String?,
        title: String,
        distanceKm: Double,
        durationMinutes: Int,
        startOdo: Double?,
        endOdo: Double?,
        notes: String
    ) -> Unit,
    onDeleteTrip: (String) -> Unit,
    onUpsertEnergyLog: (
        existingId: String?,
        type: EnergyEntryType,
        amount: Double,
        cost: Double,
        odo: Double?,
        note: String
    ) -> Unit,
    onDeleteEnergyLog: (String) -> Unit,
    onUpsertReminder: (
        existingId: String?,
        title: String,
        intervalKm: Int?,
        intervalDays: Int?,
        dueOdoKm: Double?,
        dueEpochMs: Long?,
        completed: Boolean,
        notes: String
    ) -> Unit,
    onToggleReminder: (String) -> Unit,
    onNextMaintenanceCycle: (String) -> Unit,
    onDeleteReminder: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var activeSubTab by rememberSaveable { mutableStateOf(TripsEvSubTab.TRIPS) }
    var editingTrip by remember { mutableStateOf<TripRecord?>(null) }
    var showTripDialog by remember { mutableStateOf(false) }

    var editingEnergy by remember { mutableStateOf<EnergyLogEntry?>(null) }
    var showEnergyDialog by remember { mutableStateOf(false) }

    var editingReminder by remember { mutableStateOf<MaintenanceReminder?>(null) }
    var showReminderDialog by remember { mutableStateOf(false) }

    var pendingDeleteTrip by remember { mutableStateOf<TripRecord?>(null) }
    var pendingDeleteEnergy by remember { mutableStateOf<EnergyLogEntry?>(null) }
    var pendingDeleteReminder by remember { mutableStateOf<MaintenanceReminder?>(null) }

    val summary = uiState.summary
    val state = uiState.persistedState

    pendingDeleteTrip?.let { trip ->
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { pendingDeleteTrip = null },
            title = "Delete trip?",
            message = "Remove \"${trip.title}\" from your trip log? This cannot be undone.",
            primaryLabel = "Delete",
            destructive = true,
            onPrimaryClick = {
                onDeleteTrip(trip.id)
                pendingDeleteTrip = null
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { pendingDeleteTrip = null },
        )
    }

    pendingDeleteEnergy?.let { entry ->
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { pendingDeleteEnergy = null },
            title = "Delete energy log?",
            message = String.format(
                Locale.US,
                "Remove %s (%.2f %s) from your history? This cannot be undone.",
                entry.type.label,
                entry.amount,
                entry.type.unit
            ),
            primaryLabel = "Delete",
            destructive = true,
            onPrimaryClick = {
                onDeleteEnergyLog(entry.id)
                pendingDeleteEnergy = null
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { pendingDeleteEnergy = null },
        )
    }

    pendingDeleteReminder?.let { reminder ->
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { pendingDeleteReminder = null },
            title = "Delete maintenance reminder?",
            message = "Remove \"${reminder.title}\"? This cannot be undone.",
            primaryLabel = "Delete",
            destructive = true,
            onPrimaryClick = {
                onDeleteReminder(reminder.id)
                pendingDeleteReminder = null
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { pendingDeleteReminder = null },
        )
    }

    if (showTripDialog) {
        TripEditorDialog(
            initial = editingTrip,
            onDismiss = { showTripDialog = false },
            onSave = { title, dist, dur, startOdo, endOdo, notes ->
                onUpsertTrip(editingTrip?.id, title, dist, dur, startOdo, endOdo, notes)
                showTripDialog = false
            }
        )
    }

    if (showEnergyDialog) {
        EnergyLogEditorDialog(
            initial = editingEnergy,
            onDismiss = { showEnergyDialog = false },
            onSave = { type, amount, cost, odo, note ->
                onUpsertEnergyLog(editingEnergy?.id, type, amount, cost, odo, note)
                showEnergyDialog = false
            }
        )
    }

    if (showReminderDialog) {
        MaintenanceEditorDialog(
            initial = editingReminder,
            onDismiss = { showReminderDialog = false },
            onSave = { title, intervalKm, intervalDays, dueOdo, dueDaysFromNow, notes ->
                val dueEpoch = dueDaysFromNow?.let { System.currentTimeMillis() + it * 86_400_000L }
                    ?: editingReminder?.dueEpochMs
                onUpsertReminder(
                    editingReminder?.id,
                    title,
                    intervalKm,
                    intervalDays,
                    dueOdo,
                    dueEpoch,
                    editingReminder?.completed ?: false,
                    notes
                )
                showReminderDialog = false
            }
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 148.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
            Button(
                onClick = {
                    when (activeSubTab) {
                        TripsEvSubTab.TRIPS -> {
                            editingTrip = null
                            showTripDialog = true
                        }
                        TripsEvSubTab.ENERGY -> {
                            editingEnergy = null
                            showEnergyDialog = true
                        }
                        TripsEvSubTab.MAINTENANCE -> {
                            editingReminder = null
                            showReminderDialog = true
                        }
                    }
                },
                modifier = Modifier.testTag(Che1TestTags.TRIPS_ADD_BTN)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text(
                    text = when (activeSubTab) {
                        TripsEvSubTab.TRIPS -> "Add Trip"
                        TripsEvSubTab.ENERGY -> "Add Log"
                        TripsEvSubTab.MAINTENANCE -> "Add Task"
                    },
                    maxLines = 1
                )
            }
            }
        }

        // Analytics Summary Card
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(Che1TestTags.TRIPS_SUMMARY_CARD),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val tripLabel = if (summary.tripCount == 1) "trip" else "trips"
                Text(
                    text = String.format(
                        Locale.US,
                        "%d %s • %.1f km • %s",
                        summary.tripCount,
                        tripLabel,
                        summary.totalDistanceKm,
                        CarSuiteFormatters.formatDurationMinutes(summary.totalDurationMinutes)
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = String.format(
                        Locale.US,
                        "EV: %.1f kWh • Fuel: %.1f L • Total Cost: $%.2f",
                        summary.totalEvKwh,
                        summary.totalFuelLiters,
                        summary.totalCost
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
                val efficiencyLine = buildList {
                    summary.kwhPer100Km?.let { add(String.format(Locale.US, "%.1f kWh/100km", it)) }
                    summary.litersPer100Km?.let { add(String.format(Locale.US, "%.1f L/100km", it)) }
                    summary.costPerKm?.let { add(String.format(Locale.US, "$%.2f/km", it)) }
                    add("${summary.dueRemindersCount} maintenance due")
                }.joinToString(" • ")
                Text(
                    text = efficiencyLine,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        when (activeSubTab) {
            TripsEvSubTab.TRIPS -> {
                if (state.trips.isEmpty()) {
                    EmptySectionCard(Icons.Rounded.DirectionsCar, "No trips yet.")
                } else {
                    state.trips.forEach { trip ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = trip.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "%.1f km • %s",
                                            trip.distanceKm,
                                            CarSuiteFormatters.formatDurationMinutes(trip.durationMinutes)
                                        ),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text(
                                        text = formatTimestamp(trip.timestampEpochMs) +
                                            if (trip.notes.isNotBlank()) " • ${trip.notes}" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = {
                                    editingTrip = trip
                                    showTripDialog = true
                                }) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit trip")
                                }
                                IconButton(onClick = { pendingDeleteTrip = trip }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete trip")
                                }
                            }
                        }
                    }
                }
            }

            TripsEvSubTab.ENERGY -> {
                if (state.energyLogs.isEmpty()) {
                    EmptySectionCard(Icons.Rounded.EvStation, "No charging or fuel logs yet.")
                } else {
                    state.energyLogs.forEach { entry ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (entry.type == EnergyEntryType.EV_CHARGE) {
                                        Icons.Rounded.EvStation
                                    } else {
                                        Icons.Rounded.LocalGasStation
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "%s • %.2f %s • $%.2f",
                                            entry.type.label,
                                            entry.amount,
                                            entry.type.unit,
                                            entry.cost
                                        ),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = formatTimestamp(entry.timestampEpochMs) +
                                            (entry.odometerKm?.let { odo -> String.format(Locale.US, " • %.0f km", odo) } ?: "") +
                                            if (entry.stationOrNote.isNotBlank()) " • ${entry.stationOrNote}" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = {
                                    editingEnergy = entry
                                    showEnergyDialog = true
                                }) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit energy log")
                                }
                                IconButton(onClick = { pendingDeleteEnergy = entry }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete energy log")
                                }
                            }
                        }
                    }
                }
            }

            TripsEvSubTab.MAINTENANCE -> {
                if (state.maintenanceReminders.isEmpty()) {
                    EmptySectionCard(Icons.Rounded.Build, "No maintenance reminders yet.")
                } else {
                    val now = System.currentTimeMillis()
                    state.maintenanceReminders.forEach { reminder ->
                        val isOverdue = reminder.isDue(summary.latestOdometerKm, now)
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(onClick = { onToggleReminder(reminder.id) }) {
                                        Icon(
                                            imageVector = if (reminder.completed) {
                                                Icons.Rounded.CheckCircle
                                            } else {
                                                Icons.Rounded.RadioButtonUnchecked
                                            },
                                            contentDescription = "Toggle completed",
                                            tint = if (reminder.completed) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = reminder.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            val badge = when {
                                                reminder.completed -> "Completed"
                                                isOverdue -> "Due"
                                                else -> "Scheduled"
                                            }
                                            Surface(
                                                shape = StuffRadii.smallShape,
                                                color = when {
                                                    reminder.completed -> MaterialTheme.colorScheme.surfaceContainerHigh
                                                    isOverdue -> MaterialTheme.colorScheme.errorContainer
                                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                                }
                                            ) {
                                                Text(
                                                    text = badge,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        val details = buildList {
                                            reminder.dueOdometerKm?.let {
                                                add(String.format(Locale.US, "Due @ %.0f km", it))
                                            }
                                            reminder.intervalKm?.let { add("Every $it km") }
                                            reminder.intervalDays?.let { add("Every $it days") }
                                        }.joinToString(" • ")
                                        if (details.isNotBlank()) {
                                            Text(
                                                text = details,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    if (reminder.intervalKm != null || reminder.intervalDays != null) {
                                        IconButton(onClick = { onNextMaintenanceCycle(reminder.id) }) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = "Next cycle")
                                        }
                                    }
                                    IconButton(onClick = {
                                        editingReminder = reminder
                                        showReminderDialog = true
                                    }) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "Edit reminder")
                                    }
                                    IconButton(onClick = { pendingDeleteReminder = reminder }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete reminder")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    StuffFloatingPillRow(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(bottom = 76.dp)
    ) {
        TripsEvSubTab.entries.forEach { tab ->
            val tag = when (tab) {
                TripsEvSubTab.TRIPS -> Che1TestTags.TRIPS_SUBTAB_TRIPS
                TripsEvSubTab.ENERGY -> Che1TestTags.TRIPS_SUBTAB_ENERGY
                TripsEvSubTab.MAINTENANCE -> Che1TestTags.TRIPS_SUBTAB_MAINTENANCE
            }
            StuffGlassSegmentTab(
                label = tab.label,
                selected = activeSubTab == tab,
                onClick = { activeSubTab = tab },
                modifier = Modifier.testTag(tag)
            )
        }
    }
    }
}

@Composable
private fun EmptySectionCard(glyph: androidx.compose.ui.graphics.vector.ImageVector, message: String) {
    StuffStateView(
        state = StuffScreenState.Empty(glyph = glyph, message = message),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun TripEditorDialog(
    initial: TripRecord?,
    onDismiss: () -> Unit,
    onSave: (String, Double, Int, Double?, Double?, String) -> Unit
) {
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var distanceText by remember { mutableStateOf(initial?.distanceKm?.toString().orEmpty()) }
    var durationText by remember { mutableStateOf(initial?.durationMinutes?.toString().orEmpty()) }
    var startOdoText by remember { mutableStateOf(initial?.startOdometerKm?.toString().orEmpty()) }
    var endOdoText by remember { mutableStateOf(initial?.endOdometerKm?.toString().orEmpty()) }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }

    com.yilai.stuff.core.StuffPopup(
        onDismissRequest = onDismiss,
        title = if (initial == null) "Add Trip" else "Edit Trip",
        primaryLabel = "Save",
        onPrimaryClick = {
            val dist = distanceText.trim().toDoubleOrNull()
            if (dist == null || !dist.isFinite() || dist <= 0.0) {
                error = "Enter a valid distance > 0"
                return@StuffPopup
            }
            val trimmedDur = durationText.trim()
            val dur = if (trimmedDur.isEmpty()) 0 else trimmedDur.toIntOrNull()
            if (dur == null || dur < 0) {
                error = "Enter a valid duration >= 0"
                return@StuffPopup
            }
            val trimmedStartOdo = startOdoText.trim()
            val startOdo = if (trimmedStartOdo.isEmpty()) null else trimmedStartOdo.toDoubleOrNull()
            if (trimmedStartOdo.isNotEmpty() && (startOdo == null || !startOdo.isFinite() || startOdo < 0.0)) {
                error = "Enter a valid start odometer >= 0"
                return@StuffPopup
            }
            val trimmedEndOdo = endOdoText.trim()
            val endOdo = if (trimmedEndOdo.isEmpty()) null else trimmedEndOdo.toDoubleOrNull()
            if (trimmedEndOdo.isNotEmpty() && (endOdo == null || !endOdo.isFinite() || endOdo < 0.0)) {
                error = "Enter a valid end odometer >= 0"
                return@StuffPopup
            }
            if (startOdo != null && endOdo != null && endOdo < startOdo) {
                error = "End odometer must be >= start odometer"
                return@StuffPopup
            }
            onSave(
                title,
                dist,
                dur,
                startOdo,
                endOdo,
                notes
            )
        },
        secondaryLabel = "Cancel",
        onSecondaryClick = onDismiss,
    ) {
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("Trip Title") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = distanceText,
                onValueChange = { distanceText = it },
                label = { Text("Distance (km)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = durationText,
                onValueChange = { durationText = it },
                label = { Text("Duration (min)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = startOdoText,
                onValueChange = { startOdoText = it },
                label = { Text("Start Odo") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = endOdoText,
                onValueChange = { endOdoText = it },
                label = { Text("End Odo") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            label = { Text("Notes") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun EnergyLogEditorDialog(
    initial: EnergyLogEntry?,
    onDismiss: () -> Unit,
    onSave: (EnergyEntryType, Double, Double, Double?, String) -> Unit
) {
    var type by remember { mutableStateOf(initial?.type ?: EnergyEntryType.EV_CHARGE) }
    var amountText by remember { mutableStateOf(initial?.amount?.toString().orEmpty()) }
    var costText by remember { mutableStateOf(initial?.cost?.toString().orEmpty()) }
    var odoText by remember { mutableStateOf(initial?.odometerKm?.toString().orEmpty()) }
    var note by remember { mutableStateOf(initial?.stationOrNote.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }

    com.yilai.stuff.core.StuffPopup(
        onDismissRequest = onDismiss,
        title = if (initial == null) "Add Charging / Fuel Log" else "Edit Energy Log",
        primaryLabel = "Save",
        onPrimaryClick = {
            val amt = amountText.trim().toDoubleOrNull()
            if (amt == null || !amt.isFinite() || amt <= 0.0) {
                error = "Enter a valid amount > 0"
                return@StuffPopup
            }
            val trimmedCost = costText.trim()
            val cost = if (trimmedCost.isEmpty()) 0.0 else trimmedCost.toDoubleOrNull()
            if (cost == null || !cost.isFinite() || cost < 0.0) {
                error = "Enter a valid cost >= 0"
                return@StuffPopup
            }
            val trimmedOdo = odoText.trim()
            val odo = if (trimmedOdo.isEmpty()) null else trimmedOdo.toDoubleOrNull()
            if (trimmedOdo.isNotEmpty() && (odo == null || !odo.isFinite() || odo < 0.0)) {
                error = "Enter a valid odometer >= 0"
                return@StuffPopup
            }
            onSave(type, amt, cost, odo, note)
        },
        secondaryLabel = "Cancel",
        onSecondaryClick = onDismiss,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EnergyEntryType.entries.forEach { option ->
                FilterChip(
                    selected = type == option,
                    onClick = { type = option },
                    label = { Text(option.label) }
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = amountText,
                onValueChange = { amountText = it },
                label = { Text("Amount (${type.unit})") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = costText,
                onValueChange = { costText = it },
                label = { Text("Cost ($)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        OutlinedTextField(
            value = odoText,
            onValueChange = { odoText = it },
            label = { Text("Odometer (km, optional)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text("Station / Note") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun MaintenanceEditorDialog(
    initial: MaintenanceReminder?,
    onDismiss: () -> Unit,
    onSave: (String, Int?, Int?, Double?, Int?, String) -> Unit
) {
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var intervalKmText by remember { mutableStateOf(initial?.intervalKm?.toString().orEmpty()) }
    var intervalDaysText by remember { mutableStateOf(initial?.intervalDays?.toString().orEmpty()) }
    var dueOdoText by remember { mutableStateOf(initial?.dueOdometerKm?.toString().orEmpty()) }
    var dueInDaysText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }

    com.yilai.stuff.core.StuffPopup(
        onDismissRequest = onDismiss,
        title = if (initial == null) "Add Maintenance Task" else "Edit Maintenance Task",
        primaryLabel = "Save",
        onPrimaryClick = {
            if (title.trim().isBlank()) {
                error = "Title is required"
                return@StuffPopup
            }
            val trimmedIntervalKm = intervalKmText.trim()
            val intervalKm = if (trimmedIntervalKm.isEmpty()) null else trimmedIntervalKm.toIntOrNull()
            if (trimmedIntervalKm.isNotEmpty() && (intervalKm == null || intervalKm <= 0)) {
                error = "Enter a valid interval km > 0"
                return@StuffPopup
            }
            val trimmedIntervalDays = intervalDaysText.trim()
            val intervalDays = if (trimmedIntervalDays.isEmpty()) null else trimmedIntervalDays.toIntOrNull()
            if (trimmedIntervalDays.isNotEmpty() && (intervalDays == null || intervalDays <= 0)) {
                error = "Enter a valid interval days > 0"
                return@StuffPopup
            }
            val trimmedDueOdo = dueOdoText.trim()
            val dueOdo = if (trimmedDueOdo.isEmpty()) null else trimmedDueOdo.toDoubleOrNull()
            if (trimmedDueOdo.isNotEmpty() && (dueOdo == null || !dueOdo.isFinite() || dueOdo < 0.0)) {
                error = "Enter a valid due odometer >= 0"
                return@StuffPopup
            }
            val trimmedDueInDays = dueInDaysText.trim()
            val dueInDays = if (trimmedDueInDays.isEmpty()) null else trimmedDueInDays.toIntOrNull()
            if (trimmedDueInDays.isNotEmpty() && (dueInDays == null || dueInDays < 0)) {
                error = "Enter a valid due in days >= 0"
                return@StuffPopup
            }
            onSave(
                title.trim(),
                intervalKm,
                intervalDays,
                dueOdo,
                dueInDays,
                notes
            )
        },
        secondaryLabel = "Cancel",
        onSecondaryClick = onDismiss,
    ) {
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("Task Title") },
            placeholder = { Text("e.g., Tire Rotation") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = intervalKmText,
                onValueChange = { intervalKmText = it },
                label = { Text("Interval km") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = intervalDaysText,
                onValueChange = { intervalDaysText = it },
                label = { Text("Interval days") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = dueOdoText,
                onValueChange = { dueOdoText = it },
                label = { Text("Due Odo km") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = dueInDaysText,
                onValueChange = { dueInDaysText = it },
                label = { Text("Due in days") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            label = { Text("Notes") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}
