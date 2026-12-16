package com.eli.clock.ui.alarm

import android.app.TimePickerDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eli.clock.data.Alarm
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffType
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmScreen(viewModel: AlarmViewModel) {
    val alarms by viewModel.allAlarms.collectAsState(initial = emptyList())
    val context = LocalContext.current
    var showAddDialog by remember { mutableStateOf(false) }
    var alarmToEdit by remember { mutableStateOf<Alarm?>(null) }

    if (showAddDialog) {
        val calendar = Calendar.getInstance()
        TimePickerDialog(
            context,
            { _, hour, minute ->
                viewModel.addAlarm(hour, minute)
                showAddDialog = false
            },
            calendar.get(Calendar.HOUR_OF_DAY),
            calendar.get(Calendar.MINUTE),
            true
        ).show()
        // Reset state immediately as TimePickerDialog is external
        showAddDialog = false
    }

    alarmToEdit?.let { alarm ->
        AlarmEditDialog(
            alarm = alarm,
            onDismiss = { alarmToEdit = null },
            onConfirm = { updatedAlarm ->
                viewModel.updateAlarm(updatedAlarm)
                alarmToEdit = null
            },
            onDelete = {
                viewModel.deleteAlarm(alarm)
                alarmToEdit = null
            }
        )
    }

    val topInset = 0.dp
    val bottomInset = androidx.compose.foundation.layout.WindowInsets.navigationBars
        .asPaddingValues().calculateBottomPadding()

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = StuffSpace.gutter,
                end = StuffSpace.gutter,
                top = topInset + 12.dp,
                bottom = bottomInset + 168.dp
            ),
            verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
        ) {
            if (alarms.isEmpty()) {
                item {
                    com.yilai.stuff.kit.StuffStateView(
                        state = com.yilai.stuff.kit.StuffScreenState.Empty(
                            glyph = Icons.Rounded.Alarm,
                            message = "No alarms yet",
                            actionLabel = "Add alarm",
                            onAction = { showAddDialog = true }
                        )
                    )
                }
            }
            items(alarms, key = { it.id }) { alarm ->
                AlarmItem(
                    alarm = alarm,
                    onToggle = { isEnabled -> viewModel.toggleAlarm(alarm, isEnabled) },
                    onDelete = { viewModel.deleteAlarm(alarm) },
                    onClick = { alarmToEdit = alarm }
                )
            }
        }
        com.yilai.stuff.core.StuffGlassFab(
            icon = Icons.Rounded.Add,
            contentDescription = "Add alarm",
            onClick = { showAddDialog = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 20.dp, bottom = 84.dp)
        )
    }
}

@Composable
fun AlarmItem(
    alarm: Alarm,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = StuffRadii.largeShape,
        color = if (alarm.isEnabled) {
            MaterialTheme.colorScheme.surfaceContainerLow
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        }
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = StuffSpace.gutter, vertical = 14.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = String.format(Locale.UK, "%02d:%02d", alarm.hour, alarm.minute),
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = if (alarm.isEnabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                        )
                    )
                    if (alarm.label.isNotEmpty()) {
                        Surface(
                            modifier = Modifier.padding(start = 12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = StuffRadii.smallShape
                        ) {
                            Text(
                                text = alarm.label,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                style = StuffType.label,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                
                Spacer(modifier = Modifier.height(4.dp))
                
                Text(
                    text = if (alarm.daysOfWeek.isEmpty()) "Once" else formatDays(alarm.daysOfWeek),
                    style = StuffType.label,
                    color = if (alarm.isEnabled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)
                )
            }
            
            Switch(
                checked = alarm.isEnabled,
                onCheckedChange = onToggle
            )
        }
    }
}

@Composable
fun AlarmEditDialog(
    alarm: Alarm,
    onDismiss: () -> Unit,
    onConfirm: (Alarm) -> Unit,
    onDelete: () -> Unit = {}
) {
    var hour by remember { mutableIntStateOf(alarm.hour) }
    var minute by remember { mutableIntStateOf(alarm.minute) }
    var label by remember { mutableStateOf(alarm.label) }
    var snoozeDuration by remember { mutableIntStateOf(alarm.snoozeDuration) }
    var challengeType by remember { mutableStateOf(alarm.challengeType) }
    var selectedDays by remember {
        mutableStateOf(alarm.daysOfWeek.split(",").filter { it.isNotEmpty() }.toSet())
    }
    var confirmDelete by remember { mutableStateOf(false) }
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit alarm") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                TextButton(onClick = {
                    TimePickerDialog(
                        context,
                        { _, pickedHour, pickedMinute ->
                            hour = pickedHour
                            minute = pickedMinute
                        },
                        hour,
                        minute,
                        true
                    ).show()
                }) {
                    Text(
                        text = String.format(Locale.UK, "%02d:%02d", hour, minute),
                        fontSize = 48.sp
                    )
                }
                TextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(16.dp))
                
                Text("Repeat", style = StuffType.label)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    val days = listOf("S", "M", "T", "W", "T", "F", "S")
                    days.forEachIndexed { index, day ->
                        val dayNum = (index + 1).toString()
                        val isSelected = selectedDays.contains(dayNum)
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                selectedDays = if (isSelected) selectedDays - dayNum else selectedDays + dayNum
                            },
                            label = { Text(day) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text("Snooze: $snoozeDuration min", style = StuffType.label)
                Slider(
                    value = snoozeDuration.toFloat(),
                    onValueChange = { snoozeDuration = it.toInt() },
                    valueRange = 1f..30f,
                    steps = 29
                )

                Spacer(modifier = Modifier.height(16.dp))
                Text("Wake-up challenge", style = StuffType.label)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    listOf("NONE", "MATH", "SHAKE").forEach { type ->
                        FilterChip(
                            selected = challengeType == type,
                            onClick = { challengeType = type },
                            label = { Text(type.lowercase().replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onConfirm(alarm.copy(
                    hour = hour,
                    minute = minute,
                    label = label,
                    daysOfWeek = selectedDays.sorted().joinToString(","),
                    snoozeDuration = snoozeDuration,
                    challengeType = challengeType
                ))
            }) {
                Text("Save")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { confirmDelete = true }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete alarm?") },
            text = { Text(String.format(Locale.UK, "The %02d:%02d alarm is removed from this device.", hour, minute)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            }
        )
    }
}

fun formatDays(daysStr: String): String {
    val dayMap = mapOf(
        "1" to "Sun", "2" to "Mon", "3" to "Tue", "4" to "Wed",
        "5" to "Thu", "6" to "Fri", "7" to "Sat"
    )
    return daysStr.split(",").mapNotNull { dayMap[it] }.joinToString(", ")
}
