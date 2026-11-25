package com.yilai.pao.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yilai.pao.data.db.RunRepository
import com.yilai.pao.data.repository.InsightsRepository
import com.yilai.pao.ui.components.MarkdownText
import com.yilai.pao.ui.components.RouteMapCanvas
import com.yilai.pao.util.RunDataTrimmer
import com.yilai.pao.util.WorkoutIntegrityAnalyzer
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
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
    var isGeneratingInsights by remember { mutableStateOf(false) }
    var insightError by remember { mutableStateOf<String?>(null) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var trimNotice by remember { mutableStateOf<String?>(null) }

    val dateFormatter = SimpleDateFormat("EEEE, d MMM yyyy HH:mm", Locale.UK)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Run Details") },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showDeleteDialog = true }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete Run", tint = MaterialTheme.colorScheme.error)
                    }
                }
            )
        }
    ) { innerPadding ->
        val run = runState
        if (run == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        val integrityResult = remember(run, pointsState) {
            WorkoutIntegrityAnalyzer.analyze(run, pointsState)
        }

        val durationSec = run.durationMillis / 1000L
        val min = durationSec / 60
        val sec = durationSec % 60
        val durationStr = String.format("%02d:%02d", min, sec)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Date Title
            Text(
                text = dateFormatter.format(Date(run.startTimeMillis)),
                style = MaterialTheme.typography.titleMedium,
                color = Color.Gray
            )

            // Non-Genuine / Anomaly Warning Banner
            if (!integrityResult.isValid) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Warning,
                                contentDescription = "Warning",
                                tint = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Suspected Accidental / Erroneous Workout",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${integrityResult.primaryIssue?.title}: ${integrityResult.details}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = {
                                scope.launch {
                                    runRepository.deleteRunById(runId)
                                    onBackClick()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Delete Erroneous Workout")
                        }
                    }
                }
            }

            // Primary Metrics Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = String.format("%.2f km", run.distanceMeters / 1000.0),
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        DetailStatItem("Duration", durationStr)
                        DetailStatItem("Avg Pace", formatPace(run.avgPaceSecPerKm))
                        DetailStatItem("Calories", "${run.caloriesBurned} kcal")
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        DetailStatItem("Steps", "${run.totalSteps}")
                        DetailStatItem("Avg Cadence", "${run.avgCadenceSpm} spm")
                        DetailStatItem("Elevation Gain", String.format("%.0fm", run.elevationGainMeters))
                    }
                }
            }

            // Route Canvas Map
            Text(
                text = "GPS Route Map",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            RouteMapCanvas(
                points = pointsState,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp)
            )

            // Manual Trim Stationary Buffer Action
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Stationary Delay Cleanup",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = trimNotice ?: "Trim pocket-handling stationary buffers at start/end.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.Gray
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            val trimmedResult = RunDataTrimmer.trimStationaryBuffers(run, pointsState)
                            if (trimmedResult.startPointsTrimmedCount > 0 || trimmedResult.endPointsTrimmedCount > 0) {
                                scope.launch {
                                    runRepository.insertRun(trimmedResult.updatedRun)
                                    trimNotice = "Trimmed ${trimmedResult.startPointsTrimmedCount} start & ${trimmedResult.endPointsTrimmedCount} end points."
                                }
                            } else {
                                trimNotice = "No stationary buffer detected to trim."
                            }
                        }
                    ) {
                        Icon(Icons.Default.ContentCut, contentDescription = "Trim", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Trim Buffers")
                    }
                }
            }

            // DeepSeek AI Insights Card with Native Compose Markdown Rendering
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.AutoAwesome,
                                contentDescription = "DeepSeek AI Insights",
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "DeepSeek AI Coach Insights",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    if (!run.aiInsightsText.isNullOrBlank()) {
                        MarkdownText(
                            markdown = run.aiInsightsText
                        )
                    } else if (isGeneratingInsights) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(text = "DeepSeek AI is analyzing your run metrics...")
                        }
                    } else {
                        Text(
                            text = "Generate deep AI insights about your pace, efficiency, effort breakdown, and personalized recovery advice.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.Gray
                        )
                    }

                    if (insightError != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = insightError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Button(
                        onClick = {
                            isGeneratingInsights = true
                            insightError = null
                            scope.launch {
                                val result = insightsRepository.generateSingleRunInsight(runId)
                                isGeneratingInsights = false
                                result.onFailure { err ->
                                    insightError = err.localizedMessage ?: "Failed to generate AI insights"
                                }
                            }
                        },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text(if (run.aiInsightsText.isNullOrBlank()) "Generate AI Insights" else "Regenerate Insights")
                    }
                }
            }
        }

        // Delete Confirmation Dialog
        if (showDeleteDialog) {
            AlertDialog(
                onDismissRequest = { showDeleteDialog = false },
                title = { Text("Delete Workout?") },
                text = { Text("Are you sure you want to delete this workout? This action cannot be undone.") },
                confirmButton = {
                    Button(
                        onClick = {
                            showDeleteDialog = false
                            scope.launch {
                                runRepository.deleteRunById(runId)
                                onBackClick()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("Delete")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteDialog = false }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}

@Composable
fun DetailStatItem(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = Color.Gray)
        Spacer(modifier = Modifier.height(2.dp))
        Text(text = value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
    }
}

private fun formatPace(paceSec: Int): String {
    if (paceSec <= 0) return "--:--"
    val min = paceSec / 60
    val sec = paceSec % 60
    return String.format("%d:%02d /km", min, sec)
}
