package com.yilai.pao.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yilai.pao.data.db.RunEntity
import com.yilai.pao.data.db.RunRepository
import com.yilai.pao.ui.home.RunSummaryRow
import com.yilai.pao.util.WorkoutIntegrityAnalyzer
import com.yilai.stuff.kit.StuffCard
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffSectionLabel
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffStateView
import com.yilai.stuff.kit.StuffType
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

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val dateFormatter = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.UK)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = StuffSpace.gutter,
            end = StuffSpace.gutter,
            top = topInset + StuffSpace.header + StuffSpace.gap,
            bottom = bottomInset + 96.dp
        ),
        verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
    ) {
        if (flaggedRuns.isNotEmpty()) {
            item(key = "flagged") {
                StuffCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(StuffSpace.gap)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(StuffSpace.leading)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${flaggedRuns.size} flagged runs",
                                style = StuffType.body,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Accidental taps or indoor drift",
                                style = StuffType.secondary,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { showBulkDeleteDialog = true }) {
                            Text("Review")
                        }
                    }
                }
            }
        }

        if (runs.isEmpty()) {
            item(key = "empty") {
                StuffStateView(
                    state = StuffScreenState.Empty(
                        glyph = Icons.Rounded.DirectionsRun,
                        message = "No runs yet."
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            item(key = "count") {
                StuffSectionLabel(text = if (runs.size == 1) "1 run" else "${runs.size} runs")
            }
            items(runs, key = { it.id }) { run ->
                RunSummaryRow(
                    run = run,
                    dateFormatted = dateFormatter.format(Date(run.startTimeMillis)),
                    onClick = { onRunClick(run.id) },
                    onDeleteClick = { runToDelete = run },
                    integrityResult = WorkoutIntegrityAnalyzer.analyze(run)
                )
            }
        }
    }

    runToDelete?.let { run ->
        AlertDialog(
            onDismissRequest = { runToDelete = null },
            title = { Text("Delete run?") },
            text = { Text("Deletes the run from ${dateFormatter.format(Date(run.startTimeMillis))}. This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        val id = run.id
                        runToDelete = null
                        scope.launch { runRepository.deleteRunById(id) }
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { runToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showBulkDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showBulkDeleteDialog = false },
            title = { Text("Delete ${flaggedRuns.size} runs?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)) {
                    Text("Flagged as accidental or invalid:")
                    flaggedRuns.forEach { (run, res) ->
                        Text(
                            text = "${dateFormatter.format(Date(run.startTimeMillis))}: ${res.primaryIssue?.title}",
                            style = StuffType.secondary
                        )
                    }
                    Text("This cannot be undone.")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBulkDeleteDialog = false
                        scope.launch {
                            flaggedRuns.forEach { (run, _) ->
                                runRepository.deleteRunById(run.id)
                            }
                        }
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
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