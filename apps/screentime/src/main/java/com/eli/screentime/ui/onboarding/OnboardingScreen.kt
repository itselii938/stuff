package com.eli.screentime.ui.onboarding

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
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eli.screentime.ui.PermissionStatus

@Composable
fun OnboardingScreen(
    permissions: PermissionStatus,
    onGrantUsage: () -> Unit,
    onGrantAccessibility: () -> Unit,
    onGrantNotifications: () -> Unit,
    onGrantBattery: () -> Unit
) {
    val requiredRemaining = listOf(permissions.hasUsageStats, permissions.hasAccessibilityEnabled).count { !it }
    val statusLine = when (requiredRemaining) {
        0 -> "Required permissions granted."
        1 -> "One permission left."
        else -> "Two permissions to grant."
    }
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Screen Time",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = statusLine,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Stays on this phone. No internet, no accounts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(6.dp))

            PermissionCard(
                icon = Icons.Rounded.QueryStats,
                title = "Usage data",
                badge = "Required",
                description = "Screen time, launches and unlocks per app.",
                granted = permissions.hasUsageStats,
                onAction = onGrantUsage
            )

            PermissionCard(
                icon = Icons.Rounded.AccessibilityNew,
                title = "Accessibility",
                badge = "Required",
                description = "Needed for limits and Focus Mode. On Android 13+, allow restricted settings in App Info.",
                granted = permissions.hasAccessibilityEnabled,
                onAction = onGrantAccessibility
            )

            PermissionCard(
                icon = Icons.Rounded.Notifications,
                title = "Notifications",
                badge = "Recommended",
                description = "Warnings before a limit hits, plus daily goal alerts.",
                granted = permissions.hasNotifications,
                onAction = onGrantNotifications
            )

            PermissionCard(
                icon = Icons.Rounded.BatteryChargingFull,
                title = "Battery",
                badge = "Recommended",
                description = "Keeps Screen Time running in the background.",
                granted = permissions.isIgnoringBatteryOptimizations,
                onAction = onGrantBattery
            )
        }
    }
}

@Composable
private fun PermissionCard(
    icon: ImageVector,
    title: String,
    badge: String,
    description: String,
    granted: Boolean,
    onAction: () -> Unit
) {
    Card(
        shape = com.yilai.stuff.core.StuffRadii.largeShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(com.yilai.stuff.core.StuffRadii.mediumShape)
                        .background(if (granted) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (granted) Icons.Rounded.CheckCircle else icon,
                        contentDescription = null,
                        tint = if (granted) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (granted) "Granted" else badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = when {
                            granted -> MaterialTheme.colorScheme.primary
                            badge == "Required" -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
                if (!granted) {
                    if (badge == "Required") {
                        Button(onClick = onAction) { Text("Grant") }
                    } else {
                        FilledTonalButton(onClick = onAction) { Text("Enable") }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
