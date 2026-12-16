package com.eli.clock.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
fun ClockTheme(
    @Suppress("UNUSED_PARAMETER") darkTheme: Boolean = com.yilai.stuff.core.StuffThemeHelper.isDarkTheme(),
    isOledMode: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var colorScheme = com.yilai.stuff.core.rememberStuffColorScheme(context)
    if (isOledMode) {
        colorScheme = colorScheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color.Black,
            surfaceContainer = Color.Black,
            surfaceContainerHigh = Color.Black,
            surfaceContainerHighest = Color.Black,
            onSurfaceVariant = colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        )
    }
    com.yilai.stuff.core.StuffThemeRoot {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
