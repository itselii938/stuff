package com.yilai.ai.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.yilai.ai.bluetooth.LMStudioBleClient
import com.yilai.ai.data.local.LocalEngineState
import com.yilai.ai.ui.theme.StatusConnectingAmber
import com.yilai.ai.ui.theme.StatusDisconnectedGray
import com.yilai.ai.ui.theme.StatusErrorRed
import com.yilai.ai.ui.theme.StatusReadyGreen

@Composable
fun ConnectionStatusPill(
    state: LMStudioBleClient.ConnectionStatus,
    deviceName: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isLocalMode: Boolean = false,
    localEngineState: LocalEngineState = LocalEngineState.Unloaded,
    crashedLocalModelId: String? = null,
) {
    val (dotColor, label, isConnecting) = if (isLocalMode) {
        when {
            crashedLocalModelId != null ->
                Triple(StatusErrorRed, "Safe mode", false)
            localEngineState is LocalEngineState.Loaded ->
                Triple(StatusReadyGreen, localEngineState.displayName.take(12), false)
            localEngineState is LocalEngineState.Loading ->
                Triple(StatusConnectingAmber, "Loading…", true)
            localEngineState is LocalEngineState.Error ->
                Triple(StatusErrorRed, "Model error", false)
            else ->
                Triple(StatusDisconnectedGray, deviceName?.take(12) ?: "Local", false)
        }
    } else {
        val pair = when (state) {
            LMStudioBleClient.ConnectionStatus.READY ->
                StatusReadyGreen to (deviceName?.take(12) ?: "Connected")
            LMStudioBleClient.ConnectionStatus.SCANNING ->
                StatusConnectingAmber to "Scanning…"
            LMStudioBleClient.ConnectionStatus.CONNECTING ->
                StatusConnectingAmber to "Linking…"
            LMStudioBleClient.ConnectionStatus.ERROR ->
                StatusErrorRed to "Retry"
            LMStudioBleClient.ConnectionStatus.DISCONNECTED ->
                StatusDisconnectedGray to "Connect"
        }
        val activeConnecting = (state == LMStudioBleClient.ConnectionStatus.SCANNING) ||
            (state == LMStudioBleClient.ConnectionStatus.CONNECTING)
        Triple(pair.first, pair.second, activeConnecting)
    }

    val transition = rememberInfiniteTransition(label = "connPulse")
    val dotAlpha by transition.animateFloat(
        initialValue = if (isConnecting) 0.35f else 1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Reverse),
        label = "dotAlpha",
    )

    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .clip(CircleShape)
            .clickable { onClick() },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(dotColor.copy(alpha = if (isConnecting) dotAlpha else 1f), CircleShape),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

private fun friendlyHost(name: String?): String {
    if (name.isNullOrBlank()) return "AI service"
    return if (name.contains("cloud.run", ignoreCase = true)) "Stuff Cloud" else name
}

@Composable
fun ConnectionStatusBanner(
    state: LMStudioBleClient.ConnectionStatus,
    deviceName: String?,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (color, label, actionHint) = when (state) {
        LMStudioBleClient.ConnectionStatus.READY ->
            Triple(StatusReadyGreen, friendlyHost(deviceName), "Disconnect")
        LMStudioBleClient.ConnectionStatus.SCANNING ->
            Triple(StatusConnectingAmber, "Looking for a host…", "Retry")
        LMStudioBleClient.ConnectionStatus.CONNECTING ->
            Triple(StatusConnectingAmber, "Connecting…", "Retry")
        LMStudioBleClient.ConnectionStatus.ERROR ->
            Triple(StatusErrorRed, "Can't reach the AI service", "Reconnect")
        LMStudioBleClient.ConnectionStatus.DISCONNECTED ->
            Triple(StatusDisconnectedGray, "Not connected", "Connect")
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onToggle() },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).background(color, CircleShape))
            Spacer(Modifier.width(10.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                actionHint,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
