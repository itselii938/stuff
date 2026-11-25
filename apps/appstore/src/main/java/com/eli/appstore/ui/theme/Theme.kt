package com.eli.appstore.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = StoreBlueDark,
    onPrimary = Color.White,
    primaryContainer = StoreBlueContainerDark,
    onPrimaryContainer = StoreBlueDark,
    secondary = StoreBlueDark,
    onSecondary = Color.White,
    secondaryContainer = DarkCardSecondary,
    onSecondaryContainer = Color.White,
    tertiary = WarningOrange,
    background = DarkBackground,
    onBackground = TextPrimaryDark,
    surface = DarkSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = DarkCard,
    onSurfaceVariant = TextSecondaryDark,
    outline = DarkBorder,
    outlineVariant = DarkBorderSubtle
)

private val PureBlackColorScheme = darkColorScheme(
    primary = StoreBlueDark,
    onPrimary = Color.White,
    primaryContainer = StoreBlueContainerDark,
    onPrimaryContainer = StoreBlueDark,
    secondary = StoreBlueDark,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF1C1C1E),
    onSecondaryContainer = Color.White,
    tertiary = WarningOrange,
    background = Color.Black,
    onBackground = TextPrimaryDark,
    surface = Color.Black,
    onSurface = TextPrimaryDark,
    surfaceVariant = Color(0xFF141416),
    onSurfaceVariant = TextSecondaryDark,
    outline = Color(0xFF242428),
    outlineVariant = Color(0xFF1E1E22)
)

private val LightColorScheme = lightColorScheme(
    primary = StoreBlue,
    onPrimary = Color.White,
    primaryContainer = StoreBlueLight,
    onPrimaryContainer = StoreBlue,
    secondary = StoreBlue,
    onSecondary = Color.White,
    secondaryContainer = LightCardSecondary,
    onSecondaryContainer = TextPrimaryLight,
    tertiary = WarningOrange,
    background = LightBackground,
    onBackground = TextPrimaryLight,
    surface = LightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = LightCard,
    onSurfaceVariant = TextSecondaryLight,
    outline = LightBorder,
    outlineVariant = LightBorderSubtle
)

@Composable
fun AppStoreTheme(
    darkTheme: Boolean = com.yilai.stuff.core.StuffThemeHelper.isDarkTheme(),
    pureBlack: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        darkTheme -> if (pureBlack) PureBlackColorScheme else DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}