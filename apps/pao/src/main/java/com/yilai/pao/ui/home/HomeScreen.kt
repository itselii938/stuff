package com.yilai.pao.ui.home

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yilai.pao.data.db.RunEntity
import com.yilai.pao.data.db.RunRepository
import com.yilai.pao.data.repository.InsightsRepository
import com.yilai.pao.ui.components.MarkdownText
import com.yilai.pao.util.WorkoutIntegrityAnalyzer
import com.yilai.pao.util.WorkoutIntegrityResult
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffCard
import com.yilai.stuff.kit.StuffListRow
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffSectionLabel
import com.yilai.stuff.kit.StuffSkeletonRows
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffStateView
import com.yilai.stuff.kit.StuffType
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
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var locationDenied by remember { mutableStateOf(!hasFineLocation(context)) }
    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ -> locationDenied = !hasFineLocation(context) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                locationDenied = !hasFineLocation(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var historyInsightText by remember { mutableStateOf<String?>(null) }
    var isGeneratingInsights by remember { mutableStateOf(false) }
    var insightError by remember { mutableStateOf<String?>(null) }
    var runToDelete by remember { mutableStateOf<RunEntity?>(null) }

    val totalDistanceMeters = runs.sumOf { it.distanceMeters }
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
        verticalArrangement = Arrangement.spacedBy(StuffSpace.gap)
    ) {
        item(key = "stats") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(StuffSpace.gap)
            ) {
                StatCard(
                    label = "Total distance",
                    value = String.format(Locale.UK, "%.1f km", totalDistanceMeters / 1000.0),
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    label = "Total runs",
                    value = "${runs.size}",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item(key = "start") {
            Button(
                onClick = onStartRunClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = StuffRadii.pillShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(StuffSpace.gapTight))
                Text(text = "Start run", style = StuffType.body, fontWeight = FontWeight.SemiBold)
            }
        }

        if (locationDenied) {
            item(key = "denied") {
                StuffStateView(
                    state = StuffScreenState.Denied(
                        message = "Location is off. Run tracking needs it to record a route.",
                        onGrant = {
                            locationLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    compact = true
                )
            }
        }

        item(key = "trends") {
            StuffCard {
                Text(
                    text = "Training trends",
                    style = StuffType.body,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                when {
                    historyInsightText != null -> MarkdownText(markdown = historyInsightText!!)
                    isGeneratingInsights -> StuffSkeletonRows(count = 3)
                    else -> Text(
                        text = "Based on your recent runs.",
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
                                    insightError = if (!isOnline(context)) "You're offline. Insights need a connection." else err.localizedMessage ?: "Could not read your runs."
                                }
                            }
                        },
                        shape = StuffRadii.pillShape
                    ) {
                        Text(
                            text = if (historyInsightText == null) "Analyse" else "Refresh",
                            style = StuffType.secondary
                        )
                    }
                }
            }
        }

        item(key = "recent_label") {
            StuffSectionLabel(text = "Recent runs")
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
            items(runs.take(5), key = { it.id }) { run ->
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
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    StuffCard(modifier = modifier) {
        Text(
            text = label,
            style = StuffType.secondary,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = StuffType.title.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun RunSummaryRow(
    run: RunEntity,
    dateFormatted: String,
    onClick: () -> Unit,
    onDeleteClick: (() -> Unit)? = null,
    integrityResult: WorkoutIntegrityResult? = null
) {
    val durationSec = run.durationMillis / 1000L
    val durationStr = String.format(Locale.UK, "%02d:%02d", durationSec / 60, durationSec % 60)
    val subtitle = String.format(
        Locale.UK,
        "%.2f km · %s · %s",
        run.distanceMeters / 1000.0,
        durationStr,
        formatPace(run.avgPaceSecPerKm)
    )

    StuffListRow(
        title = dateFormatted,
        subtitle = subtitle,
        leading = {
            Icon(
                imageVector = Icons.Rounded.DirectionsRun,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(StuffSpace.leading)
            )
        },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (integrityResult != null && !integrityResult.isValid) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = "Suspected accidental run",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (onDeleteClick != null) {
                    IconButton(onClick = onDeleteClick) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = "Delete run",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        },
        onClick = onClick
    )
}

private fun hasFineLocation(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

private fun isOnline(context: Context): Boolean = runCatching {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return@runCatching false
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return@runCatching false
    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}.getOrDefault(false)

private fun formatPace(paceSec: Int): String {
    if (paceSec <= 0) return "--:--"
    return String.format(Locale.UK, "%d:%02d /km", paceSec / 60, paceSec % 60)
}