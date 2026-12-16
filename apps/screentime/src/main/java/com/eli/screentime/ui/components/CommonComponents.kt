package com.eli.screentime.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.eli.screentime.data.db.InstalledApp
import com.eli.screentime.data.db.TimeUtils
import com.eli.screentime.data.usage.InstalledAppsProvider
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun AsyncAppIcon(
    packageName: String,
    appsProvider: InstalledAppsProvider,
    size: Dp = 40.dp,
    modifier: Modifier = Modifier
) {
    var imageBitmap by remember(packageName) {
        mutableStateOf<ImageBitmap?>(appsProvider.getCachedIconBitmap(packageName)?.asImageBitmap())
    }
    LaunchedEffect(packageName) {
        if (imageBitmap == null) {
            val bmp = appsProvider.loadIconBitmap(packageName)
            if (bmp != null) imageBitmap = bmp.asImageBitmap()
        }
    }

    val bmp = imageBitmap
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = null,
            modifier = modifier
                .size(size)
                .clip(com.yilai.stuff.core.StuffRadii.smallShape)
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(com.yilai.stuff.core.StuffRadii.smallShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Android,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(size * 0.6f)
            )
        }
    }
}

@Composable
fun GoalRing(
    progress: Float,
    overGoal: Boolean,
    primaryText: String,
    secondaryText: String,
    modifier: Modifier = Modifier,
    size: Dp = 172.dp
) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 650),
        label = "goal_ring"
    )
    val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    val activeColor = if (overGoal) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 14.dp.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            if (animated > 0.005f) {
                drawArc(
                    color = activeColor,
                    startAngle = -90f,
                    sweepAngle = 360f * animated,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = primaryText,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = secondaryText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
            )
        }
    }
}

@Composable
fun HourlyUsageChart(
    hourlyMillis: LongArray,
    modifier: Modifier = Modifier
) {
    var selectedHour by remember { mutableStateOf<Int?>(null) }
    val maxVal = (hourlyMillis.maxOrNull() ?: 0L).coerceAtLeast(15L * 60_000L)
    val barColor = MaterialTheme.colorScheme.primary
    val selectedColor = MaterialTheme.colorScheme.tertiary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Column(modifier = modifier.fillMaxWidth()) {
        val sel = selectedHour
        if (sel != null && sel in 0..23) {
            Text(
                text = "%02d:00 to %02d:59  •  %s".format(sel, sel, TimeUtils.formatDuration(hourlyMillis[sel])),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            for (h in 0 until 24) {
                val value = hourlyMillis.getOrElse(h) { 0L }
                val ratio = (value.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                val isSelected = selectedHour == h
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clickable { selectedHour = if (isSelected) null else h },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val radius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                        drawRoundRect(
                            color = trackColor.copy(alpha = 0.45f),
                            size = size,
                            cornerRadius = radius
                        )
                        if (ratio > 0f) {
                            val hPx = (size.height * ratio).coerceAtLeast(3.dp.toPx())
                            drawRoundRect(
                                color = if (isSelected) selectedColor else barColor,
                                topLeft = Offset(0f, size.height - hPx),
                                size = Size(size.width, hPx),
                                cornerRadius = radius
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf("00", "06", "12", "18", "23").forEach { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun WeeklyUsageBarChart(
    weekTotals: List<Pair<LocalDate, Long>>,
    selectedDate: LocalDate,
    onSelectDate: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val maxMillis = (weekTotals.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(60L * 60_000L)
    val nonZero = weekTotals.map { it.second }.filter { it > 0L }
    val avgMillis = if (nonZero.isEmpty()) 0L else nonZero.sum() / nonZero.size
    val avgRatio = (avgMillis.toFloat() / maxMillis.toFloat()).coerceIn(0f, 1f)

    val primary = MaterialTheme.colorScheme.primary
    val inactive = MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)
    val trackEmpty = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.18f)
    val avgLineColor = MaterialTheme.colorScheme.tertiary

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Peak: ${TimeUtils.formatDuration(weekTotals.maxOfOrNull { it.second } ?: 0L)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (avgMillis > 0L) {
                Text(
                    text = "Avg: ${TimeUtils.formatDuration(avgMillis)}/day",
                    style = MaterialTheme.typography.labelSmall,
                    color = avgLineColor,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
        ) {
            // Dashed average line across full width
            if (avgMillis > 0L) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(144.dp)
                ) {
                    val y = size.height * (1f - avgRatio)
                    drawLine(
                        color = avgLineColor.copy(alpha = 0.7f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Bottom
            ) {
                weekTotals.forEach { (date, millis) ->
                    val isSelected = date == selectedDate
                    val ratio = (millis.toFloat() / maxMillis.toFloat()).coerceIn(0f, 1f)
                    val dayLetter = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.UK).take(3)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onSelectDate(date) }
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.55f)
                                .height(144.dp),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val r = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                                if (ratio > 0f) {
                                    val barH = (size.height * ratio).coerceAtLeast(4.dp.toPx())
                                    drawRoundRect(
                                        color = if (isSelected) primary else inactive,
                                        topLeft = Offset(0f, size.height - barH),
                                        size = Size(size.width, barH),
                                        cornerRadius = r
                                    )
                                } else {
                                    drawRoundRect(
                                        color = trackEmpty,
                                        topLeft = Offset(0f, size.height - 3.dp.toPx()),
                                        size = Size(size.width, 3.dp.toPx()),
                                        cornerRadius = r
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = dayLetter,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ThirtyDayTrendChart(
    dailyTotals: List<Pair<LocalDate, Long>>,
    modifier: Modifier = Modifier
) {
    if (dailyTotals.isEmpty()) return
    val maxMillis = (dailyTotals.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(60L * 60_000L)
    val barColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            dailyTotals.forEach { (_, millis) ->
                val ratio = (millis.toFloat() / maxMillis.toFloat()).coerceIn(0f, 1f)
                Canvas(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                ) {
                    val r = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                    drawRoundRect(color = trackColor.copy(alpha = 0.35f), size = size, cornerRadius = r)
                    if (ratio > 0f) {
                        val h = (size.height * ratio).coerceAtLeast(3.dp.toPx())
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset(0f, size.height - h),
                            size = Size(size.width, h),
                            cornerRadius = r
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "30 days ago",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Today",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DurationPickerDialog(
    title: String,
    initialMinutes: Int,
    presets: List<Int> = listOf(15, 30, 45, 60, 90, 120),
    allowRemove: Boolean = false,
    onDismiss: () -> Unit,
    onRemove: (() -> Unit)? = null,
    onConfirm: (Int) -> Unit
) {
    var hours by remember { mutableIntStateOf((initialMinutes / 60).coerceIn(0, 12)) }
    var minutes by remember { mutableIntStateOf((initialMinutes % 60).coerceIn(0, 59)) }

    val total = (hours * 60 + minutes).coerceAtLeast(1)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Quick preset chips
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { preset ->
                        FilterChip(
                            selected = total == preset,
                            onClick = {
                                hours = preset / 60
                                minutes = preset % 60
                            },
                            label = { Text(TimeUtils.formatMinutes(preset)) }
                        )
                    }
                }

                // Hours & Minutes steppers
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StepperColumn(
                        label = "Hours",
                        value = hours,
                        onDecrement = { if (hours > 0) hours-- },
                        onIncrement = { if (hours < 12) hours++ }
                    )
                    Text(":", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    StepperColumn(
                        label = "Minutes",
                        value = minutes,
                        step = 5,
                        onDecrement = {
                            minutes = if (minutes >= 5) minutes - 5 else 55
                        },
                        onIncrement = {
                            minutes = (minutes + 5) % 60
                        }
                    )
                }

                // Fine +/-1m nudge for 1-minute testing / precision
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = {
                        val t = (hours * 60 + minutes - 1).coerceAtLeast(1)
                        hours = t / 60
                        minutes = t % 60
                    }) { Text("-1m") }
                    Text(
                        text = TimeUtils.formatMinutes(total),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    TextButton(onClick = {
                        val t = (hours * 60 + minutes + 1).coerceAtMost(12 * 60)
                        hours = t / 60
                        minutes = t % 60
                    }) { Text("+1m") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(total) }) {
                Text("Save")
            }
        },
        dismissButton = {
            Row {
                if (allowRemove && onRemove != null) {
                    TextButton(onClick = onRemove) {
                        Text("Remove", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}

@Composable
private fun StepperColumn(
    label: String,
    value: Int,
    step: Int = 1,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        IconButton(onClick = onIncrement) {
            Icon(Icons.Rounded.Add, contentDescription = "Increase $label")
        }
        Surface(
            shape = com.yilai.stuff.core.StuffRadii.mediumShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Text(
                text = "%02d".format(value),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
        IconButton(onClick = onDecrement) {
            Icon(Icons.Rounded.Remove, contentDescription = "Decrease $label")
        }
    }
}

@Composable
fun PinDialog(
    title: String,
    subtitle: String,
    errorText: String? = null,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    var pin by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) pin = it },
                    label = { Text("4-digit PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    isError = errorText != null,
                    supportingText = errorText?.let { err -> { Text(err) } },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSubmit(pin) },
                enabled = pin.length >= 4
            ) {
                Text("Confirm")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppPickerBottomSheet(
    title: String,
    installedApps: List<InstalledApp>,
    appsProvider: InstalledAppsProvider,
    initiallySelected: Set<String> = emptySet(),
    singleSelect: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (Set<String>) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(initiallySelected) }

    val filtered = remember(installedApps, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) installedApps
        else installedApps.filter {
            it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
    }

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f))
                .clickable { onDismiss() },
            contentAlignment = Alignment.BottomCenter
        ) {
            androidx.activity.compose.BackHandler(onBack = onDismiss)
            com.yilai.stuff.core.StuffLiquidGlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.88f),
                shape = com.yilai.stuff.core.StuffRadii.largeShape,
                variant = com.yilai.stuff.core.StuffGlassVariant.SHEET
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp)
                        .padding(top = 16.dp, bottom = 24.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        if (!singleSelect) {
                            TextButton(onClick = { onConfirm(selected) }) {
                                Text("Done (${selected.size})")
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search installed apps…") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear")
                                }
                            }
                        },
                        singleLine = true,
                        shape = com.yilai.stuff.core.StuffRadii.mediumShape,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        items(filtered, key = { it.packageName }) { app ->
                            val isChecked = app.packageName in selected
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (singleSelect) {
                                            onConfirm(setOf(app.packageName))
                                        } else {
                                            selected = if (isChecked) selected - app.packageName else selected + app.packageName
                                        }
                                    }
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AsyncAppIcon(app.packageName, appsProvider, size = 38.dp)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = app.packageName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (!singleSelect) {
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = { checked ->
                                            selected = if (checked) selected + app.packageName else selected - app.packageName
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
