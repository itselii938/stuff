package com.eli.screentime.ui.history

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eli.screentime.data.db.TimeUtils
import com.eli.screentime.data.usage.InstalledAppsProvider
import com.eli.screentime.ui.ScreenTimeUiState
import com.eli.screentime.ui.components.HourlyUsageChart
import com.eli.screentime.ui.components.ThirtyDayTrendChart
import com.eli.screentime.ui.components.WeeklyUsageBarChart
import com.eli.screentime.ui.dashboard.AppUsageRowCard
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private const val MAX_WEEKS = 12

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    state: ScreenTimeUiState,
    appsProvider: InstalledAppsProvider,
    onSelectWeekOffset: (Int) -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onAppClick: (String) -> Unit
) {
    var mode by remember { mutableIntStateOf(0) } // 0 = Weekly, 1 = 30-Day Trend
    val pagerState = rememberPagerState(
        initialPage = MAX_WEEKS - 1 - state.selectedWeekOffset.coerceIn(0, MAX_WEEKS - 1),
        pageCount = { MAX_WEEKS }
    )
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(pagerState.currentPage) {
        val offset = (MAX_WEEKS - 1 - pagerState.currentPage).coerceIn(0, MAX_WEEKS - 1)
        if (offset != state.selectedWeekOffset) {
            onSelectWeekOffset(offset)
        }
    }

    val rangeFmt = remember { DateTimeFormatter.ofPattern("MMM d") }
    val fullDateFmt = remember { DateTimeFormatter.ofPattern("EEE, MMM d") }
    val weekStart = state.selectedWeekStart
    val weekEnd = weekStart.plusDays(6)
    val weekHeader = when (state.selectedWeekOffset) {
        0 -> "This Week (${weekStart.format(rangeFmt)}  to  ${weekEnd.format(rangeFmt)})"
        1 -> "Last Week (${weekStart.format(rangeFmt)}  to  ${weekEnd.format(rangeFmt)})"
        else -> "${weekStart.format(rangeFmt)} to ${weekEnd.format(rangeFmt)}"
    }

    val daySummary = state.selectedHistoryDaySummary

    val topInset = androidx.compose.foundation.layout.WindowInsets.statusBars
        .asPaddingValues().calculateTopPadding()
    val bottomInset = androidx.compose.foundation.layout.WindowInsets.navigationBars
        .asPaddingValues().calculateBottomPadding()

    Box(modifier = Modifier.fillMaxSize()) {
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
            item(key = "mode_switch") {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = mode == 0,
                        onClick = { mode = 0 },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                        label = { Text("Weekly") }
                    )
                    SegmentedButton(
                        selected = mode == 1,
                        onClick = { mode = 1 },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                        label = { Text("30-Day Trend") }
                    )
                }
            }

            if (mode == 0) {
                item(key = "week_card") {
                    Card(
                        shape = com.yilai.stuff.core.StuffRadii.largeShape,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                IconButton(
                                    onClick = {
                                        val prev = (pagerState.currentPage - 1).coerceAtLeast(0)
                                        coroutineScope.launch { pagerState.animateScrollToPage(prev) }
                                    },
                                    enabled = pagerState.currentPage > 0
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Previous week")
                                }

                                Text(
                                    text = weekHeader,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )

                                IconButton(
                                    onClick = {
                                        val next = (pagerState.currentPage + 1).coerceAtMost(MAX_WEEKS - 1)
                                        coroutineScope.launch { pagerState.animateScrollToPage(next) }
                                    },
                                    enabled = pagerState.currentPage < MAX_WEEKS - 1
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Next week")
                                }
                            }

                            HorizontalPager(
                                state = pagerState,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                WeeklyUsageBarChart(
                                    weekTotals = state.selectedWeekTotals,
                                    selectedDate = state.selectedHistoryDate,
                                    onSelectDate = onSelectDate,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                item(key = "trend_30_card") {
                    val nonZero = state.thirtyDayTotals.map { it.second }.filter { it > 0L }
                    val avg30 = if (nonZero.isEmpty()) 0L else nonZero.sum() / nonZero.size
                    val total30 = state.thirtyDayTotals.sumOf { it.second }
                    Card(
                        shape = com.yilai.stuff.core.StuffRadii.largeShape,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "Last 30 Days",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Daily avg ${TimeUtils.formatDuration(avg30)} • Total ${TimeUtils.formatDuration(total30)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            ThirtyDayTrendChart(dailyTotals = state.thirtyDayTotals)
                        }
                    }
                }
            }

            // Selected Day Breakdown
            if (daySummary != null) {
                item(key = "selected_day_header") {
                    Card(
                        shape = com.yilai.stuff.core.StuffRadii.largeShape,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = daySummary.date.format(fullDateFmt),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = TimeUtils.formatDuration(daySummary.totalMillis),
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "${daySummary.unlocks} unlocks",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "${daySummary.totalLaunches} opens",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (daySummary.hourlyMillis.any { it > 0L }) {
                                Spacer(modifier = Modifier.height(12.dp))
                                HourlyUsageChart(hourlyMillis = daySummary.hourlyMillis)
                            }
                        }
                    }
                }

                item(key = "day_apps_title") {
                    Text(
                        text = "Apps on ${daySummary.date.format(fullDateFmt)}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (daySummary.apps.isEmpty()) {
                    item(key = "empty_day") {
                        Text(
                            text = "No usage data recorded for this day.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                } else {
                    items(daySummary.apps, key = { "${daySummary.dayKey}_${it.packageName}" }) { appItem ->
                        AppUsageRowCard(
                            item = appItem,
                            appsProvider = appsProvider,
                            onClick = { onAppClick(appItem.packageName) }
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}
