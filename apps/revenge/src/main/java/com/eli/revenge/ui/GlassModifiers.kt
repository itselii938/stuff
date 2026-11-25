package com.eli.revenge.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

fun Modifier.glassmorphic(
    alpha: Float = 0.1f,
    edgeAlpha: Float = 0.2f
): Modifier = this
    .clip(RoundedCornerShape(24.dp))
    .background(
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = alpha),
                Color.White.copy(alpha = alpha / 2)
            )
        )
    )
    .border(
        width = 1.dp,
        brush = Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = edgeAlpha),
                Color.White.copy(alpha = 0.05f)
            )
        ),
        shape = RoundedCornerShape(24.dp)
    )

/**
 * A standard container for items in a card-like layout.
 * We avoid using [androidx.compose.material3.Card] because it adds its own 
 * internal padding and shape logic that can interfere with the rounded corners.
 */
fun Modifier.liquidCard(): Modifier = this
    .padding(horizontal = 8.dp, vertical = 6.dp)
    .then(Modifier.glassmorphic())
    .padding(28.dp) // Large internal padding to keep text safe from corners
