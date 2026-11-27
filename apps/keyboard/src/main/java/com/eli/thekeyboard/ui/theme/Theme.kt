package com.eli.thekeyboard.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext

private val DefaultDarkColorScheme = darkColorScheme(
    primary = Color(0xFFC8BFFF),
    onPrimary = Color(0xFF2B2278),
    primaryContainer = Color(0xFF433992),
    onPrimaryContainer = Color(0xFFE5DEFF),
    secondary = Color(0xFFCAC3DC),
    onSecondary = Color(0xFF322E41),
    secondaryContainer = Color(0xFF363442),
    onSecondaryContainer = Color(0xFFE6E0F9),
    tertiary = Color(0xFFEFB8C8),
    surface = Color(0xFF141318),
    onSurface = Color(0xFFE6E1E9),
    surfaceVariant = Color(0xFF2B2933),
    onSurfaceVariant = Color(0xFFECE6F0),
    surfaceContainerLowest = Color(0xFF0E0E12),
    surfaceContainerLow = Color(0xFF18171E),
    surfaceContainer = Color(0xFF1D1C24),
    surfaceContainerHigh = Color(0xFF282731),
    surfaceContainerHighest = Color(0xFF33313E),
    outline = Color(0xFF948F99),
    outlineVariant = Color(0xFF48454E)
)

private val DefaultLightColorScheme = lightColorScheme(
    primary = Color(0xFF5B4FCF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE4DFFF),
    onPrimaryContainer = Color(0xFF190964),
    secondary = Color(0xFF5D5C72),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDAD9EC),
    onSecondaryContainer = Color(0xFF1A1A2C),
    tertiary = Color(0xFF7A5368),
    surface = Color(0xFFFDF8FF),
    onSurface = Color(0xFF1C1B20),
    surfaceVariant = Color(0xFFFFFFFF),
    onSurfaceVariant = Color(0xFF1C1B20),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFECEAF4),
    surfaceContainer = Color(0xFFE6E4F0),
    surfaceContainerHigh = Color(0xFFDCD9E8),
    surfaceContainerHighest = Color(0xFFFFFFFF),
    outline = Color(0xFF79757F),
    outlineVariant = Color(0xFFCAC4CF)
)

private fun buildSeededScheme(seed: Color, darkTheme: Boolean, amoledBlack: Boolean): ColorScheme {
    val onSeed = if (seed.luminance() > 0.45f) Color(0xFF121216) else Color.White
    return if (darkTheme) {
        val canvasBg = if (amoledBlack) Color(0xFF000000) else Color(0xFF15151B)
        val keySurface = if (amoledBlack) Color(0xFF1C1C23) else Color(0xFF2B2B36)
        val modifierSurface = if (amoledBlack) Color(0xFF121218) else Color(0xFF20202A)
        darkColorScheme(
            primary = seed,
            onPrimary = onSeed,
            primaryContainer = seed.copy(alpha = 0.32f),
            onPrimaryContainer = Color.White,
            secondary = seed,
            onSecondary = onSeed,
            secondaryContainer = modifierSurface,
            onSecondaryContainer = Color(0xFFE5E2EC),
            tertiary = seed,
            tertiaryContainer = modifierSurface,
            onTertiaryContainer = Color(0xFFE5E2EC),
            surface = canvasBg,
            onSurface = Color.White,
            surfaceVariant = keySurface,
            onSurfaceVariant = Color(0xFFF4F1FA),
            surfaceContainerLowest = canvasBg,
            surfaceContainerLow = canvasBg,
            surfaceContainer = canvasBg,
            surfaceContainerHigh = modifierSurface,
            surfaceContainerHighest = keySurface,
            outline = seed.copy(alpha = 0.5f),
            outlineVariant = Color(0xFF3E3D4A)
        )
    } else {
        lightColorScheme(
            primary = seed,
            onPrimary = onSeed,
            primaryContainer = seed.copy(alpha = 0.22f),
            onPrimaryContainer = Color(0xFF141318),
            secondary = seed,
            onSecondary = onSeed,
            secondaryContainer = Color(0xFFD8DAE6),
            onSecondaryContainer = Color(0xFF1E1F28),
            tertiary = seed,
            tertiaryContainer = Color(0xFFD8DAE6),
            onTertiaryContainer = Color(0xFF1E1F28),
            surface = Color(0xFFF8F9FC),
            onSurface = Color(0xFF17181E),
            surfaceVariant = Color.White,
            onSurfaceVariant = Color(0xFF17181E),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFEBEDF5),
            surfaceContainer = Color(0xFFE7E9F2),
            surfaceContainerHigh = Color(0xFFDCDFE9),
            surfaceContainerHighest = Color.White,
            outline = seed.copy(alpha = 0.45f),
            outlineVariant = Color(0xFFC5C8D4)
        )
    }
}

@Composable
fun KeyboardTheme(
    darkTheme: Boolean = com.yilai.stuff.core.StuffThemeHelper.isDarkTheme(),
    amoledBlack: Boolean = false,
    dynamicColor: Boolean = com.yilai.stuff.core.StuffThemeHelper.useDynamicColor(),
    seedColor: Color? = null,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val baseScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        seedColor != null -> buildSeededScheme(seedColor, darkTheme, amoledBlack)
        darkTheme -> DefaultDarkColorScheme
        else -> DefaultLightColorScheme
    }

    val finalScheme = if (darkTheme && amoledBlack) {
        baseScheme.copy(
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color.Black,
            surfaceContainer = Color.Black,
            surfaceContainerHigh = Color(0xFF121216),
            surfaceContainerHighest = Color(0xFF1E1E26),
            secondaryContainer = Color(0xFF14141B),
            surfaceVariant = Color(0xFF1E1E26)
        )
    } else {
        baseScheme
    }

    MaterialTheme(
        colorScheme = finalScheme,
        typography = Typography,
        content = content
    )
}
