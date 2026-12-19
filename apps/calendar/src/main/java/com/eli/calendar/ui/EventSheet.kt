package com.eli.calendar.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.eli.calendar.domain.CalendarEventItem
import com.eli.calendar.domain.CalendarLogic
import com.yilai.stuff.core.StuffPopupSheet
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffType
import com.yilai.stuff.kit.stuffHairline
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

private val dayLabelFormat = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK)

private val REMINDER_OPTIONS = listOf(
    -1 to "None",
    5 to "5 min",
    15 to "15 min",
    30 to "30 min",
    60 to "1 hour"
)

@Composable
fun EventEditorSheet(
    date: LocalDate,
    existingEvent: CalendarEventItem? = null,
    onDismiss: () -> Unit,
    onSave: (CalendarEventItem) -> Unit
) {
    val zone = remember { ZoneId.systemDefault() }
    val eventDate = remember(existingEvent, date) {
        if (existingEvent != null) {
            Instant.ofEpochMilli(existingEvent.startMillis).atZone(zone).toLocalDate()
        } else {
            date
        }
    }
    val initialStartTime = remember(existingEvent) {
        existingEvent?.let { Instant.ofEpochMilli(it.startMillis).atZone(zone).toLocalTime() }
    }
    val initialDurationMin = remember(existingEvent) {
        existingEvent?.let {
            ((it.endMillis - it.startMillis) / 60_000L).toInt().coerceIn(15, 480)
        } ?: 60
    }

    var title by remember(existingEvent) { mutableStateOf(existingEvent?.title.orEmpty()) }
    var notes by remember(existingEvent) { mutableStateOf(existingEvent?.notes.orEmpty()) }
    var isAllDay by remember(existingEvent) { mutableStateOf(existingEvent?.isAllDay ?: false) }
    var startHour by remember(existingEvent) { mutableIntStateOf(initialStartTime?.hour ?: 9) }
    var startMinute by remember(existingEvent) {
        mutableIntStateOf(((initialStartTime?.minute ?: 0) / 15) * 15)
    }
    var durationMinutes by remember(existingEvent) { mutableIntStateOf(initialDurationMin) }
    var remindMinutesBefore by remember(existingEvent) {
        mutableIntStateOf(existingEvent?.remindMinutesBefore ?: 15)
    }

    StuffPopupSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .imePadding()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(StuffSpace.gap)
        ) {
            Text(
                text = if (existingEvent == null) "New event" else "Edit event",
                style = StuffType.title,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = eventDate.format(dayLabelFormat),
                style = StuffType.secondary,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Title") },
                singleLine = true,
                shape = StuffRadii.smallShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = stuffHairline()
                ),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes") },
                minLines = 2,
                shape = StuffRadii.smallShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = stuffHairline()
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "All day",
                    style = StuffType.body,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = isAllDay,
                    onCheckedChange = { isAllDay = it }
                )
            }
            if (!isAllDay) {
                Stepper(
                    label = "Starts",
                    value = String.format(Locale.UK, "%02d:%02d", startHour, startMinute),
                    onMinus = {
                        val total = ((startHour * 60 + startMinute) - 15 + 1440) % 1440
                        startHour = total / 60
                        startMinute = total % 60
                    },
                    onPlus = {
                        val total = ((startHour * 60 + startMinute) + 15) % 1440
                        startHour = total / 60
                        startMinute = total % 60
                    }
                )
                val durLabel = if (durationMinutes < 60) {
                    "$durationMinutes min"
                } else {
                    val hrs = durationMinutes / 60f
                    if ((hrs * 10f).roundToInt() % 10 == 0) {
                        val whole = hrs.roundToInt()
                        if (whole == 1) "1 hour" else "$whole hours"
                    } else {
                        String.format(Locale.UK, "%.1f hr", hrs)
                    }
                }
                Stepper(
                    label = "Length",
                    value = durLabel,
                    onMinus = { durationMinutes = (durationMinutes - 30).coerceAtLeast(30) },
                    onPlus = { durationMinutes = (durationMinutes + 30).coerceAtMost(480) }
                )
            }
            Text(
                text = "Reminder",
                style = StuffType.secondary,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                REMINDER_OPTIONS.forEach { (minutes, label) ->
                    val selected = remindMinutesBefore == minutes
                    Surface(
                        shape = StuffRadii.pillShape,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        modifier = Modifier
                            .clip(StuffRadii.pillShape)
                            .clickable { remindMinutesBefore = minutes }
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
            Button(
                onClick = {
                    val start = if (isAllDay) {
                        eventDate.atStartOfDay(zone).toInstant().toEpochMilli()
                    } else {
                        CalendarLogic.combineDateAndTime(eventDate, startHour, startMinute, zone)
                    }
                    val end = if (isAllDay) {
                        eventDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
                    } else {
                        start + durationMinutes * 60_000L
                    }
                    onSave(
                        CalendarEventItem(
                            id = existingEvent?.id ?: UUID.randomUUID().toString(),
                            title = title.trim(),
                            notes = notes.trim(),
                            startMillis = start,
                            endMillis = end,
                            remindMinutesBefore = remindMinutesBefore,
                            isFromSystemCalendar = false,
                            isAllDay = isAllDay
                        )
                    )
                },
                enabled = title.isNotBlank(),
                shape = StuffRadii.pillShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("Save event", style = StuffType.body)
            }
        }
    }
}

@Composable
private fun Stepper(
    label: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = StuffType.body,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onMinus) {
            Text("−", style = StuffType.body, color = MaterialTheme.colorScheme.primary)
        }
        Text(
            text = value,
            style = StuffType.body,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(72.dp)
        )
        TextButton(onClick = onPlus) {
            Text("+", style = StuffType.body, color = MaterialTheme.colorScheme.primary)
        }
    }
}
