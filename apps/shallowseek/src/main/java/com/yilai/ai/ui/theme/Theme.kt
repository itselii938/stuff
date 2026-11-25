package com.yilai.ai.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = PetrolDarkPrimary,
    onPrimary = PetrolDarkOnPrimary,
    primaryContainer = PetrolDarkPrimaryContainer,
    onPrimaryContainer = PetrolDarkOnPrimaryContainer,
    secondary = OceanDarkSecondary,
    onSecondary = OceanDarkOnSecondary,
    secondaryContainer = OceanDarkSecondaryContainer,
    onSecondaryContainer = OceanDarkOnSecondaryContainer,
    tertiary = AmberDarkTertiary,
    onTertiary = AmberDarkOnTertiary,
    tertiaryContainer = AmberDarkTertiaryContainer,
    onTertiaryContainer = AmberDarkOnTertiaryContainer,
    background = ObsidianBackground,
    onBackground = WarmBoneTextPrimary,
    surface = ObsidianSurface,
    onSurface = WarmBoneTextPrimary,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = WarmStoneTextSecondary,
    surfaceContainerLowest = ObsidianBackground,
    surfaceContainerLow = ObsidianSurfaceContainerLow,
    surfaceContainer = ObsidianSurfaceContainer,
    surfaceContainerHigh = ObsidianSurfaceContainerHigh,
    surfaceContainerHighest = ObsidianSurfaceVariant,
    outline = WarmOutline,
    outlineVariant = WarmOutlineVariant,
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF3B1219),
    onErrorContainer = Color(0xFFFECACA),
)

private val LightColorScheme = lightColorScheme(
    primary = PetrolLightPrimary,
    onPrimary = PetrolLightOnPrimary,
    primaryContainer = PetrolLightPrimaryContainer,
    onPrimaryContainer = PetrolLightOnPrimaryContainer,
    secondary = OceanLightSecondary,
    onSecondary = OceanLightOnSecondary,
    secondaryContainer = OceanLightSecondaryContainer,
    onSecondaryContainer = OceanLightOnSecondaryContainer,
    tertiary = AmberLightTertiary,
    onTertiary = AmberLightOnTertiary,
    tertiaryContainer = AmberLightTertiaryContainer,
    onTertiaryContainer = AmberLightOnTertiaryContainer,
    background = AlabasterBackground,
    onBackground = InkTextPrimary,
    surface = AlabasterSurface,
    onSurface = InkTextPrimary,
    surfaceVariant = AlabasterSurfaceVariant,
    onSurfaceVariant = InkTextSecondary,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = AlabasterSurfaceContainerLow,
    surfaceContainer = AlabasterSurfaceContainer,
    surfaceContainerHigh = AlabasterSurfaceContainerHigh,
    surfaceContainerHighest = AlabasterSurfaceVariant,
    outline = InkOutline,
    outlineVariant = InkOutlineVariant,
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
)

@Composable
fun AITheme(
    darkTheme: Boolean = com.yilai.stuff.core.StuffThemeHelper.isDarkTheme(),
    dynamicColor: Boolean = com.yilai.stuff.core.StuffThemeHelper.useDynamicColor(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor -> {
            val dynamic = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            // Anchor window/background tones to our warm obsidian & alabaster tokens so the
            // system SplashScreen transition is 100% seamless with zero cold-start color jump.
            if (darkTheme) {
                dynamic.copy(
                    background = ObsidianBackground,
                    surface = ObsidianSurface,
                    surfaceContainerLowest = ObsidianBackground,
                    surfaceContainerLow = ObsidianSurfaceContainerLow,
                    surfaceContainer = ObsidianSurfaceContainer,
                    surfaceContainerHigh = ObsidianSurfaceContainerHigh,
                    surfaceContainerHighest = ObsidianSurfaceVariant,
                )
            } else {
                dynamic.copy(
                    background = AlabasterBackground,
                    surface = AlabasterSurface,
                    surfaceContainerLowest = Color.White,
                    surfaceContainerLow = AlabasterSurfaceContainerLow,
                    surfaceContainer = AlabasterSurfaceContainer,
                    surfaceContainerHigh = AlabasterSurfaceContainerHigh,
                    surfaceContainerHighest = AlabasterSurfaceVariant,
                )
            }
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content,
    )
}
