package com.yilai.pao.ui.tracking

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yilai.pao.service.RunTrackingService
import com.yilai.pao.service.TrackingStatus
import com.yilai.pao.ui.components.RouteMapCanvas
import com.yilai.stuff.kit.StuffCard
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffType
import java.util.Locale

@Composable
fun ActiveRunScreen(
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onStopClick: () -> Unit
) {
    val trackingState by RunTrackingService.trackingState.collectAsState()
    var showStopConfirmation by remember { mutableStateOf(false) }
    var showBackGuard by remember { mutableStateOf(false) }

    val isActiveRun = trackingState.status == TrackingStatus.RUNNING || trackingState.status == TrackingStatus.PAUSED
    BackHandler(enabled = isActiveRun) {
        showBackGuard = true
    }

    val durationSec = trackingState.durationMillis / 1000L
    val hours = durationSec / 3600
    val minutes = (durationSec % 3600) / 60
    val seconds = durationSec % 60

    val timeFormatted = if (hours > 0) {
        String.format(Locale.UK, "%02d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.UK, "%02d:%02d", minutes, seconds)
    }

    val distanceKm = String.format(Locale.UK, "%.2f", trackingState.distanceMeters / 1000.0)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = StuffSpace.gutter, vertical = StuffSpace.gap),
        verticalArrangement = Arrangement.spacedBy(StuffSpace.gap),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        RouteMapCanvas(
            points = trackingState.locationPoints,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )

        StuffCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
            ) {
                Text(
                    text = distanceKm,
                    style = StuffType.title.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Kilometres",
                    style = StuffType.secondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(StuffSpace.gap))
                Text(
                    text = timeFormatted,
                    style = StuffType.title.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Duration",
                    style = StuffType.secondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(StuffSpace.gap))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    MetricItem(label = "Pace", value = formatPace(trackingState.currentPaceSecPerKm))
                    MetricItem(label = "Avg pace", value = formatPace(trackingState.avgPaceSecPerKm))
                    MetricItem(label = "Cadence", value = "${trackingState.cadenceSpm} spm")
                    MetricItem(
                        label = "Elevation",
                        value = String.format(Locale.UK, "%.0f m", trackingState.elevationGainMeters)
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (trackingState.status == TrackingStatus.RUNNING) {
                IconButton(
                    onClick = onPauseClick,
                    modifier = Modifier
                        .size(64.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Pause,
                        contentDescription = "Pause",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            } else if (trackingState.status == TrackingStatus.PAUSED) {
                IconButton(
                    onClick = onResumeClick,
                    modifier = Modifier
                        .size(64.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Resume",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Spacer(Modifier.width(32.dp))

            IconButton(
                onClick = { showStopConfirmation = true },
                modifier = Modifier
                    .size(64.dp)
                    .background(MaterialTheme.colorScheme.error, CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Stop,
                    contentDescription = "Stop",
                    tint = MaterialTheme.colorScheme.onError,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }

    if (showBackGuard) {
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { showBackGuard = false },
            title = "Run in progress",
            message = if (trackingState.status == TrackingStatus.RUNNING) {
                "Stay to keep tracking, or finish and save this run before leaving."
            } else {
                "This run is paused. Stay to resume, or finish and save it before leaving."
            },
            primaryLabel = "Stay",
            onPrimaryClick = { showBackGuard = false },
            secondaryLabel = "Finish run",
            onSecondaryClick = {
                showBackGuard = false
                showStopConfirmation = true
            },
        )
    }

    if (showStopConfirmation) {
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { showStopConfirmation = false },
            title = "Finish run?",
            message = "Stops tracking and saves this run to History.",
            primaryLabel = "Finish run",
            destructive = true,
            onPrimaryClick = {
                showStopConfirmation = false
                onStopClick()
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { showStopConfirmation = false },
        )
    }
}

@Composable
fun MetricItem(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = StuffType.secondary,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = StuffType.body.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

private fun formatPace(paceSec: Int): String {
    if (paceSec <= 0) return "--:--"
    return String.format(Locale.UK, "%d:%02d", paceSec / 60, paceSec % 60)
}