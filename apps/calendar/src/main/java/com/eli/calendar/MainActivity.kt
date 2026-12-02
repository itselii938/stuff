package com.eli.calendar

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.yilai.stuff.core.StuffThemeHelper
import com.yilai.stuff.core.rememberStuffMultiplePermissionsLauncher
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

open class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val scheme = com.yilai.stuff.core.rememberStuffColorScheme(this)
            MaterialTheme(colorScheme = scheme) {
                CalendarAppRoot()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarAppRoot() {
    val context = LocalContext.current
    val repo = remember { CalendarRepository(context) }

    var currentMonth by remember { mutableStateOf(YearMonth.now()) }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    var events by remember { mutableStateOf<List<CalendarEventItem>>(emptyList()) }
    var showAddDialog by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val permLauncher = rememberStuffMultiplePermissionsLauncher("calendar") {
        scope.launch {
            events = withContext(Dispatchers.IO) { repo.loadAllEvents() }
        }
    }

    LaunchedEffect(Unit) {
        events = withContext(Dispatchers.IO) { repo.loadAllEvents() }
        permLauncher.launch(
            arrayOf(
                Manifest.permission.READ_CALENDAR,
                Manifest.permission.POST_NOTIFICATIONS
            )
        )
    }

    val monthDays = remember(currentMonth) { CalendarLogic.buildMonthGridDays(currentMonth) }
    val dayEvents = remember(events, selectedDate) { CalendarLogic.eventsForDate(events, selectedDate) }
    val zone = ZoneId.systemDefault()
    val eventDates = remember(events) {
        events.map { Instant.ofEpochMilli(it.startMillis).atZone(zone).toLocalDate() }.toSet()
    }
    val monthFmt = remember { DateTimeFormatter.ofPattern("MMMM yyyy", Locale.UK) }
    val dayHeaderFmt = remember { DateTimeFormatter.ofPattern("EEE, d MMM", Locale.UK) }

    val topInset = androidx.compose.foundation.layout.WindowInsets.statusBars
        .asPaddingValues().calculateTopPadding()
    val bottomInset = androidx.compose.foundation.layout.WindowInsets.navigationBars
        .asPaddingValues().calculateBottomPadding()
    val calendarListState = androidx.compose.foundation.lazy.rememberLazyListState()
    val calendarTitleAlpha = remember(calendarListState) {
        androidx.compose.runtime.derivedStateOf {
            if (calendarListState.firstVisibleItemIndex > 0) 0f
            else (1f - calendarListState.firstVisibleItemScrollOffset / 96f).coerceIn(0f, 1f)
        }
    }.value

    com.yilai.stuff.core.StuffGlassHost(
        modifier = Modifier.fillMaxSize(),
        overlay = {
            com.yilai.stuff.core.StuffFloatingTopBar(
                title = currentMonth.format(monthFmt),
                titleFontSize = 24.sp,
                titleAlpha = calendarTitleAlpha,
                modifier = Modifier.align(Alignment.TopCenter),
                actions = {
                    com.yilai.stuff.core.StuffGlassIconButton(
                        icon = Icons.Default.Today,
                        contentDescription = "Today",
                        onClick = {
                            currentMonth = YearMonth.now()
                            selectedDate = LocalDate.now()
                        }
                    )
                    com.yilai.stuff.core.StuffGlassIconButton(
                        icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "Previous Month",
                        onClick = { currentMonth = currentMonth.minusMonths(1) }
                    )
                    com.yilai.stuff.core.StuffGlassIconButton(
                        icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Next Month",
                        onClick = { currentMonth = currentMonth.plusMonths(1) }
                    )
                }
            )
            com.yilai.stuff.core.StuffGlassFab(
                icon = Icons.Default.Add,
                contentDescription = "Add Event",
                onClick = { showAddDialog = true },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 20.dp, bottom = 20.dp)
            )
        }
    ) { sourceModifier ->
        LazyColumn(
            state = calendarListState,
            modifier = sourceModifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            contentPadding = PaddingValues(
                top = topInset + 68.dp,
                bottom = bottomInset + 96.dp
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "calendar_grid") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat").forEach { d ->
                            Text(
                                text = d,
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    monthDays.chunked(7).forEach { week ->
                        Row(modifier = Modifier.fillMaxWidth()) {
                            week.forEach { day ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1.1f)
                                        .padding(2.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            when {
                                                day == selectedDate -> MaterialTheme.colorScheme.primaryContainer
                                                day == LocalDate.now() -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                                                else -> MaterialTheme.colorScheme.surface
                                            }
                                        )
                                        .clickable(enabled = day != null) { if (day != null) selectedDate = day },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (day != null) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(
                                                text = day.dayOfMonth.toString(),
                                                fontWeight = if (day == selectedDate || day == LocalDate.now()) FontWeight.Bold else FontWeight.Normal,
                                                color = if (day == selectedDate) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                            )
                                            if (day in eventDates) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(5.dp)
                                                        .clip(CircleShape)
                                                        .background(MaterialTheme.colorScheme.primary)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = selectedDate.format(dayHeaderFmt),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                    )
                }
            }

            if (dayEvents.isEmpty()) {
                item(key = "no_events") {
                    Text(
                        "No events",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp)
                    )
                }
            } else {
                items(dayEvents, key = { it.id }) { ev ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        tonalElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Event, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(ev.title, fontWeight = FontWeight.SemiBold)
                                Text(
                                    CalendarLogic.formatEventTimeRange(ev.startMillis, ev.endMillis),
                                    style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (ev.notes.isNotBlank()) {
                                        Text(ev.notes, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                if (!ev.isFromSystemCalendar) {
                                    IconButton(onClick = {
                                        val updated = events.filterNot { it.id == ev.id }
                                        events = updated
                                        scope.launch(Dispatchers.IO) {
                                            repo.cancelReminder(ev)
                                            repo.saveLocalEvents(updated)
                                        }
                                    }) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

    if (showAddDialog) {
        var title by remember { mutableStateOf("") }
        var notes by remember { mutableStateOf("") }
        var startHour by remember { mutableIntStateOf(9) }
        var durationHours by remember { mutableIntStateOf(1) }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("New Event (${selectedDate.format(dayHeaderFmt)})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Title") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Notes (optional)") }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Start: ${String.format(Locale.UK, "%02d:00", startHour)}")
                        Row {
                            TextButton(onClick = { startHour = (startHour + 23) % 24 }) { Text("-1h") }
                            TextButton(onClick = { startHour = (startHour + 1) % 24 }) { Text("+1h") }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Duration: ${durationHours}h")
                        Row {
                            TextButton(onClick = { if (durationHours > 1) durationHours-- }) { Text("-") }
                            TextButton(onClick = { if (durationHours < 8) durationHours++ }) { Text("+") }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val start = CalendarLogic.combineDateAndTime(selectedDate, startHour, 0)
                        val end = start + durationHours * 3_600_000L
                        val item = CalendarEventItem(
                            id = UUID.randomUUID().toString(),
                            title = title.trim(),
                            notes = notes.trim(),
                            startMillis = start,
                            endMillis = end,
                            remindMinutesBefore = 15
                        )
                        val updated = (events + item).sortedBy { it.startMillis }
                        events = updated
                        showAddDialog = false
                        scope.launch(Dispatchers.IO) {
                            repo.saveLocalEvents(updated)
                            repo.scheduleReminder(item)
                        }
                    },
                    enabled = title.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancel") }
            }
        )
    }
}
