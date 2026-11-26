package com.yilai.stuff.core

import android.content.Context
import android.os.Build
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object StuffMotion {
    val EaseInOut: Easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1.0f)

    fun <T> spec(durationMs: Int = 260, delayMs: Int = 0): TweenSpec<T> =
        tween(durationMillis = durationMs, delayMillis = delayMs, easing = EaseInOut)
}

@Composable
fun rememberStuffColorScheme(context: Context = LocalContext.current): ColorScheme {
    val state by StuffHubPrefs.stateFlow.collectAsState()
    val dark = when (state.themeMode) {
        StuffThemeMode.SYSTEM -> isSystemInDarkTheme()
        StuffThemeMode.LIGHT -> false
        StuffThemeMode.DARK -> true
    }
    val base = if (state.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        if (dark) {
            darkColorScheme(
                primary = Color(0xFF60A5FA),
                onPrimary = Color(0xFF06162E),
                primaryContainer = Color(0xFF172C4F),
                onPrimaryContainer = Color(0xFFD8E7FF),
                secondary = Color(0xFF93C5FD),
                tertiary = Color(0xFF34D399)
            )
        } else {
            lightColorScheme(
                primary = Color(0xFF2563EB),
                onPrimary = Color.White,
                primaryContainer = Color(0xFFDBEAFE),
                onPrimaryContainer = Color(0xFF0F2654),
                secondary = Color(0xFF3B82F6),
                tertiary = Color(0xFF059669)
            )
        }
    }

    if (!dark) {
        return when (state.surfacePalette) {
            StuffSurfacePalette.SYSTEM -> base
            else -> base.copy(
                background = Color(0xFFF4F6FB),
                surface = Color(0xFFF4F6FB),
                surfaceContainerLowest = Color.White,
                surfaceContainerLow = Color(0xFFFFFFFF),
                surfaceContainer = Color(0xFFEEF2F8),
                surfaceContainerHigh = Color(0xFFE5EAF3),
                surfaceContainerHighest = Color(0xFFDCE2EE)
            )
        }
    }

    return when (state.surfacePalette) {
        StuffSurfacePalette.OBSIDIAN -> base.copy(
            background = Color(0xFF07090E),
            surface = Color(0xFF0B0E16),
            surfaceVariant = Color(0xFF151A26),
            surfaceContainerLowest = Color(0xFF05070B),
            surfaceContainerLow = Color(0xFF10141F),
            surfaceContainer = Color(0xFF151A28),
            surfaceContainerHigh = Color(0xFF1B2133),
            surfaceContainerHighest = Color(0xFF232B40)
        )
        StuffSurfacePalette.MIDNIGHT -> base.copy(
            background = Color(0xFF080D1A),
            surface = Color(0xFF0D1426),
            surfaceVariant = Color(0xFF162038),
            surfaceContainerLowest = Color(0xFF060912),
            surfaceContainerLow = Color(0xFF10192E),
            surfaceContainer = Color(0xFF15213B),
            surfaceContainerHigh = Color(0xFF1C2B4B),
            surfaceContainerHighest = Color(0xFF24365C)
        )
        StuffSurfacePalette.SLATE -> base.copy(
            background = Color(0xFF0E131B),
            surface = Color(0xFF131924),
            surfaceVariant = Color(0xFF1D2636),
            surfaceContainerLowest = Color(0xFF0A0E14),
            surfaceContainerLow = Color(0xFF161D29),
            surfaceContainer = Color(0xFF1C2534),
            surfaceContainerHigh = Color(0xFF232E40),
            surfaceContainerHighest = Color(0xFF2B384D)
        )
        StuffSurfacePalette.SYSTEM -> base
    }
}

/**
 * Apple Liquid Glass-inspired floating surface whose darkened tint and frost blur
 * are driven live by Appearance settings ([StuffHubState.glassDarkness] and [StuffHubState.glassBlurDp]).
 */
@Composable
fun StuffLiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    elevation: Dp = 8.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val hubState by StuffHubPrefs.stateFlow.collectAsState()
    val dark = StuffThemeHelper.isDarkTheme()
    val darkness = hubState.glassDarkness.coerceIn(0.15f, 0.90f)
    val blurDp = hubState.glassBlurDp.coerceIn(0f, 28f).dp

    val containerColor = if (dark) {
        Color(0xFF0A0D14).copy(alpha = darkness)
    } else {
        val lightAlpha = (0.90f - darkness * 0.35f).coerceIn(0.48f, 0.90f)
        Color(0xFFFDFEFF).copy(alpha = lightAlpha)
    }
    val topSheen = Color.White.copy(alpha = if (dark) 0.12f else 0.42f)
    val bottomTint = if (dark) Color.Black.copy(alpha = darkness * 0.25f) else Color(0xFFCBD5E1).copy(alpha = darkness * 0.16f)
    val borderColor = if (dark) Color.White.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.11f)

    Surface(
        modifier = modifier,
        shape = shape,
        color = Color.Transparent,
        tonalElevation = 0.dp,
        shadowElevation = elevation,
        border = BorderStroke(0.8.dp, borderColor)
    ) {
        Box(modifier = Modifier.clip(shape)) {
            if (blurDp > 0.dp) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .blur(blurDp)
                        .background(containerColor)
                )
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(topSheen, containerColor, bottomTint)
                        )
                    )
            )
            content()
        }
    }
}

@Composable
fun StuffFloatingSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    StuffLiquidGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 50.dp),
        shape = CircleShape
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = LocalTextStyle.current.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = MaterialTheme.typography.bodyMedium.fontSize
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

data class StuffNavTab(
    val id: String,
    val label: String,
    val icon: ImageVector
)

@Composable
fun StuffFloatingNavBar(
    tabs: List<StuffNavTab>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    StuffLiquidGlassSurface(
        modifier = modifier.height(58.dp),
        shape = CircleShape,
        elevation = 10.dp
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            tabs.forEach { tab ->
                val selected = tab.id == selectedId
                val pillBg = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(pillBg)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(bounded = true),
                            onClick = { onSelect(tab.id) }
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (selected) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StuffFloatingPillRow(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    StuffLiquidGlassSurface(
        modifier = modifier,
        shape = CircleShape,
        elevation = 6.dp
    ) {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                content = content
            )
        }
    }
}
