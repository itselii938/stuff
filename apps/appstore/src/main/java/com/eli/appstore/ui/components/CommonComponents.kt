package com.eli.appstore.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
fun VerticalFadeOverlay() {
    val bgColor = MaterialTheme.colorScheme.background
    
    // Get system bar insets dynamically
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarHeight = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // Top fade: Status Bar + Search Bar Height (approx 56dp) + Padding (4dp)
    val topFadeHeight = statusBarHeight + 60.dp
    
    // Bottom fade: Nav Bar + Tabs Bar Height (64dp) + Padding (24dp)
    val bottomFadeHeight = navBarHeight + 88.dp

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
    ) {
        // Top Fade
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(topFadeHeight)
                .align(Alignment.TopCenter)
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(bgColor, Color.Transparent)
                    )
                )
        )
        // Bottom Fade
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(bottomFadeHeight)
                .align(Alignment.BottomCenter)
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.Transparent, bgColor)
                    )
                )
        )
    }
}


