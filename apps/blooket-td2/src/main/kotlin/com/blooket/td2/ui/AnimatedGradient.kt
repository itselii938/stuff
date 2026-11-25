package com.blooket.td2.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode

/**
 * Cohesive, closely-related palette (Cyan -> Electric Blue -> Violet -> Deep Indigo -> Cyan)
 * avoiding jarring full-RGB rainbow colors.
 */
val CyberpunkGradientColors = listOf(
    Color(0xFF00FFCC), // Neon Mint / Cyan
    Color(0xFF00A3FF), // Electric Sky Blue
    Color(0xFF4B32FF), // Royal Indigo
    Color(0xFF7928CA), // Deep Violet
    Color(0xFF00A3FF), // Electric Sky Blue
    Color(0xFF00FFCC)  // Seamless loop point back to Cyan
)

/**
 * Creates an infinitely animating diagonal linear gradient brush.
 * With TileMode.Repeated and period = 800f, shifting from 0f to 800f
 * results in a 100% mathematically seamless, butter-smooth infinite loop.
 * Slower default (8000ms) creates a subtle, majestic glow without distraction.
 */
@Composable
fun rememberAnimatedCyberpunkBrush(
    durationMillis: Int = 8000,
    period: Float = 800f,
    colors: List<Color> = CyberpunkGradientColors
): Brush {
    val infiniteTransition = rememberInfiniteTransition(label = "cyberpunk_border_anim")
    val offset by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = period,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "gradient_shift"
    )

    return Brush.linearGradient(
        colors = colors,
        start = Offset(offset, offset),
        end = Offset(offset + period, offset + period),
        tileMode = TileMode.Repeated
    )
}
