package com.eli.calendar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eli.calendar.domain.CalendarEventItem
import com.eli.calendar.domain.CalendarLogic
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffListRow
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffType
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val monthFormat = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.UK)
private val dayFormat = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK)

@Composable
fun SectionLabel(text: String) {
    Text(
        text = text.uppercase(Locale.UK),
        style = StuffType.label,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = StuffSpace.gapTight, bottom = 4.dp)
    )
}

@Composable
fun MonthNavigator(
    month: YearMonth,
    onPrevious: () -> Unit,
    onNext: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = StuffSpace.gapTight),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = month.format(monthFormat),
            style = StuffType.title,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp)
        )
        IconButton(onClick = onPrevious) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                contentDescription = "Previous month",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onNext) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "Next month",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun WeekdayRow() {
    Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        listOf("S", "M", "T", "W", "T", "F", "S").forEach { label ->
            Text(
                text = label,
                style = StuffType.label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
fun MonthGrid(
    days: List<LocalDate?>,
    selectedDate: LocalDate,
    eventDates: Set<LocalDate>,
    onSelect: (LocalDate) -> Unit
) {
    val today = LocalDate.now()
    Column(modifier = Modifier.fillMaxWidth()) {
        days.chunked(7).forEach { week ->
            Row(modifier = Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    DayCell(
                        day = day,
                        selected = day != null && day == selectedDate,
                        today = day != null && day == today,
                        hasEvents = day != null && day in eventDates,
                        onClick = { if (day != null) onSelect(day) }
                    )
                }
            }
        }
    }
}

@Composable
private fun RowScope.DayCell(
    day: LocalDate?,
    selected: Boolean,
    today: Boolean,
    hasEvents: Boolean,
    onClick: () -> Unit
) {
    val shape = StuffRadii.smallShape
    Box(
        modifier = Modifier
            .weight(1f)
            .height(44.dp)
            .padding(2.dp)
            .clip(shape)
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent)
            .then(
                if (today && !selected) {
                    Modifier.border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), shape)
                } else {
                    Modifier
                }
            )
            .clickable(enabled = day != null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (day != null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = day.dayOfMonth.toString(),
                    style = StuffType.secondary,
                    fontWeight = if (selected || today) FontWeight.SemiBold else FontWeight.Normal,
                    color = when {
                        selected -> MaterialTheme.colorScheme.primary
                        today -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                )
                if (hasEvents) {
                    Spacer(Modifier.height(3.dp))
                    Box(
                        modifier = Modifier
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(
                                if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            )
                    )
                }
            }
        }
    }
}

@Composable
fun DayHeader(date: LocalDate, eventCount: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = StuffSpace.gap, bottom = 4.dp, start = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = date.format(dayFormat),
            style = StuffType.body,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = when (eventCount) {
                0 -> "Free"
                1 -> "1 event"
                else -> "$eventCount events"
            },
            style = StuffType.secondary,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun EventRow(
    event: CalendarEventItem,
    showDate: Boolean = false,
    onClick: (() -> Unit)? = null,
    onDelete: () -> Unit
) {
    val subtitle = buildString {
        if (showDate) {
            append(CalendarLogic.formatEventDate(event.startMillis))
            append("  ·  ")
        }
        append(CalendarLogic.formatEventSchedule(event))
        if (event.isFromSystemCalendar) {
            append("  ·  System calendar")
        }
        if (event.notes.isNotBlank()) {
            append("  ·  ")
            append(event.notes)
        }
    }
    val trailing: (@Composable () -> Unit)? = if (event.isFromSystemCalendar) {
        null
    } else {
        {
            IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete event",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
    StuffListRow(
        title = event.title,
        subtitle = subtitle,
        leading = {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )
        },
        trailing = trailing,
        onClick = onClick
    )
}

@Composable
fun UndoBar(message: String, onUndo: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(StuffRadii.smallShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(start = StuffSpace.gap, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
    ) {
        Text(
            text = message,
            style = StuffType.secondary,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(4.dp))
        TextButton(onClick = onUndo) {
            Text(
                text = "Undo",
                style = StuffType.secondary,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
