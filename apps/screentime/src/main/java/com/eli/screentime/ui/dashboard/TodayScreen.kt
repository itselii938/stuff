package com.eli.screentime.ui.dashboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eli.screentime.data.db.AppUsageSummary
import com.eli.screentime.data.db.TimeUtils
import com.eli.screentime.data.usage.InstalledAppsProvider
import com.eli.screentime.ui.ScreenTimeUiState
import com.eli.screentime.ui.components.AsyncAppIcon
import com.eli.screentime.ui.components.GoalRing
import com.eli.screentime.ui.components.HourlyUsageChart
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
    state: ScreenTimeUiState,
    appsProvider: InstalledAppsProvider,
    onRefresh: () -> Unit,
    onAppClick: (String) -> Unit,
    onStopFocus: () -> Unit,
    onEditDailyGoal: () -> Unit
) {
    val summary = state.todaySummary
    val totalMillis = summary?.totalMillis ?: 0L
    val goalMillis = state.settings.dailyGoalMinutes.coerceAtLeast(1) * 60_000L
    val goalProgress = (totalMillis.toFloat() / goalMillis.toFloat()).coerceIn(0f, 1f)
    val overGoal = totalMillis > goalMillis
    val activeFocus = state.settings.activeFocusSession?.takeIf { it.isActive() }

    val topInset = androidx.compose.foundation.layout.WindowInsets.statusBars
        .asPaddingValues().calculateTopPadding()
    val bottomInset = androidx.compose.foundation.layout.WindowInsets.navigationBars
        .asPaddingValues().calculateBottomPadding()

    if (state.isLoading && summary == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = topInset + 68.dp, start = 20.dp, end = 20.dp)
        ) {
            com.yilai.stuff.kit.StuffSkeletonRows(count = 6)
        }
        return
    }

    if (summary == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = topInset + 68.dp)
        ) {
            com.yilai.stuff.kit.StuffStateView(
                state = com.yilai.stuff.kit.StuffScreenState.Empty(
                    glyph = Icons.Rounded.Timer,
                    message = "No screen time recorded today.",
                    actionLabel = "Refresh",
                    onAction = onRefresh
                ),
                modifier = Modifier.fillMaxSize()
            )
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize()
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = topInset + 68.dp,
                    bottom = bottomInset + 104.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Active Focus banner
                if (activeFocus != null) {
                    item(key = "focus_banner") {
                        Card(
                            shape = com.yilai.stuff.core.StuffRadii.largeShape,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.Bolt,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = activeFocus.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "${TimeUtils.formatDuration(activeFocus.remainingMillis(), includeSecondsWhenShort = true)} remaining",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                                    )
                                }
                                FilledTonalButton(onClick = onStopFocus) {
                                    Text("Stop")
                                }
                            }
                        }
                    }
                }

                // Hero Card: Goal Ring + Delta vs 7-day average
                item(key = "hero") {
                    Card(
                        shape = com.yilai.stuff.core.StuffRadii.largeShape,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onEditDailyGoal)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 22.dp, horizontal = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            GoalRing(
                                progress = goalProgress,
                                overGoal = overGoal,
                                primaryText = TimeUtils.formatDuration(totalMillis),
                                secondaryText = "of ${TimeUtils.formatMinutes(state.settings.dailyGoalMinutes)} goal"
                            )

                            Spacer(modifier = Modifier.height(14.dp))

                            val avg = state.sevenDayAvgMillis
                            if (avg > 0L) {
                                val diffPct = (((totalMillis - avg).toDouble() / avg.toDouble()) * 100.0).roundToInt()
                                val isLower = diffPct <= 0
                                Surface(
                                    shape = com.yilai.stuff.core.StuffRadii.pillShape,
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = if (isLower) Icons.AutoMirrored.Rounded.TrendingDown else Icons.AutoMirrored.Rounded.TrendingUp,
                                            contentDescription = null,
                                            tint = if (isLower) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "${abs(diffPct)}% ${if (isLower) "below" else "above"} 7-day avg (${TimeUtils.formatDuration(avg)})",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = "Tap to adjust daily goal",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }
                }

                // Quick Metrics Row: Unlocks, Opens, Active Limits
                item(key = "metrics") {
                    val activeLimitCount = state.limits.count { it.enabled } + state.groups.count { it.enabled }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StatChipCard(
                            icon = Icons.Rounded.LockOpen,
                            label = "Unlocks",
                            value = summary.unlocks.toString(),
                            modifier = Modifier.weight(1f)
                        )
                        StatChipCard(
                            icon = Icons.AutoMirrored.Rounded.OpenInNew,
                            label = "App Opens",
                            value = summary.totalLaunches.toString(),
                            modifier = Modifier.weight(1f)
                        )
                        StatChipCard(
                            icon = Icons.Rounded.Timer,
                            label = "Active Rules",
                            value = activeLimitCount.toString(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Battery Usage & Foreground / Background Breakdown
                item(key = "battery_fg_bg") {
                    val report = state.batteryReport
                    val fgMs = if (report.totalForegroundMillis > 0L) report.totalForegroundMillis else totalMillis
                    val bgMs = report.totalBackgroundMillis
                    val fgBgSum = (fgMs + bgMs).coerceAtLeast(1L)
                    val fgShare = (fgMs.toFloat() / fgBgSum.toFloat()).coerceIn(0f, 1f)

                    Card(
                        shape = com.yilai.stuff.core.StuffRadii.largeShape,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Battery & Activity Split",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (report.isCharging) {
                                        Icon(
                                            imageVector = Icons.Rounded.Bolt,
                                            contentDescription = "Charging",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                    Text(
                                        text = "${report.batteryPercent}% • ${String.format(java.util.Locale.US, "%.1f°C", report.temperatureC)} • ${report.healthLabel}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text("Foreground", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(TimeUtils.formatDuration(fgMs), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("Background", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(TimeUtils.formatDuration(bgMs), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                }
                            }

                            LinearProgressIndicator(
                                progress = { fgShare },
                                strokeCap = StrokeCap.Round,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(com.yilai.stuff.core.StuffRadii.smallShape)
                            )
                            Text(
                                text = "Foreground ${(fgShare * 100).roundToInt()}% • Background ${((1f - fgShare) * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // 24-Hour Activity Chart
                item(key = "hourly_chart") {
                    Card(
                        shape = com.yilai.stuff.core.StuffRadii.largeShape,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        )
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Today's Activity",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Tap a bar for hour total",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            HourlyUsageChart(hourlyMillis = summary.hourlyMillis)
                        }
                    }
                }

                // Apps Today Header
                item(key = "apps_header") {
                    Text(
                        text = "Apps Used Today",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                val apps = summary.apps
                if (apps.isEmpty()) {
                    item(key = "empty_apps") {
                        Card(
                            shape = com.yilai.stuff.core.StuffRadii.largeShape,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                        ) {
                            Text(
                                text = "No activity today.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(20.dp)
                            )
                        }
                    }
                } else {
                    items(apps, key = { it.packageName }) { appItem ->
                        AppUsageRowCard(
                            item = appItem,
                            appsProvider = appsProvider,
                            onClick = { onAppClick(appItem.packageName) }
                        )
                    }
                }

                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun StatChipCard(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Card(
        shape = com.yilai.stuff.core.StuffRadii.largeShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 14.dp, horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun AppUsageRowCard(
    item: AppUsageSummary,
    appsProvider: InstalledAppsProvider,
    onClick: () -> Unit
) {
    Card(
        shape = com.yilai.stuff.core.StuffRadii.largeShape,
        colors = CardDefaults.cardColors(
            containerColor = if (item.isBlockedNow) {
                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncAppIcon(item.packageName, appsProvider, size = 44.dp)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = TimeUtils.formatDuration(item.usageMillis),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (item.isBlockedNow) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.launches > 0) {
                        Text(
                            text = "${item.launches} ${if (item.launches == 1) "open" else "opens"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (item.limitMinutes != null) {
                        Text(
                            text = "• Limit ${TimeUtils.formatMinutes(item.limitMinutes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else if (item.groupName != null && item.groupLimitMinutes != null) {
                        Text(
                            text = "• ${item.groupName} (${TimeUtils.formatMinutes(item.groupLimitMinutes)})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                    if (item.isExcluded) {
                        Text(
                            text = "• Excluded",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (item.isBlockedNow) {
                        Icon(
                            imageVector = Icons.Rounded.Block,
                            contentDescription = "Blocked",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                val activeLimitMin = item.limitMinutes ?: item.groupLimitMinutes
                if (activeLimitMin != null && activeLimitMin > 0) {
                    val numerator = if (item.limitMinutes != null) item.usageMillis else item.groupUsageMillis
                    val ratio = (numerator.toFloat() / (activeLimitMin * 60_000f)).coerceIn(0f, 1f)
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(com.yilai.stuff.core.StuffRadii.pillShape),
                        color = if (ratio >= 0.95f || item.isBlockedNow) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        strokeCap = StrokeCap.Round
                    )
                }
            }
        }
    }
}
