package com.eli.calendar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.BackHandler
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.style.TextAlign
import com.yilai.stuff.core.StuffGlassVariant
import com.yilai.stuff.core.StuffLiquidGlassSurface
import androidx.compose.ui.unit.dp
import com.eli.calendar.domain.CalendarEventItem
import com.eli.calendar.domain.CalendarLogic
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffType
import com.yilai.stuff.kit.stuffHairline
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

private val dayLabelFormat = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK)
private val hourFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)

@Composable
fun NewEventSheet(
    date: LocalDate,
    onDismiss: () -> Unit,
    onCreate: (CalendarEventItem) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var startHour by remember { mutableIntStateOf(9) }
    var durationHours by remember { mutableIntStateOf(1) }

    BackHandler { onDismiss() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.56f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        StuffLiquidGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            shape = StuffRadii.largeShape,
            variant = StuffGlassVariant.SHEET
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = StuffSpace.gutter)
                .padding(top = StuffSpace.gutter, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(StuffSpace.gap)
        ) {
            Text(
                text = "New event",
                style = StuffType.title,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = date.format(dayLabelFormat),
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
            Stepper(
                label = "Starts",
                value = String.format(Locale.UK, "%02d:00", startHour),
                onMinus = { startHour = (startHour + 23) % 24 },
                onPlus = { startHour = (startHour + 1) % 24 }
            )
            Stepper(
                label = "Length",
                value = if (durationHours == 1) "1 hour" else "$durationHours hours",
                onMinus = { if (durationHours > 1) durationHours-- },
                onPlus = { if (durationHours < 8) durationHours++ }
            )
            Button(
                onClick = {
                    val start = CalendarLogic.combineDateAndTime(date, startHour, 0)
                    onCreate(
                        CalendarEventItem(
                            id = UUID.randomUUID().toString(),
                            title = title.trim(),
                            notes = notes.trim(),
                            startMillis = start,
                            endMillis = start + durationHours * 3_600_000L,
                            remindMinutesBefore = 15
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
