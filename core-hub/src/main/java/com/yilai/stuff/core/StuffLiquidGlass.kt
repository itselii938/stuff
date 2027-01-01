package com.yilai.stuff.core

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import dev.chrisbanes.haze.glass.GlassOptics
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.GlassTransformPivot
import dev.chrisbanes.haze.glass.GlassTransformTarget
import dev.chrisbanes.haze.glass.OpticalSizeValue
import dev.chrisbanes.haze.glass.RefractionProfile
import dev.chrisbanes.haze.glass.hazeGlass

object StuffMotion {
    val EaseInOut: Easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1.0f)

    fun <T> spec(durationMs: Int = 260, delayMs: Int = 0): TweenSpec<T> =
        tween(durationMillis = durationMs, delayMillis = delayMs, easing = EaseInOut)
}

/**
 * Apple HIG Liquid Glass material variants:
 * - [REGULAR]: Default for navigation bars, toolbars, search fields, floating controls, and chips.
 * - [CLEAR]: Minimal diffusion for delicate controls floating directly over rich media (photos, maps).
 * - [SHEET]: Full-bleed sheets (app drawer). Same frosted diffusion as [REGULAR] but with edge
 *   refraction switched off and the specular rim pulled back to a thin band. The lensing rim that
 *   makes a 64dp pill read as glass covers 22% of the shortest side, which on a screen-sized sheet
 *   becomes a white fog across the top fifth instead of a rim.
 */
enum class StuffGlassVariant {
    REGULAR,
    CLEAR,
    SHEET
}

/**
 * The backdrop source for real Liquid Glass. A screen marks its full-bleed scrollable content with
 * [StuffGlassHost]; floating chrome inside the [StuffGlassHost] `overlay` slot reads this local
 * and refracts the content scrolling underneath.
 */
val LocalStuffHazeState = androidx.compose.runtime.staticCompositionLocalOf<HazeState?> { null }

/**
 * Wraps a screen so its full-bleed scrollable content becomes the refraction backdrop for all
 * floating Liquid Glass chrome.
 *
 * Rules for true Apple Liquid Glass:
 * 1. Never wrap [StuffGlassHost] in `Scaffold` `padding(innerPadding)` — let the scrollable list
 *    fill the entire window and apply system-bar + header/footer clearance via `contentPadding` so
 *    content scrolls seamlessly underneath every floating control.
 * 2. Put all floating chrome (headers, search bars, chips, nav bars, FABs) in [overlay], never
 *    inside the `sourceModifier` subtree.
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
 * Floating Liquid Glass surface powered by Haze 2.1's AGSL refraction shader.
 *
 * All optical grading (`whitePoint`, `tint`, `specularIntensity`, `ambientResponse`, `edgeShadow`,
 * chromatic dispersion, and curved-edge lensing detail) runs natively inside the shader — never via
 * opaque Compose overlays or fake gradients that smother refraction.
 */
private val GlassHairlineWidth = 0.6.dp

/** Same rim on every glass surface in every mini-app, dark or light. */
private fun glassHairline(dark: Boolean): Color =
    if (dark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.34f)

/** The glass style only speaks RoundedCornerShape, so map anything else instead of guessing 50%. */
private fun Shape.toGlassShape(): RoundedCornerShape = when (this) {
    is RoundedCornerShape -> this
    CircleShape -> RoundedCornerShape(percent = 50)
    else -> StuffRadii.largeShape
}

@Composable
fun StuffLiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    elevation: Dp = 8.dp,
    variant: StuffGlassVariant = StuffGlassVariant.REGULAR,
    tintColor: Color? = null,
    interactionSource: MutableInteractionSource? = null,
    hazeState: HazeState? = LocalStuffHazeState.current,
    input: HazeInput? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val glassShape = shape.toGlassShape()
    if (hazeState != null) {
        val hub by StuffHubPrefs.stateFlow.collectAsState()
        val dark = StuffThemeHelper.isDarkTheme()
        // 0 = crystal clear pane, 1 = heavier frosted pane (stored range 0.15..0.90).
        val solid = ((hub.glassDarkness.sanitized(0.58f, 0.15f, 0.90f) - 0.15f) / 0.75f).coerceIn(0f, 1f)
        val userBlur = hub.glassBlurDp.sanitized(20f, 0f, 30f)
        val effectiveBlur = when (variant) {
            StuffGlassVariant.REGULAR -> userBlur
            StuffGlassVariant.SHEET -> userBlur
            StuffGlassVariant.CLEAR -> (userBlur * 0.2f).coerceIn(1.25f, 4f)
        }
        val interactive = interactionSource != null
        val style = remember(glassShape, dark, solid, effectiveBlur, variant, tintColor, interactive) {
            val base = if (variant == StuffGlassVariant.CLEAR) GlassStyle.clear else GlassStyle.regular
            base.then {
                shape(glassShape)
                if (variant == StuffGlassVariant.SHEET) {
                    optics(
                        GlassOptics.regular.copy(
                            // No lensing: the sheet has no visible curved rim to refract through,
                            // and edge displacement on a screen-sized surface only smears content.
                            refractionStrength = 0f,
                            refractionHeightFraction = 0.035f,
                            refractionDisplacement = 0.dp,
                            refractionProfile = RefractionProfile.Edge(0.dp),
                            blurRadius = OpticalSizeValue.Fixed(effectiveBlur.dp),
                            depth = OpticalSizeValue.Fixed(1f),
                            refractionDetailIntensity = 0f
                        )
                    )
                    chromaticAberrationStrength(0f)
                    if (dark) {
                        whitePoint(-(0.10f + 0.18f * solid))
                        contrast(0.06f)
                        chromaMultiplier(1.12f)
                        // No rim lighting on a screen-sized sheet: the specular band is sized from
                        // the material's shortest side, so on a full-bleed sheet it becomes a
                        // bright fog over the top of the drawer instead of a rim.
                        specularIntensity(0f)
                        ambientResponse(0f)
                        edgeShadow(Color.Transparent)
                        backgroundColor(Color.Black.copy(alpha = 0.04f + 0.10f * solid))
                        tint(tintColor ?: Color.White.copy(alpha = 0.03f + 0.06f * solid))
                    } else {
                        whitePoint(0.12f + 0.18f * solid)
                        contrast(0.04f)
                        chromaMultiplier(1.12f)
                        specularIntensity(0f)
                        ambientResponse(0f)
                        edgeShadow(Color.Transparent)
                        backgroundColor(Color.White.copy(alpha = 0.16f + 0.26f * solid))
                        tint(tintColor ?: Color.White.copy(alpha = 0.08f + 0.16f * solid))
                    }
                } else if (variant == StuffGlassVariant.CLEAR) {
                    optics(
                        GlassOptics.clear.copy(
                            refractionStrength = 0.88f,
                            refractionHeightFraction = 0.30f,
                            refractionDisplacement = 56.dp,
                            refractionProfile = RefractionProfile.Edge(26.dp),
                            blurRadius = OpticalSizeValue.Fixed(effectiveBlur.dp),
                            depth = OpticalSizeValue.Fixed(1f),
                            refractionDetailIntensity = 0.76f
                        )
                    )
                    chromaticAberrationStrength(0.04f)
                    if (dark) {
                        whitePoint(-0.14f - 0.14f * solid)
                        contrast(0.10f)
                        chromaMultiplier(1.12f)
                        specularIntensity(0.48f)
                        ambientResponse(0.24f)
                        edgeShadow(Color.Black.copy(alpha = 0.28f))
                        backgroundColor(Color.Black.copy(alpha = 0.08f + 0.14f * solid))
                        tint(tintColor ?: Color.White.copy(alpha = 0.03f + 0.05f * solid))
                    } else {
                        whitePoint(0.14f + 0.18f * solid)
                        contrast(0.06f)
                        chromaMultiplier(1.15f)
                        specularIntensity(0.56f)
                        ambientResponse(0.36f)
                        edgeShadow(Color.Black.copy(alpha = 0.10f))
                        backgroundColor(Color.White.copy(alpha = 0.16f + 0.24f * solid))
                        tint(tintColor ?: Color.White.copy(alpha = 0.08f + 0.14f * solid))
                    }
                } else {
                    optics(
                        GlassOptics.regular.copy(
                            refractionStrength = 0.86f,
                            refractionHeightFraction = 0.22f,
                            refractionDisplacement = 54.dp,
                            refractionProfile = RefractionProfile.Edge(24.dp),
                            blurRadius = OpticalSizeValue.Fixed(effectiveBlur.dp),
                            depth = OpticalSizeValue.Fixed(1f),
                            // Sharp edge-refraction detail keeps curved rims optically alive
                            // even when interior blur is high.
                            refractionDetailIntensity = 0.62f
                        )
                    )
                    chromaticAberrationStrength(0.03f)
                    if (dark) {
                        // Negative whitePoint dims bright scrolling rows inside the shader before
                        // Fresnel & specular highlights, keeping labels legible without an opaque
                        // black slab painted over the glass.
                        whitePoint(-(0.12f + 0.24f * solid))
                        contrast(0.08f)
                        chromaMultiplier(1.18f)
                        specularIntensity(0.46f)
                        ambientResponse(0.18f)
                        edgeShadow(Color.Black.copy(alpha = 0.34f))
                        backgroundColor(Color.Black.copy(alpha = 0.06f + 0.16f * solid))
                        tint(tintColor ?: Color.White.copy(alpha = 0.04f + 0.08f * solid))
                    } else {
                        whitePoint(0.26f + 0.30f * solid)
                        contrast(0.04f)
                        chromaMultiplier(1.25f)
                        specularIntensity(0.54f)
                        ambientResponse(0.22f)
                        edgeShadow(Color.Black.copy(alpha = 0.10f))
                        backgroundColor(Color.White.copy(alpha = 0.24f + 0.36f * solid))
                        tint(tintColor ?: Color.White.copy(alpha = 0.14f + 0.24f * solid))
                    }
                }
                if (interactive) {
                    pressed {
                        lightingIntensity(0.85f)
                        refractionMultiplier(1.22f)
                        whitePointDelta(if (dark) 0.10f else -0.05f)
                        scale(0.95f)
                    }
                }
            }
        }
        // Razor-thin specular rim so floating glass retains crisp shape definition even over a
        // completely empty OLED black canvas where there are no pixels behind it to refract.
        val hairline = glassHairline(dark)
        Box(
            modifier = modifier
                .clip(glassShape)
                .hazeGlass(
                    // Callers that sit inside a *different* hazeSource subtree (the app drawer
                    // sheet lives inside the drawer's own source) must pass an explicit input:
                    // Backdrop's source fallback only selects sources behind the nearest ancestor
                    // hazeSource, which here is the drawer's own state, so the sheet would render
                    // with no input at all.
                    input = input ?: HazeInput.Backdrop(hazeState),
                    style = style,
                    interactionSource = interactionSource,
                    interactionTransformTarget = if (interactive) {
                        GlassTransformTarget.MaterialAndContent
                    } else {
                        GlassTransformTarget.MaterialOnly
                    },
                    interactionTransformPivot = GlassTransformPivot.Center
                )
        ) {
            content()
            Box(
                Modifier
                    .matchParentSize()
                    .border(BorderStroke(GlassHairlineWidth, hairline), glassShape)
            )
        }
    } else {
        val dark = StuffThemeHelper.isDarkTheme()
        val container = tintColor
            ?: MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (dark) 0.90f else 0.94f)
        val border = glassHairline(dark)
        Surface(
            modifier = modifier,
            shape = shape,
            color = container,
            tonalElevation = 0.dp,
            shadowElevation = elevation,
            border = BorderStroke(GlassHairlineWidth, border)
        ) {
            Box(modifier = Modifier.clip(shape)) { content() }
        }
    }
}

/**
 * Canonical 44dp circular Liquid Glass icon button (Back, Sort, Refresh, Overflow, Settings, etc.).
 * Uses tactile glass press optics and consistent sizing across every mini-app.
 */
@Composable
fun StuffGlassIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 20.dp,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    variant: StuffGlassVariant = StuffGlassVariant.REGULAR,
    tintColor: Color? = null,
    enabled: Boolean = true,
    hazeState: HazeState? = LocalStuffHazeState.current
) {
    val interactionSource = remember { MutableInteractionSource() }
    StuffLiquidGlassSurface(
        modifier = modifier
            .size(size)
            .alpha(if (enabled) 1f else 0.45f),
        shape = CircleShape,
        variant = variant,
        tintColor = tintColor,
        interactionSource = if (enabled) interactionSource else null,
        hazeState = hazeState
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(CircleShape)
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    interactionSource = interactionSource,
                    indication = ripple(bounded = true),
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

/**
 * Canonical floating Liquid Glass capsule chip/button (filter pills, action pills, status pills).
 * Selected state uses a crisp accent tint + semibold label rather than relying on transparency alone.
 */
@Composable
fun StuffGlassPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    leadingIcon: ImageVector? = null,
    variant: StuffGlassVariant = StuffGlassVariant.REGULAR,
    hazeState: HazeState? = LocalStuffHazeState.current
) {
    val interactionSource = remember { MutableInteractionSource() }
    val primary = MaterialTheme.colorScheme.primary
    val selectedTint = if (selected) primary.copy(alpha = 0.24f) else null
    val selectedFill by animateColorAsState(
        targetValue = if (selected) primary.copy(alpha = 0.18f) else Color.Transparent,
        animationSpec = StuffSprings.effect(),
        label = "pill_bg"
    )
    val fgColor by animateColorAsState(
        targetValue = if (selected) primary else MaterialTheme.colorScheme.onSurface,
        animationSpec = StuffSprings.effect(),
        label = "pill_fg"
    )
    StuffLiquidGlassSurface(
        modifier = modifier.height(38.dp),
        shape = CircleShape,
        variant = variant,
        tintColor = selectedTint,
        interactionSource = interactionSource,
        hazeState = hazeState
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(selectedFill)
                .clickable(
                    role = Role.Button,
                    interactionSource = interactionSource,
                    indication = ripple(bounded = true),
                    onClick = onClick
                )
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = fgColor,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/**
 * Canonical Liquid Glass Floating Action Button (replaces opaque Material FABs).
 * Renders as a 56dp glass circle when [label] is null, or a glass capsule when [label] is provided.
 */
@Composable
fun StuffGlassFab(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    label: String? = null,
    hazeState: HazeState? = LocalStuffHazeState.current
) {
    val interactionSource = remember { MutableInteractionSource() }
    val primary = MaterialTheme.colorScheme.primary
    val dark = StuffThemeHelper.isDarkTheme()
    val accentTint = primary.copy(alpha = if (dark) 0.26f else 0.18f)
    val contentColor = if (dark) MaterialTheme.colorScheme.onSurface else primary
    StuffLiquidGlassSurface(
        modifier = if (label == null) modifier.size(size) else modifier.height(size),
        shape = CircleShape,
        elevation = 10.dp,
        tintColor = accentTint,
        interactionSource = interactionSource,
        hazeState = hazeState
    ) {
        Row(
            modifier = Modifier
                .then(if (label == null) Modifier.matchParentSize() else Modifier.padding(horizontal = 20.dp))
                .clip(CircleShape)
                .clickable(
                    role = Role.Button,
                    interactionSource = interactionSource,
                    indication = ripple(bounded = true),
                    onClick = onClick
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = contentColor,
                modifier = Modifier.size(24.dp)
            )
            if (label != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/**
 * Canonical Apple-HIG floating header that sits in [StuffGlassHost]'s `overlay` slot above
 * edge-to-edge scrolling content — never inside a solid `Scaffold.topBar` or opaque scrim.
 *
 * - Top-level screen ([onBack] == null): large bold title + trailing circular glass action buttons.
 * - Sub-screen ([onBack] != null): floating glass back button + floating glass title pill +
 *   trailing glass action buttons.
 */
@Composable
fun StuffFloatingTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    titleAlpha: Float = 1f,
    titleFontSize: TextUnit = 28.sp,
    onBack: (() -> Unit)? = null,
    hazeState: HazeState? = LocalStuffHazeState.current,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (onBack != null) {
            StuffGlassIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                onClick = onBack,
                hazeState = hazeState
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                StuffLiquidGlassSurface(
                    modifier = Modifier.height(44.dp),
                    shape = CircleShape,
                    hazeState = hazeState
                ) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 4.dp)
                    .alpha(titleAlpha)
            ) {
                Text(
                    text = title,
                    fontSize = titleFontSize,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            content = actions
        )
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
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    trailingContent: (@Composable RowScope.() -> Unit)? = null,
    hazeState: HazeState? = LocalStuffHazeState.current
) {
    StuffLiquidGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp),
        shape = CircleShape,
        hazeState = hazeState
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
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
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            if (trailingContent != null) {
                trailingContent()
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
    // 56dp outer capsule with 5dp padding -> concentric inner pill (46dp) per Apple HIG.
    StuffLiquidGlassSurface(
        modifier = modifier.height(56.dp),
        shape = CircleShape,
        elevation = 10.dp,
        hazeState = hazeState
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 5.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            tabs.forEach { tab ->
                val selected = tab.id == selectedId
                val pillBg by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                    } else {
                        Color.Transparent
                    },
                    animationSpec = StuffSprings.effect(),
                    label = "nav_pill_bg"
                )
                val fg by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = StuffSprings.effect(),
                    label = "nav_pill_fg"
                )
                Box(
                    modifier = Modifier
                        .then(if (tab.testTag != null) Modifier.testTag(tab.testTag) else Modifier)
                        .height(46.dp)
                        .clip(CircleShape)
                        .background(pillBg)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(bounded = true),
                            onClick = { onSelect(tab.id) }
                        )
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = fg,
                            modifier = Modifier.size(20.dp)
                        )
                        if (selected) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = fg,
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

/**
 * Unified Liquid Glass segmented pill container. Put [StuffGlassSegmentTab] items inside so the
 * selected item renders as a concentric inner capsule with zero Material outline clutter.
 */
@Composable
fun StuffFloatingPillRow(
    modifier: Modifier = Modifier,
    hazeState: HazeState? = LocalStuffHazeState.current,
    scrollable: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    StuffLiquidGlassSurface(
        modifier = modifier,
        shape = CircleShape,
        elevation = 6.dp,
        hazeState = hazeState
    ) {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
            Row(
                modifier = (if (scrollable) {
                    Modifier.horizontalScroll(rememberScrollState())
                } else {
                    Modifier.fillMaxWidth()
                }).padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                content = content
            )
        }
    }
}

/**
 * Concentric tab/filter pill meant to sit inside [StuffFloatingPillRow].
 */
@Composable
fun StuffGlassSegmentTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)
        } else {
            Color.Transparent
        },
        animationSpec = StuffSprings.effect(),
        label = "seg_bg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = StuffSprings.effect(),
        label = "seg_fg"
    )
    Box(
        modifier = modifier
            .height(32.dp)
            .clip(CircleShape)
            .background(bg)
            .clickable(
                role = Role.Tab,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true),
                onClick = onClick
            )
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = fg,
            maxLines = 1,
            softWrap = false
        )
    }
}
