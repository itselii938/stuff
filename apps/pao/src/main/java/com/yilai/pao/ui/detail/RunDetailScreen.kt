package com.yilai.pao.ui.detail

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yilai.pao.data.db.RunRepository
import com.yilai.pao.data.repository.InsightsRepository
import com.yilai.pao.ui.components.MarkdownText
import com.yilai.pao.ui.components.RouteMapCanvas
import com.yilai.pao.util.RunDataTrimmer
import com.yilai.pao.util.WorkoutIntegrityAnalyzer
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffCard
import com.yilai.stuff.kit.StuffMiniAppHeader
import com.yilai.stuff.kit.StuffSectionLabel
import com.yilai.stuff.kit.StuffSkeletonRows
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RunDetailScreen(
    runId: Long,
    runRepository: RunRepository,
    insightsRepository: InsightsRepository,
    onBackClick: () -> Unit
) {
    val runState by runRepository.getRunByIdFlow(runId).collectAsState(initial = null)
    val pointsState by runRepository.getLocationPointsForRunFlow(runId).collectAsState(initial = emptyList())

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var isGeneratingInsights by remember { mutableStateOf(false) }
    var insightError by remember { mutableStateOf<String?>(null) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var trimNotice by remember { mutableStateOf<String?>(null) }

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val dateFormatter = SimpleDateFormat("EEEE d MMM yyyy, HH:mm", Locale.UK)

    StuffGlassHost(
        modifier = Modifier.fillMaxSize(),
        overlay = {
            StuffMiniAppHeader(
                title = "Run details",
                onBack = onBackClick,
                modifier = Modifier.align(Alignment.TopCenter),
                actions = {
                    StuffGlassIconButton(
                        icon = Icons.Rounded.Delete,
                        contentDescription = "Delete run",
                        onClick = { showDeleteDialog = true },
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            )
        }
    ) { sourceModifier ->
        val run = runState
        if (run == null) {
            Column(
                modifier = sourceModifier
                    .fillMaxSize()
                    .padding(
                        start = StuffSpace.gutter,
                        end = StuffSpace.gutter,
                        top = topInset + StuffSpace.header + StuffSpace.gap
                    )
            ) {
                StuffSkeletonRows(count = 4)
            }
            return@StuffGlassHost
        }

        val integrityResult = remember(run, pointsState) {
            WorkoutIntegrityAnalyzer.analyze(run, pointsState)
        }

        val durationSec = run.durationMillis / 1000L
        val durationStr = String.format(Locale.UK, "%02d:%02d", durationSec / 60, durationSec % 60)

        LazyColumn(
            modifier = sourceModifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = StuffSpace.gutter,
                end = StuffSpace.gutter,
                top = topInset + StuffSpace.header + StuffSpace.gap,
                bottom = bottomInset + 96.dp
            ),
            verticalArrangement = Arrangement.spacedBy(StuffSpace.gap)
        ) {
            item(key = "date") {
                Text(
                    text = dateFormatter.format(Date(run.startTimeMillis)),
                    style = StuffType.secondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!integrityResult.isValid) {
                item(key = "warning") {
                    StuffCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(StuffSpace.leading)
                            )
                            Text(
                                text = "Suspected accidental run",
                                style = StuffType.body,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = "${integrityResult.primaryIssue?.title}: ${integrityResult.details}",
                            style = StuffType.secondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = { showDeleteDialog = true }) {
                                Text("Delete run", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            item(key = "metrics") {
                StuffCard {
                    Text(
                        text = String.format(Locale.UK, "%.2f km", run.distanceMeters / 1000.0),
                        style = StuffType.title.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(modifier = Modifier.fillMaxWidth()) {
                        DetailStatItem("Duration", durationStr, Modifier.weight(1f))
                        DetailStatItem("Avg pace", formatPace(run.avgPaceSecPerKm), Modifier.weight(1f))
                        DetailStatItem("Calories", "${run.caloriesBurned} kcal", Modifier.weight(1f))
                    }
                    Row(modifier = Modifier.fillMaxWidth()) {
                        DetailStatItem("Steps", "${run.totalSteps}", Modifier.weight(1f))
                        DetailStatItem("Avg cadence", "${run.avgCadenceSpm} spm", Modifier.weight(1f))
                        DetailStatItem(
                            "Elevation gain",
                            String.format(Locale.UK, "%.0f m", run.elevationGainMeters),
                            Modifier.weight(1f)
                        )
                    }
                }
            }

            item(key = "route") {
                Column(verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)) {
                    StuffSectionLabel(text = "Route")
                    RouteMapCanvas(
                        points = pointsState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(240.dp)
                    )
                }
            }

            item(key = "trim") {
                StuffCard {
                    Text(
                        text = "Trim stationary buffer",
                        style = StuffType.body,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = trimNotice ?: "Removes stationary time at the start and end of the route.",
                        style = StuffType.secondary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        OutlinedButton(
                            onClick = {
                                val trimmedResult = RunDataTrimmer.trimStationaryBuffers(run, pointsState)
                                if (trimmedResult.startPointsTrimmedCount > 0 || trimmedResult.endPointsTrimmedCount > 0) {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            runRepository.updateRunAndTrimmedPoints(
                                                trimmedResult.updatedRun.copy(id = run.id),
                                                trimmedResult.trimmedPoints
                                            )
                                        }
                                        trimNotice = "Trimmed ${trimmedResult.startPointsTrimmedCount} start and ${trimmedResult.endPointsTrimmedCount} end points."
                                    }
                                } else {
                                    trimNotice = "No stationary buffer to trim."
                                }
                            },
                            shape = StuffRadii.pillShape
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCut,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Trim", style = StuffType.secondary)
                        }
                    }
                }
            }

            item(key = "insights") {
                StuffCard {
                    Text(
                        text = "Coach insights",
                        style = StuffType.body,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!run.aiInsightsText.isNullOrBlank()) {
                        MarkdownText(markdown = run.aiInsightsText)
                    } else if (isGeneratingInsights) {
                        StuffSkeletonRows(count = 3)
                    } else {
                        Text(
                            text = "Uses your DeepSeek key from Settings.",
                            style = StuffType.secondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (insightError != null) {
                        Text(
                            text = insightError!!,
                            style = StuffType.secondary,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Button(
                            onClick = {
                                isGeneratingInsights = true
                                insightError = null
                                val forceRefresh = !run.aiInsightsText.isNullOrBlank()
                                scope.launch {
                                    val result = insightsRepository.generateSingleRunInsight(runId, forceRefresh = forceRefresh)
                                    isGeneratingInsights = false
                                    result.onFailure { err ->
                                        insightError = if (!isOnline(context)) "You're offline. Insights need a connection." else err.localizedMessage ?: "Could not generate insights."
                                    }
                                }
                            },
                            shape = StuffRadii.pillShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Text(
                                text = if (run.aiInsightsText.isNullOrBlank()) "Generate" else "Regenerate",
                                style = StuffType.secondary
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDeleteDialog) {
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { showDeleteDialog = false },
            title = "Delete run?",
            message = "This run is deleted from History. This cannot be undone.",
            primaryLabel = "Delete",
            destructive = true,
            onPrimaryClick = {
                showDeleteDialog = false
                scope.launch {
                    runRepository.deleteRunById(runId)
                    onBackClick()
                }
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { showDeleteDialog = false },
        )
    }
}

@Composable
fun DetailStatItem(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = StuffType.secondary,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Text(
            text = value,
            style = StuffType.body.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}

private fun isOnline(context: Context): Boolean = runCatching {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return@runCatching false
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return@runCatching false
    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}.getOrDefault(false)

private fun formatPace(paceSec: Int): String {
    if (paceSec <= 0) return "--:--"
    return String.format(Locale.UK, "%d:%02d /km", paceSec / 60, paceSec % 60)
}