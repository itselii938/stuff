package com.eli.calendar.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Today
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.eli.calendar.data.CalendarRepository
import com.eli.calendar.domain.CalendarEventItem
import com.eli.calendar.domain.CalendarLogic
import com.yilai.stuff.core.StuffGlassFab
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.rememberStuffMultiplePermissionsLauncher
import com.yilai.stuff.kit.StuffMiniAppScreen
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffSearchSpec
import com.yilai.stuff.kit.StuffStateView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

private val monthFormat = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.UK)
private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)

@Composable
fun CalendarApp(initialEventId: String? = null) {
    val context = LocalContext.current
    val repo = remember(context) { CalendarRepository(context) }
    val scope = rememberCoroutineScope()

    var month by remember { mutableStateOf(YearMonth.now()) }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    var events by remember { mutableStateOf<List<CalendarEventItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadFailed by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var showCreateSheet by remember { mutableStateOf(false) }
    var editingEvent by remember { mutableStateOf<CalendarEventItem?>(null) }
    var recentlyDeleted by remember { mutableStateOf<CalendarEventItem?>(null) }
    var calendarGranted by remember { mutableStateOf(context.hasCalendarPermission()) }
    var handledInitialEventId by remember { mutableStateOf<String?>(null) }

    fun reload(targetMonth: YearMonth = month) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    repo.rescheduleUpcomingReminders()
                    repo.loadAllEvents(month = targetMonth)
                }
            }
            result
                .onSuccess {
                    events = it
                    loadFailed = false
                }
                .onFailure { loadFailed = true }
            loading = false
        }
    }

    val permissionLauncher = rememberStuffMultiplePermissionsLauncher("calendar") { result ->
        if (result.containsKey(Manifest.permission.READ_CALENDAR)) {
            calendarGranted = result[Manifest.permission.READ_CALENDAR] == true
            reload()
        }
    }

    fun requestCalendar() {
        // The broker shows the app's own rationale before the system dialog.
        permissionLauncher.launch(arrayOf(Manifest.permission.READ_CALENDAR))
    }

    fun ensureNotificationPermissionIfNeeded(remindMinutes: Int) {
        if (remindMinutes >= 0 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        }
    }

    LaunchedEffect(month) {
        reload(month)
    }

    LaunchedEffect(initialEventId, events) {
        val targetId = initialEventId ?: return@LaunchedEffect
        if (targetId == handledInitialEventId) return@LaunchedEffect
        val match = events.firstOrNull { it.id == targetId } ?: return@LaunchedEffect
        val date = Instant.ofEpochMilli(match.startMillis).atZone(ZoneId.systemDefault()).toLocalDate()
        selectedDate = date
        month = YearMonth.from(date)
        handledInitialEventId = targetId
    }

    LaunchedEffect(recentlyDeleted) {
        if (recentlyDeleted != null) {
            delay(6000)
            recentlyDeleted = null
        }
    }

    fun persist(updated: List<CalendarEventItem>) {
        events = updated
        scope.launch(Dispatchers.IO) { repo.saveLocalEvents(updated) }
    }

    fun deleteEvent(event: CalendarEventItem) {
        val updated = events.filterNot { it.id == event.id }
        recentlyDeleted = event
        events = updated
        scope.launch(Dispatchers.IO) {
            repo.cancelReminder(event)
            repo.saveLocalEvents(updated)
        }
    }

    fun undoDelete() {
        val restored = recentlyDeleted ?: return
        val updated = (events + restored).sortedBy { it.startMillis }
        recentlyDeleted = null
        events = updated
        scope.launch(Dispatchers.IO) {
            repo.saveLocalEvents(updated)
            repo.scheduleReminder(restored)
        }
    }

    val zone = remember { ZoneId.systemDefault() }
    val monthDays = remember(month) { CalendarLogic.buildMonthGridDays(month) }
    val dayEvents = remember(events, selectedDate) { CalendarLogic.eventsForDate(events, selectedDate) }
    val eventDates = remember(events, zone) {
        CalendarLogic.eventDatesInRange(events, zone)
    }
    val matches = remember(events, query) {
        CalendarLogic.filterEvents(events, query)
    }

    val screenState: StuffScreenState = when {
        loading -> StuffScreenState.Loading
        loadFailed -> StuffScreenState.Error("Your calendar could not be loaded.") {
            loadFailed = false
            loading = true
            reload()
        }
        else -> StuffScreenState.Ready
    }

    StuffMiniAppScreen(
        title = "Calendar",
        subtitle = selectedDate.format(dayFormat),
        search = StuffSearchSpec(
            query = query,
            onQueryChange = { query = it },
            placeholder = "Search events"
        ),
        actions = {
            StuffGlassIconButton(
                icon = Icons.Rounded.Today,
                contentDescription = "Today",
                onClick = {
                    month = YearMonth.now()
                    selectedDate = LocalDate.now()
                }
            )
        },
        fab = {
            StuffGlassFab(
                icon = Icons.Rounded.Add,
                contentDescription = "New event",
                onClick = { showCreateSheet = true }
            )
        },
        state = screenState
    ) {
        if (!calendarGranted && !loading) {
            item(key = "calendar_access") {
                StuffStateView(
                    state = StuffScreenState.Denied(
                        message = "System calendar is not connected. Local events still work.",
                        onGrant = { requestCalendar() }
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    compact = true
                )
            }
        }

        val gone = recentlyDeleted
        if (gone != null) {
            item(key = "undo") {
                UndoBar(
                    message = "Deleted \"${gone.title}\"",
                    onUndo = { undoDelete() }
                )
            }
        }

        if (query.isNotBlank()) {
            item(key = "search_label") {
                SectionLabel(if (matches.isEmpty()) "No matches" else "${matches.size} matches")
            }
            if (matches.isEmpty()) {
                item(key = "search_empty") {
                    StuffStateView(
                        state = StuffScreenState.Empty(
                            glyph = Icons.Rounded.SearchOff,
                            message = "Nothing matches \"$query\".",
                            actionLabel = "Clear",
                            onAction = { query = "" }
                        )
                    )
                }
            } else {
                items(matches, key = { "search-${it.id}" }) { event ->
                    EventRow(
                        event = event,
                        showDate = true,
                        onClick = {
                            val date = Instant.ofEpochMilli(event.startMillis).atZone(zone).toLocalDate()
                            selectedDate = date
                            month = YearMonth.from(date)
                            query = ""
                        },
                        onDelete = { deleteEvent(event) }
                    )
                }
            }
        } else {
            item(key = "month_nav") {
                MonthNavigator(
                    month = month,
                    onPrevious = { month = month.minusMonths(1) },
                    onNext = { month = month.plusMonths(1) }
                )
            }
            item(key = "weekdays") { WeekdayRow() }
            item(key = "month_grid") {
                MonthGrid(
                    days = monthDays,
                    selectedDate = selectedDate,
                    eventDates = eventDates,
                    onSelect = { selectedDate = it }
                )
            }
            item(key = "day_header") {
                DayHeader(date = selectedDate, eventCount = dayEvents.size)
            }

            if (dayEvents.isEmpty()) {
                item(key = "day_empty") {
                    StuffStateView(
                        state = StuffScreenState.Empty(
                            glyph = Icons.Rounded.Event,
                            message = "Nothing on this day yet.",
                            actionLabel = "Add event",
                            onAction = { showCreateSheet = true }
                        )
                    )
                }
            } else {
                items(dayEvents, key = { it.id }) { event ->
                    EventRow(
                        event = event,
                        onClick = {
                            if (event.isFromSystemCalendar) {
                                Toast.makeText(context, "System calendar events are read-only.", Toast.LENGTH_SHORT).show()
                            } else {
                                editingEvent = event
                            }
                        },
                        onDelete = { deleteEvent(event) }
                    )
                }
            }
        }
    }

    if (showCreateSheet || editingEvent != null) {
        val currentEdit = editingEvent
        EventEditorSheet(
            date = selectedDate,
            existingEvent = currentEdit,
            onDismiss = {
                showCreateSheet = false
                editingEvent = null
            },
            onSave = { item ->
                showCreateSheet = false
                editingEvent = null
                ensureNotificationPermissionIfNeeded(item.remindMinutesBefore)
                val updated = if (currentEdit != null) {
                    events.map { if (it.id == item.id) item else it }.sortedBy { it.startMillis }
                } else {
                    (events + item).sortedBy { it.startMillis }
                }
                persist(updated)
                scope.launch(Dispatchers.IO) {
                    if (currentEdit != null) {
                        repo.cancelReminder(currentEdit)
                    }
                    repo.scheduleReminder(item)
                }
            }
        )
    }
}

private fun Context.hasCalendarPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALENDAR) ==
        PackageManager.PERMISSION_GRANTED

internal fun newEventId(): String = UUID.randomUUID().toString()
