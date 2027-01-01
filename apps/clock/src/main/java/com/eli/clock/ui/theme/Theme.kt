package com.eli.clock.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
fun ClockTheme(
    darkTheme: Boolean = com.yilai.stuff.core.StuffThemeHelper.isDarkTheme(),
    isOledMode: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var colorScheme = com.yilai.stuff.core.rememberStuffColorScheme(context)
    if (darkTheme && isOledMode) {
        colorScheme = colorScheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color(0xFF0A0A0A),
            surfaceContainerLow = Color(0xFF111111),
            surfaceContainer = Color(0xFF171717),
            surfaceContainerHigh = Color(0xFF1F1F1F),
            surfaceContainerHighest = Color(0xFF282828),
            outlineVariant = Color(0xFF2A2A2A),
            onSurfaceVariant = colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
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
