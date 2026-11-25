package com.eli.sms.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import com.yilai.stuff.core.StuffThemeHelper

data class XinAccentPreset(
    val key: String,
    val label: String,
    val color: Color
)

val XIN_ACCENT_PRESETS = listOf(
    XinAccentPreset("Red", "Crimson", Color(0xFFE53935)),
    XinAccentPreset("Blue", "Cobalt", Color(0xFF1E88E5)),
    XinAccentPreset("Green", "Emerald", Color(0xFF43A047)),
    XinAccentPreset("Orange", "Amber", Color(0xFFFB8C00)),
    XinAccentPreset("Purple", "Violet", Color(0xFF8E24AA)),
    XinAccentPreset("Pink", "Magenta", Color(0xFFE91E63)),
    XinAccentPreset("Yellow", "Gold", Color(0xFFFDD835)),
    XinAccentPreset("White", "Mono", Color(0xFFE5E7EB))
)

fun resolveXinAccentColor(accentKey: String): Color? {
    if (accentKey.equals("System", ignoreCase = true)) return null
    if (accentKey.startsWith("#") && (accentKey.length == 7 || accentKey.length == 9)) {
        return runCatching { Color(android.graphics.Color.parseColor(accentKey)) }.getOrNull()
    }
    return XIN_ACCENT_PRESETS.firstOrNull { it.key.equals(accentKey, ignoreCase = true) }?.color
        ?: Color(0xFFE53935)
}

@Composable
fun SmsTheme(
    darkTheme: Boolean = StuffThemeHelper.isDarkTheme(),
    dynamicColor: Boolean = StuffThemeHelper.useDynamicColor(),
    accentColorKey: String = "Red",
    oledBlackMode: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val explicitAccent = if (dynamicColor) resolveXinAccentColor(accentColorKey) else null

    val baseScheme = when {
        dynamicColor && explicitAccent == null -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        explicitAccent != null -> {
            val onAccent = if (explicitAccent.luminance() > 0.55f) Color(0xFF111827) else Color.White
            val containerAlpha = if (darkTheme) 0.28f else 0.14f
            val accentContainer = explicitAccent.copy(alpha = containerAlpha)
            if (darkTheme) {
                darkColorScheme(
                    primary = explicitAccent,
                    onPrimary = onAccent,
                    primaryContainer = accentContainer,
                    onPrimaryContainer = Color.White,
                    secondary = explicitAccent,
                    secondaryContainer = Color(0xFF232327),
                    onSecondaryContainer = Color.White,
                    background = if (oledBlackMode) Color.Black else Color(0xFF121214),
                    surface = if (oledBlackMode) Color.Black else Color(0xFF121214),
                    surfaceContainerLowest = Color.Black,
                    surfaceContainerLow = Color(0xFF141417),
                    surfaceContainer = Color(0xFF1B1B1F),
                    surfaceContainerHigh = Color(0xFF25252A),
                    surfaceContainerHighest = Color(0xFF303036),
                    surfaceVariant = Color(0xFF242429),
                    onBackground = Color.White,
                    onSurface = Color.White,
                    onSurfaceVariant = Color(0xFFB4B4BC)
                )
            } else {
                lightColorScheme(
                    primary = explicitAccent,
                    onPrimary = onAccent,
                    primaryContainer = accentContainer,
                    onPrimaryContainer = Color(0xFF111827),
                    secondary = explicitAccent,
                    secondaryContainer = Color(0xFFF1F2F6),
                    onSecondaryContainer = Color(0xFF111827),
                    background = Color(0xFFFAFAFC),
                    surface = Color(0xFFFAFAFC),
                    surfaceContainerLow = Color(0xFFF4F4F7),
                    surfaceContainer = Color(0xFFEDEDF2),
                    surfaceContainerHigh = Color(0xFFE5E5EC),
                    surfaceContainerHighest = Color(0xFFDCDCE4),
                    surfaceVariant = Color(0xFFF0F0F5),
                    onBackground = Color(0xFF111114),
                    onSurface = Color(0xFF111114),
                    onSurfaceVariant = Color(0xFF5A5A66)
                )
            }
        }
        darkTheme -> darkColorScheme(
            primary = Purple80,
            secondary = PurpleGrey80,
            tertiary = Pink80
        )
        else -> lightColorScheme(
            primary = Purple40,
            secondary = PurpleGrey40,
            tertiary = Pink40
        )
    }

    MaterialTheme(
        colorScheme = baseScheme,
        typography = Typography,
        content = content
    )
}
