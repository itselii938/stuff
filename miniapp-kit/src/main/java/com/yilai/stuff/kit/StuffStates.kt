package com.yilai.stuff.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yilai.stuff.core.StuffRadii

/**
 * The five states, shared. Every mini-app has to be able to show all of them:
 * empty, loading, error, offline, denied. An app missing one is unfinished.
 */
sealed interface StuffScreenState {
    data object Ready : StuffScreenState
    data object Loading : StuffScreenState

    data class Empty(
        val glyph: ImageVector,
        val message: String,
        val actionLabel: String? = null,
        val onAction: (() -> Unit)? = null
    ) : StuffScreenState

    data class Error(
        val message: String,
        val onRetry: () -> Unit
    ) : StuffScreenState

    data class Denied(
        val message: String,
        val onGrant: () -> Unit,
        val onNotNow: (() -> Unit)? = null,
        val actionLabel: String = "Grant"
    ) : StuffScreenState
}

/**
 * Renders one of the states. [compact] is for a state that lives inside a list instead of taking
 * the whole screen: same tone, less air.
 */
@Composable
fun StuffStateView(
    state: StuffScreenState,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    if (state is StuffScreenState.Denied && compact) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .clip(StuffRadii.largeShape)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .border(StuffSpace.hairline, stuffHairline(), StuffRadii.largeShape)
                .padding(horizontal = StuffSpace.gutterTight, vertical = StuffSpace.gap),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(StuffSpace.gap)
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = com.yilai.stuff.core.rememberImmersed(state.message),
                    style = StuffType.secondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = state.onGrant) {
                Text(state.actionLabel, style = StuffType.secondary, color = MaterialTheme.colorScheme.primary)
            }
            if (state.onNotNow != null) {
                TextButton(onClick = state.onNotNow) {
                    Text("Not now", style = StuffType.secondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        return
    }

    val glyph: ImageVector
    val message: String
    val actionLabel: String?
    val action: (() -> Unit)?
    when (state) {
        is StuffScreenState.Empty -> {
            glyph = state.glyph
            message = state.message
            actionLabel = state.actionLabel
            action = state.onAction
        }
        is StuffScreenState.Error -> {
            glyph = androidx.compose.material.icons.Icons.Rounded.CloudOff
            message = state.message
            actionLabel = "Retry"
            action = state.onRetry
        }
        is StuffScreenState.Denied -> {
            glyph = androidx.compose.material.icons.Icons.Rounded.Lock
            message = state.message
            actionLabel = state.actionLabel
            action = state.onGrant
        }
        else -> return
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = StuffSpace.gutter, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = glyph,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(28.dp)
        )
        Spacer(Modifier.height(StuffSpace.gap))
        Text(
            text = com.yilai.stuff.core.rememberImmersed(message),
            style = StuffType.secondary,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null && action != null) {
            Spacer(Modifier.height(StuffSpace.gap + 4.dp))
            Button(
                onClick = action,
                shape = StuffRadii.pillShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text(actionLabel, style = StuffType.secondary.copy(fontSize = 14.sp))
            }
            if (state is StuffScreenState.Denied && state.onNotNow != null) {
                Spacer(Modifier.height(StuffSpace.gapTight))
                TextButton(onClick = state.onNotNow) {
                    Text(
                        "Not now",
                        style = StuffType.secondary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** Skeletons shaped like the real rows. Never a spinner. */
@Composable
fun StuffSkeletonRows(count: Int = 6, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)) {
        repeat(count) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(StuffSpace.row)
                    .clip(StuffRadii.largeShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
            )
        }
    }
}

/** Thin banner above cached content. The content stays usable. */
@Composable
fun StuffOfflineBanner(message: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(StuffRadii.smallShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = StuffSpace.gap, vertical = StuffSpace.gapTight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.tertiary)
        )
        Text(
            text = com.yilai.stuff.core.rememberImmersed(message),
            style = StuffType.label,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(StuffSpace.gapTight))
    }
}
