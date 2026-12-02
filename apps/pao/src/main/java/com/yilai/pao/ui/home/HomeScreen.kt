package com.yilai.pao.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yilai.pao.data.db.RunEntity
import com.yilai.pao.data.db.RunRepository
import com.yilai.pao.data.repository.InsightsRepository
import com.yilai.pao.ui.components.MarkdownText
import com.yilai.pao.util.WorkoutIntegrityAnalyzer
import com.yilai.pao.util.WorkoutIntegrityResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    runsFlow: Flow<List<RunEntity>>,
    runRepository: RunRepository,
    insightsRepository: InsightsRepository,
    onStartRunClick: () -> Unit,
    onRunClick: (Long) -> Unit
) {
    val runs by runsFlow.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    var historyInsightText by remember { mutableStateOf<String?>(null) }
    var isGeneratingInsights by remember { mutableStateOf(false) }
    var insightError by remember { mutableStateOf<String?>(null) }
    var runToDelete by remember { mutableStateOf<RunEntity?>(null) }

    val totalDistanceMeters = runs.sumOf { it.distanceMeters }

    val dateFormatter = SimpleDateFormat("d MMM yyyy", Locale.UK)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.statusBars)
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header Banner
        Text(
            text = "Welcome back",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )

        // Quick Stats Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(
                modifier = Modifier.weight(1f),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(text = "Total Distance", style = MaterialTheme.typography.labelMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = String.format("%.1f km", totalDistanceMeters / 1000.0),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Card(
                modifier = Modifier.weight(1f),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(text = "Total Runs", style = MaterialTheme.typography.labelMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${runs.size}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Start Workout Action Button
        Button(
            onClick = onStartRunClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
        ) {
            Icon(Icons.Default.PlayArrow, contentDescription = "Start", modifier = Modifier.size(32.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = "Start run", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }

        // Training trends card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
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
                            contentDescription = "AI Coach",
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Training trends",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (historyInsightText != null) {
                    MarkdownText(
                        markdown = historyInsightText!!
                    )
                } else if (isGeneratingInsights) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(vertical = 12.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(text = "Reading your runs...")
                    }
                } else {
                    Text(
                        text = "Progression and recovery, based on your recent runs.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                if (insightError != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = insightError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedButton(
                    onClick = {
                        isGeneratingInsights = true
                        insightError = null
                        scope.launch {
                            val result = insightsRepository.generateHistoryTrendsInsight()
                            isGeneratingInsights = false
                            result.onSuccess { text ->
                                historyInsightText = text
                            }.onFailure { err ->
                                insightError = err.localizedMessage ?: "Could not read your runs"
                            }
                        }
                    },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(if (historyInsightText == null) "Analyse" else "Refresh")
                }
            }
        }

        // Recent Runs List Header
        Text(
            text = "Recent Workouts",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )

        if (runs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No runs.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.Gray
                )
            }
        } else {
            runs.take(5).forEach { run ->
                val integrityResult = WorkoutIntegrityAnalyzer.analyze(run)
                RunSummaryCard(
                    run = run,
                    dateFormatted = dateFormatter.format(Date(run.startTimeMillis)),
                    onClick = { onRunClick(run.id) },
                    onDeleteClick = { runToDelete = run },
                    integrityResult = integrityResult
                )
            }
        }
    }

    // Single Run Delete Confirmation Dialog
    runToDelete?.let { run ->
        AlertDialog(
            onDismissRequest = { runToDelete = null },
            title = { Text("Delete Workout?") },
            text = { Text("Are you sure you want to delete this workout from ${dateFormatter.format(Date(run.startTimeMillis))}?") },
            confirmButton = {
                Button(
                    onClick = {
                        val id = run.id
                        runToDelete = null
                        scope.launch {
                            runRepository.deleteRunById(id)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { runToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun RunSummaryCard(
    run: RunEntity,
    dateFormatted: String,
    onClick: () -> Unit,
    onDeleteClick: (() -> Unit)? = null,
    integrityResult: WorkoutIntegrityResult? = null
) {
    val durationSec = run.durationMillis / 1000L
    val min = durationSec / 60
    val sec = durationSec % 60
    val durationStr = String.format("%02d:%02d", min, sec)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.DirectionsRun,
                        contentDescription = "Run",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = dateFormatted, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)

                    if (integrityResult != null && !integrityResult.isValid) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            Icons.Default.Warning,
                            contentDescription = "Accidental Run Warning",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = "Suspected Erroneous",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = String.format("%.2f km", run.distanceMeters / 1000.0),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(horizontalAlignment = Alignment.End) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Timer,
                            contentDescription = "Duration",
                            tint = Color.Gray,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = durationStr, style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = formatPace(run.avgPaceSecPerKm),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (onDeleteClick != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    IconButton(onClick = onDeleteClick) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Delete Run",
                            tint = Color.Gray,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun formatPace(paceSec: Int): String {
    if (paceSec <= 0) return "--:--"
    val min = paceSec / 60
    val sec = paceSec % 60
    return String.format("%d:%02d /km", min, sec)
}
