package com.yilai.stuff.core

import android.content.Context
import android.os.Build
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.OpticalSizeValue
import dev.chrisbanes.haze.glass.RefractionProfile
import dev.chrisbanes.haze.glass.hazeGlass
import dev.chrisbanes.haze.glass.material3.material3

object StuffMotion {
    val EaseInOut: Easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1.0f)

    fun <T> spec(durationMs: Int = 260, delayMs: Int = 0): TweenSpec<T> =
        tween(durationMillis = durationMs, delayMillis = delayMs, easing = EaseInOut)
}

/**
 * The backdrop source for real Liquid Glass. A screen marks its scrollable content with
 * [StuffGlassHost]; floating chrome inside that host reads this local and refracts the content
 * behind it. Null when a screen has not opted into glass, in which case chrome falls back to a
 * clean solid surface rather than a fake self-blur.
 */
val LocalStuffHazeState = androidx.compose.runtime.staticCompositionLocalOf<HazeState?> { null }


/**
 * Wraps a screen so its content becomes the blur source for its floating glass chrome.
 *
 * The content lambda receives the [Modifier] that marks the backdrop and must put it on the thing
 * that actually scrolls. Chrome goes in the [overlay] slot (or next to the content Box), never
 * inside the content lambda: Haze cannot blur a source it draws inside of, and that is exactly how
 * the Messages search bar silently lost its glass.
 */
@Composable
fun StuffGlassHost(
    modifier: Modifier = Modifier,
    overlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable BoxScope.(sourceModifier: Modifier) -> Unit
) {
    val hazeState = rememberHazeState()
    CompositionLocalProvider(LocalStuffHazeState provides hazeState) {
        Box(modifier) {
            content(Modifier.hazeSource(hazeState))
            overlay()
        }
    }
}

/**
 * Floating Liquid Glass surface. When a backdrop source is present (via [hazeState] or
 * [LocalStuffHazeState]) it renders real refraction-driven glass that blurs the content behind it;
 * otherwise it degrades to a clean translucent solid. Glass lives only on floating chrome, never
 * on content cards (Apple HIG "deference").
 */
@Composable
fun StuffLiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    elevation: Dp = 8.dp,
    hazeState: HazeState? = LocalStuffHazeState.current,
    content: @Composable BoxScope.() -> Unit
) {
    val glassShape = shape as? RoundedCornerShape ?: RoundedCornerShape(50)
    if (hazeState != null) {
        val hub by StuffHubPrefs.stateFlow.collectAsState()
        val dark = StuffThemeHelper.isDarkTheme()
        // 0 = clear pane, 1 = solid pane. The stored value is 0.15..0.90 with 0.58 as the
        // original "normal" look, so normalise it before using it as an interpolation factor.
        val solid = ((hub.glassDarkness.coerceIn(0.15f, 0.90f) - 0.15f) / 0.75f).coerceIn(0f, 1f)
        // A zero blur turns the pane into a clear window: rows scroll by sharp and unreadable
        // behind it. Floating chrome always keeps enough diffusion to stay legible.
        val blurSetting = hub.glassBlurDp.coerceIn(0f, 30f)
        val blur = if (blurSetting < 12f) 16f else blurSetting
        val themed = GlassStyle.regular.material3()
        val style = remember(themed, glassShape, dark, solid, blur) {
            themed.then {
                shape(glassShape)
                optics {
                    copy(
                        // A wider, deeper edge makes the bend on text and rows readable instead
                        // of the faint wobble the stock Regular optics gave us.
                        refractionStrength = 0.86f,
                        refractionHeightFraction = 0.22f,
                        refractionDisplacement = 62.dp,
                        refractionProfile = RefractionProfile.Edge(28.dp),
                        blurRadius = OpticalSizeValue.Fixed(blur.dp),
                        depth = OpticalSizeValue.Fixed(1f)
                    )
                }
                if (dark) {
                    // Keep the pane nearly clear and dim what sits behind it instead of painting
                    // white inside. A white fill over a black canvas is what made these read as
                    // solid grey islands rather than panes.
                    backgroundColor(Color.White.copy(alpha = 0.03f + 0.05f * solid))
                    tint(Color.White.copy(alpha = 0.05f * solid))
                } else {
                    backgroundColor(Color.White.copy(alpha = 0.30f + 0.60f * solid))
                    tint(Color.White.copy(alpha = 0.10f + 0.32f * solid))
                    alpha(0.62f)
                }
            }
        }
        val hairline = if (dark) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.08f)
        // Darker pixels behind the pane buy contrast for the white label without adding fill, so
        // the glass can stay transparent and still stay readable over bright rows.
        val underlay = if (dark) Color.Black.copy(alpha = 0.62f + 0.14f * solid) else Color.Transparent
        Box(
            modifier = modifier
                .shadow(elevation, glassShape, clip = false)
                .hazeGlass(input = HazeInput.Backdrop(hazeState), style = style)
                .clip(glassShape)
        ) {
            // Painted above the glass draw, not below it: the effect paints its own copy of the
            // backdrop last, which would otherwise cover any tint we drew underneath.
            if (underlay.alpha > 0f) {
                Box(Modifier.matchParentSize().background(underlay, glassShape))
            }
            content()
            // A faint top sheen and bottom bounce. On a pure black backdrop there is nothing to
            // refract, and without this the pane reads as a flat grey capsule instead of glass.
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = if (dark) 0.14f else 0.10f),
                                Color.Transparent,
                                Color.White.copy(alpha = if (dark) 0.03f else 0.045f)
                            )
                        ),
                        glassShape
                    )
            )
            // A hairline keeps floating chrome legible on flat backdrops where refraction has
            // nothing to show, without turning the glass into a solid card.
            androidx.compose.foundation.layout.Box(
                Modifier
                    .matchParentSize()
                    .border(BorderStroke(0.8.dp, hairline), glassShape)
            )
        }
    } else {
        val dark = StuffThemeHelper.isDarkTheme()
        val container = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (dark) 0.94f else 0.96f)
        val border = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.07f)
        Surface(
            modifier = modifier,
            shape = shape,
            color = container,
            tonalElevation = 0.dp,
            shadowElevation = elevation,
            border = BorderStroke(0.8.dp, border)
        ) {
            Box(modifier = Modifier.clip(shape)) { content() }
        }
    }
}

@Composable
fun StuffFloatingSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default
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
                    keyboardOptions = keyboardOptions,
                    keyboardActions = keyboardActions,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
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
    val icon: ImageVector,
    val testTag: String? = null
)

@Composable
fun StuffFloatingNavBar(
    tabs: List<StuffNavTab>,
    selectedId: String,
    onSelect: (String) -> Unit,
    hazeState: HazeState? = LocalStuffHazeState.current,
    modifier: Modifier = Modifier
) {
    StuffLiquidGlassSurface(
        modifier = modifier.height(58.dp),
        shape = CircleShape,
        elevation = 10.dp,
        hazeState = hazeState
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.Center)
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
                        .then(if (tab.testTag != null) Modifier.testTag(tab.testTag) else Modifier)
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
