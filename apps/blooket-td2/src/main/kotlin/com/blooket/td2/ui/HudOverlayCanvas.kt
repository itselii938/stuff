package com.blooket.td2.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import com.blooket.td2.data.AgentDecision
import com.blooket.td2.data.BlooketConstants
import com.blooket.td2.data.CanvasBounds

@Composable
fun HudOverlayCanvas(
    decision: AgentDecision?,
    bounds: CanvasBounds?,
    showGridMesh: Boolean = false,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alpha"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val screenW = size.width
        val screenH = size.height

        // Determine effective canvas bounds
        val cLeft = bounds?.left?.let { it * (bounds.devicePixelRatio) } ?: 0f
        val cTop = bounds?.top?.let { it * (bounds.devicePixelRatio) } ?: 0f
        val cWidth = bounds?.width?.let { it * (bounds.devicePixelRatio) } ?: screenW
        val cHeight = bounds?.height?.let { it * (bounds.devicePixelRatio) } ?: screenH

        val tileW = cWidth / BlooketConstants.GRID_COLS
        val tileH = cHeight / BlooketConstants.GRID_ROWS

        // Optional debug mesh
        if (showGridMesh) {
            for (tile in BlooketConstants.BUILDABLE_TILES) {
                val tx = cLeft + tile.second * tileW
                val ty = cTop + tile.first * tileH
                drawRect(
                    color = Color.White.copy(alpha = 0.08f),
                    topLeft = Offset(tx, ty),
                    size = Size(tileW, tileH),
                    style = Stroke(width = 1f)
                )
            }
        }

        // Draw highlight for active decision
        when (decision) {
            is AgentDecision.Place -> {
                val tx = cLeft + decision.col * tileW
                val ty = cTop + decision.row * tileH
                val highlightColor = if (decision.isAffordable) {
                    Color(0xFF00FFCC) // Neon Cyan
                } else {
                    Color(0xFFFF9900) // Amber (saving coins)
                }

                // Outer pulsating glow
                drawRoundRect(
                    color = highlightColor.copy(alpha = pulseAlpha),
                    topLeft = Offset(tx + 4f, ty + 4f),
                    size = Size(tileW - 8f, tileH - 8f),
                    cornerRadius = CornerRadius(16f, 16f),
                    style = Stroke(width = 8f)
                )

                // Inner fill
                drawRoundRect(
                    color = highlightColor.copy(alpha = 0.15f),
                    topLeft = Offset(tx + 6f, ty + 6f),
                    size = Size(tileW - 12f, tileH - 12f),
                    cornerRadius = CornerRadius(14f, 14f)
                )
            }

            is AgentDecision.Upgrade -> {
                val tx = cLeft + decision.col * tileW
                val ty = cTop + decision.row * tileH
                val highlightColor = if (decision.isAffordable) {
                    Color(0xFFFFD700) // Gold
                } else {
                    Color(0xFFFF8800) // Orange
                }

                drawRoundRect(
                    color = highlightColor.copy(alpha = pulseAlpha),
                    topLeft = Offset(tx + 4f, ty + 4f),
                    size = Size(tileW - 8f, tileH - 8f),
                    cornerRadius = CornerRadius(16f, 16f),
                    style = Stroke(width = 8f)
                )
            }

            is AgentDecision.ChangeTarget -> {
                val tx = cLeft + decision.col * tileW
                val ty = cTop + decision.row * tileH
                drawRoundRect(
                    color = Color(0xFFAA88FF).copy(alpha = pulseAlpha),
                    topLeft = Offset(tx + 4f, ty + 4f),
                    size = Size(tileW - 8f, tileH - 8f),
                    cornerRadius = CornerRadius(16f, 16f),
                    style = Stroke(width = 6f)
                )
            }

            is AgentDecision.Sell -> {
                val tx = cLeft + decision.col * tileW
                val ty = cTop + decision.row * tileH
                drawRoundRect(
                    color = Color(0xFFFF4466).copy(alpha = pulseAlpha),
                    topLeft = Offset(tx + 4f, ty + 4f),
                    size = Size(tileW - 8f, tileH - 8f),
                    cornerRadius = CornerRadius(16f, 16f),
                    style = Stroke(width = 8f)
                )
            }

            else -> {}
        }
    }
}
