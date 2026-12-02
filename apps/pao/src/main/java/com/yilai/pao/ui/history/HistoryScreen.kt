package com.yilai.pao.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.yilai.pao.data.db.RunEntity
import com.yilai.pao.data.db.RunRepository
import com.yilai.pao.ui.home.RunSummaryCard
import com.yilai.pao.util.WorkoutIntegrityAnalyzer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    runsFlow: Flow<List<RunEntity>>,
    runRepository: RunRepository,
    onRunClick: (Long) -> Unit
) {
    val runs by runsFlow.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    var runToDelete by remember { mutableStateOf<RunEntity?>(null) }
    var showBulkDeleteDialog by remember { mutableStateOf(false) }

    val flaggedRuns = remember(runs) {
        WorkoutIntegrityAnalyzer.getFlaggedRuns(runs)
    }

    val dateFormatter = SimpleDateFormat("EEE, d MMM yyyy HH:mm", Locale.UK)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(16.dp)
    ) {
        Text(
            text = "Run History 📜",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = "${runs.size} recorded runs",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.Gray
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Bulk Cleanup Banner for Suspected Invalid Runs
        if (flaggedRuns.isNotEmpty()) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            Icons.Default.Warning,
                            contentDescription = "Warning",
                            tint = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Found ${flaggedRuns.size} Suspected Invalid Runs",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                text = "Accidental taps or indoor static drift",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }

                    Button(
                        onClick = { showBulkDeleteDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("Clean Up")
                    }
                }
            }
        }

        if (runs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No workouts.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.Gray
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 112.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(runs, key = { it.id }) { run ->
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

    // Bulk Delete Confirmation Dialog
    if (showBulkDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showBulkDeleteDialog = false },
            title = { Text("Delete ${flaggedRuns.size} Erroneous Workouts?") },
            text = {
                Column {
                    Text("The following workouts were detected as accidental or non-genuine:")
                    Spacer(modifier = Modifier.height(8.dp))
                    flaggedRuns.forEach { (run, res) ->
                        Text(
                            text = "• ${dateFormatter.format(Date(run.startTimeMillis))}: ${res.primaryIssue?.title}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showBulkDeleteDialog = false
                        scope.launch {
                            flaggedRuns.forEach { (run, _) ->
                                runRepository.deleteRunById(run.id)
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete All (${flaggedRuns.size})")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDeleteDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
