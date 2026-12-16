package com.eli.screentime.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eli.screentime.data.db.AppLimit
import com.eli.screentime.data.db.TimeUtils
import com.eli.screentime.data.usage.InstalledAppsProvider
import com.eli.screentime.ui.AppDetailUiState
import com.eli.screentime.ui.components.AsyncAppIcon
import com.eli.screentime.ui.components.DurationPickerDialog
import com.eli.screentime.ui.components.WeeklyUsageBarChart
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDetailScreen(
    detail: AppDetailUiState?,
    appsProvider: InstalledAppsProvider,
    onBack: () -> Unit,
    onSaveLimit: (AppLimit) -> Unit,
    onRemoveLimit: (String) -> Unit,
    onToggleExcluded: (String) -> Unit,
    requirePinIfProtected: (() -> Unit) -> Unit
) {
    var showDailyLimitPicker by remember { mutableStateOf(false) }
    var showWeekendLimitPicker by remember { mutableStateOf(false) }

    val topInset = androidx.compose.foundation.layout.WindowInsets.statusBars
        .asPaddingValues().calculateTopPadding()
    val bottomInset = androidx.compose.foundation.layout.WindowInsets.navigationBars
        .asPaddingValues().calculateBottomPadding()

    com.yilai.stuff.core.StuffGlassHost(
        modifier = Modifier.fillMaxSize(),
        overlay = {
            com.yilai.stuff.kit.StuffMiniAppHeader(
                title = detail?.label ?: "App Details",
                onBack = onBack,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    ) { sourceModifier ->
        if (detail == null) return@StuffGlassHost

        val limit = detail.limit
        val historyTotals = detail.sevenDayHistory.map { it.first to it.second.usageMillis }
        val todayDate = historyTotals.lastOrNull()?.first ?: LocalDate.now()

        LazyColumn(
            modifier = sourceModifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = topInset + com.yilai.stuff.kit.stuffHeaderHeight(false) + 8.dp,
                bottom = bottomInset + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // App Identity & Summary
            item(key = "header") {
                Card(
                    shape = com.yilai.stuff.core.StuffRadii.largeShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncAppIcon(detail.packageName, appsProvider, size = 56.dp)
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(detail.label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(
                                detail.packageName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Today: ${TimeUtils.formatDuration(detail.todayUsageMillis)} • ${detail.todayLaunches} opens • 7d avg ${TimeUtils.formatDuration(detail.sevenDayAvgMillis)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // 7-Day Chart
            item(key = "chart") {
                Card(
                    shape = com.yilai.stuff.core.StuffRadii.largeShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Last 7 Days", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(8.dp))
                        WeeklyUsageBarChart(
                            weekTotals = historyTotals,
                            selectedDate = todayDate,
                            onSelectDate = {}
                        )
                    }
                }
            }

            // Daily Limit & Weekend Override
            item(key = "limits") {
                Card(
                    shape = com.yilai.stuff.core.StuffRadii.largeShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Daily Limit", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Weekday / Default Limit", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = if (limit != null && limit.enabled) TimeUtils.formatMinutes(limit.dailyLimitMinutes) else "No limit set",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalButton(onClick = { showDailyLimitPicker = true }) {
                                Text(if (limit != null) "Edit" else "Set Limit")
                            }
                        }

                        if (limit != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Weekend Limit (Sat to Sun)", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = limit.weekendLimitMinutes?.let { TimeUtils.formatMinutes(it) } ?: "Same as weekday",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                FilledTonalButton(onClick = { showWeekendLimitPicker = true }) {
                                    Text(if (limit.weekendLimitMinutes != null) "Edit" else "Set")
                                }
                            }

                            // Per-app strictness override
                            Text("Enforcement Override", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val overrideIdx = when (limit.strictOverride) {
                                null -> 0
                                true -> 1
                                false -> 2
                            }
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                listOf("Default", "Strict", "Gentle").forEachIndexed { idx, labelText ->
                                    SegmentedButton(
                                        selected = overrideIdx == idx,
                                        onClick = {
                                            val next = when (idx) {
                                                1 -> true
                                                2 -> false
                                                else -> null
                                            }
                                            if (next == false) {
                                                requirePinIfProtected { onSaveLimit(limit.copy(strictOverride = false)) }
                                            } else {
                                                onSaveLimit(limit.copy(strictOverride = next))
                                            }
                                        },
                                        shape = SegmentedButtonDefaults.itemShape(idx, 3),
                                        label = { Text(labelText) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Mindful Launch Pause & Exclusions
            item(key = "behavior") {
                Card(
                    shape = com.yilai.stuff.core.StuffRadii.largeShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Mindful Launch Pause", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text(
                                    "Show a 5-second breathing pause & open counter before entering this app.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = limit?.mindfulPauseEnabled == true,
                                onCheckedChange = { enabled ->
                                    val updated = (limit ?: AppLimit(detail.packageName, dailyLimitMinutes = 24 * 60, enabled = false))
                                        .copy(mindfulPauseEnabled = enabled)
                                    if (!enabled) {
                                        requirePinIfProtected { onSaveLimit(updated) }
                                    } else {
                                        onSaveLimit(updated)
                                    }
                                }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Exclude from Daily Total", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text(
                                    "Useful for navigation, calls, or utility apps you don't want counted toward your goal.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = detail.isExcluded,
                                onCheckedChange = { onToggleExcluded(detail.packageName) }
                            )
                        }
                    }
                }
            }

            if (detail.memberGroups.isNotEmpty()) {
                item(key = "groups") {
                    Card(
                        shape = com.yilai.stuff.core.StuffRadii.largeShape,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("App Groups", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(6.dp))
                            detail.memberGroups.forEach { g ->
                                Text(
                                    text = "• ${g.name} (${TimeUtils.formatMinutes(g.dailyLimitMinutes)}/day shared)",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }

        if (showDailyLimitPicker) {
            DurationPickerDialog(
                title = "Daily Limit for ${detail.label}",
                initialMinutes = limit?.dailyLimitMinutes ?: 30,
                allowRemove = limit != null,
                onDismiss = { showDailyLimitPicker = false },
                onRemove = {
                    showDailyLimitPicker = false
                    requirePinIfProtected { onRemoveLimit(detail.packageName) }
                },
                onConfirm = { mins ->
                    showDailyLimitPicker = false
                    val updated = (limit ?: AppLimit(detail.packageName, mins)).copy(dailyLimitMinutes = mins, enabled = true)
                    if (limit != null && mins > limit.dailyLimitMinutes) {
                        requirePinIfProtected { onSaveLimit(updated) }
                    } else {
                        onSaveLimit(updated)
                    }
                }
            )
        }

        if (showWeekendLimitPicker && limit != null) {
            DurationPickerDialog(
                title = "Weekend Limit for ${detail.label}",
                initialMinutes = limit.weekendLimitMinutes ?: limit.dailyLimitMinutes,
                allowRemove = limit.weekendLimitMinutes != null,
                onDismiss = { showWeekendLimitPicker = false },
                onRemove = {
                    showWeekendLimitPicker = false
                    onSaveLimit(limit.copy(weekendLimitMinutes = null))
                },
                onConfirm = { mins ->
                    showWeekendLimitPicker = false
                    val base = limit.weekendLimitMinutes ?: limit.dailyLimitMinutes
                    if (mins > base) {
                        requirePinIfProtected { onSaveLimit(limit.copy(weekendLimitMinutes = mins)) }
                    } else {
                        onSaveLimit(limit.copy(weekendLimitMinutes = mins))
                    }
                }
            )
        }
    }
}
