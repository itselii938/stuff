package com.yilai.stuff.core

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Curated accent palettes. Paper & Ink is the neutral default; the rest are user choices.
 * None of these are stock Tailwind / Material template values. Each accent defines its own
 * light and dark tones so containers never fall back to a generic pale blue.
 */
enum class StuffAccent(val label: String) {
    PAPER_INK("Paper & Ink"),
    COBALT_DEEP("Cobalt Deep"),
    RACING_GREEN("Racing Green"),
    BURNT_EMBER("Burnt Ember"),
    OXBLOOD("Oxblood"),
    AGED_BRASS("Aged Brass")
}

/** One radius scale used across the app. Pills only where pills belong (search, chips, nav). */
object StuffRadii {
    val small: Dp = 10.dp
    val medium: Dp = 16.dp
    val large: Dp = 22.dp
    val pill: Dp = 50.dp

    val smallShape = RoundedCornerShape(small)
    val mediumShape = RoundedCornerShape(medium)
    val largeShape = RoundedCornerShape(large)
    val pillShape = RoundedCornerShape(pill)
}

/**
 * Spring-based motion. Spatial specs (position / size / shape) carry a little bounce;
 * effect specs (color / opacity) never overshoot. Replaces the old single ease-in-out tween.
 */
object StuffSprings {
    // Dev-option animation length: spring settle time scales with 1/sqrt(stiffness), so an Nx
    // duration multiplier means stiffness / N^2. 1x leaves the tuned values untouched.
    private fun scaled(stiffness: Float): Float {
        val n = StuffHubPrefs.stateFlow.value.animDurationScale.coerceIn(0.25f, 2f)
        return stiffness / (n * n)
    }

    fun <T> spatial() = spring<T>(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = scaled(Spring.StiffnessMediumLow)
    )

    fun <T> spatialFast() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = scaled(Spring.StiffnessMedium)
    )

    fun <T> effect() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = scaled(Spring.StiffnessMedium)
    )
}

private fun accentLight(accent: StuffAccent): ColorScheme = when (accent) {
    StuffAccent.PAPER_INK -> lightColorScheme(
        primary = Color(0xFF17181A),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFE8E9EC),
        onPrimaryContainer = Color(0xFF17181A),
        secondary = Color(0xFF3C4043),
        tertiary = Color(0xFF5F6368)
    )
    StuffAccent.COBALT_DEEP -> lightColorScheme(
        primary = Color(0xFF1A3FAE),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFD9E1FA),
        onPrimaryContainer = Color(0xFF0F2470),
        secondary = Color(0xFF3D5A80),
        tertiary = Color(0xFF12308F)
    )
    StuffAccent.RACING_GREEN -> lightColorScheme(
        primary = Color(0xFF1E5B41),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFD6E9DE),
        onPrimaryContainer = Color(0xFF0E3B28),
        secondary = Color(0xFF3D6B54),
        tertiary = Color(0xFF0E3B28)
    )
    StuffAccent.BURNT_EMBER -> lightColorScheme(
        primary = Color(0xFFC24E2F),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFF9E2D9),
        onPrimaryContainer = Color(0xFF8C3016),
        secondary = Color(0xFFA85B3F),
        tertiary = Color(0xFF8C3016)
    )
    StuffAccent.OXBLOOD -> lightColorScheme(
        primary = Color(0xFF7C2D3A),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFF3DDE0),
        onPrimaryContainer = Color(0xFF571E29),
        secondary = Color(0xFF9A4A56),
        tertiary = Color(0xFF571E29)
    )
    StuffAccent.AGED_BRASS -> lightColorScheme(
        primary = Color(0xFF9A6B1F),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFF1E4C8),
        onPrimaryContainer = Color(0xFF6E4A12),
        secondary = Color(0xFF8A6A33),
        tertiary = Color(0xFF6E4A12)
    )
}

private fun accentDark(accent: StuffAccent): ColorScheme = when (accent) {
    StuffAccent.PAPER_INK -> darkColorScheme(
        primary = Color(0xFFF2F3F5),
        onPrimary = Color(0xFF17181A),
        primaryContainer = Color(0xFF2A2C31),
        onPrimaryContainer = Color(0xFFF2F3F5),
        secondary = Color(0xFFD5D7DC),
        tertiary = Color(0xFFB9BCC2)
    )
    StuffAccent.COBALT_DEEP -> darkColorScheme(
        primary = Color(0xFFA9BFFA),
        onPrimary = Color(0xFF0F2470),
        primaryContainer = Color(0xFF22367A),
        onPrimaryContainer = Color(0xFFD9E1FA),
        secondary = Color(0xFFB4C6E4),
        tertiary = Color(0xFFA9BFFA)
    )
    StuffAccent.RACING_GREEN -> darkColorScheme(
        primary = Color(0xFF9BD4B4),
        onPrimary = Color(0xFF0E3B28),
        primaryContainer = Color(0xFF1C4A37),
        onPrimaryContainer = Color(0xFFD6E9DE),
        secondary = Color(0xFFB5D6C4),
        tertiary = Color(0xFF9BD4B4)
    )
    StuffAccent.BURNT_EMBER -> darkColorScheme(
        primary = Color(0xFFF3B29B),
        onPrimary = Color(0xFF8C3016),
        primaryContainer = Color(0xFF7A3320),
        onPrimaryContainer = Color(0xFFF9E2D9),
        secondary = Color(0xFFE8C0AE),
        tertiary = Color(0xFFF3B29B)
    )
    StuffAccent.OXBLOOD -> darkColorScheme(
        primary = Color(0xFFE3A9B2),
        onPrimary = Color(0xFF571E29),
        primaryContainer = Color(0xFF5C2733),
        onPrimaryContainer = Color(0xFFF3DDE0),
        secondary = Color(0xFFDDB6BD),
        tertiary = Color(0xFFE3A9B2)
    )
    StuffAccent.AGED_BRASS -> darkColorScheme(
        primary = Color(0xFFE0BE7E),
        onPrimary = Color(0xFF6E4A12),
        primaryContainer = Color(0xFF5E4517),
        onPrimaryContainer = Color(0xFFF1E4C8),
        secondary = Color(0xFFD8C39A),
        tertiary = Color(0xFFE0BE7E)
    )
}

/** Neutral surfaces: warm porcelain in light, graphite in dark. No tinted backgrounds. */
private fun neutralizeSurfaces(base: ColorScheme, dark: Boolean): ColorScheme = if (dark) {
    base.copy(
        // Pure black on OLED: if it looks black it must BE black, anything else just glows.
        background = Color(0xFF000000),
        surface = Color(0xFF000000),
        surfaceVariant = Color(0xFF2A2C31),
        surfaceContainerLowest = Color(0xFF000000),
        surfaceContainerLow = Color(0xFF141518),
        surfaceContainer = Color(0xFF1E2023),
        surfaceContainerHigh = Color(0xFF26282D),
        surfaceContainerHighest = Color(0xFF2E3036)
    )
} else {
    base.copy(
        background = Color(0xFFF6F7FB),
        surface = Color(0xFFF6F7FB),
        surfaceVariant = Color(0xFFE9EBF0),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFFFFFF),
        surfaceContainer = Color(0xFFEEF0F4),
        surfaceContainerHigh = Color(0xFFE5E7EC),
        surfaceContainerHighest = Color(0xFFDADCE2)
    )
}

/**
 * Material's default scheme ships lavender secondary/tertiary containers, which is the
 * exact "template" purple that makes an app read as untouched. Derive every container
 * from the active accent and use neutral outlines instead, so no stock purple can leak
 * into chips, switches, or selection states.
 */
private fun neutralizeContainers(base: ColorScheme, dark: Boolean): ColorScheme = base.copy(
    secondaryContainer = base.primaryContainer,
    onSecondaryContainer = base.onPrimaryContainer,
    tertiaryContainer = base.primaryContainer,
    onTertiaryContainer = base.onPrimaryContainer,
    surfaceTint = base.primary,
    outline = if (dark) Color(0xFF8A8F98) else Color(0xFF6E7278),
    outlineVariant = if (dark) Color(0xFF33363C) else Color(0xFFD3D6DC)
)

fun stuffColorScheme(dark: Boolean, accent: StuffAccent): ColorScheme =
    neutralizeContainers(
        neutralizeSurfaces(if (dark) accentDark(accent) else accentLight(accent), dark),
        dark
    )

/**
 * Theme-aware color scheme shared by every mini-app. Honors Material You when enabled,
 * otherwise uses the user's chosen accent (Paper & Ink by default).
 */
@Composable
fun rememberStuffColorScheme(context: android.content.Context = androidx.compose.ui.platform.LocalContext.current): ColorScheme {
    val state by StuffHubPrefs.stateFlow.collectAsState()
    val dark = when (state.themeMode) {
        StuffThemeMode.SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
        StuffThemeMode.LIGHT -> false
        StuffThemeMode.DARK -> true
    }
    stuffSyncSystemBars(dark)
    if (state.dynamicColor && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
        val dynamic = if (dark) {
            androidx.compose.material3.dynamicDarkColorScheme(context)
        } else {
            androidx.compose.material3.dynamicLightColorScheme(context)
        }
        return neutralizeContainers(neutralizeSurfaces(dynamic, dark), dark)
    }
    return stuffColorScheme(dark, state.accent)
}
/**
 * Keeps the status/navigation bar icon contrast in step with the chosen theme so light mode
 * never leaves white glyphs sitting on a near-white background.
 */
@Composable
public fun stuffSyncSystemBars(dark: Boolean) {
    val view = androidx.compose.ui.platform.LocalView.current
    if (view.isInEditMode) return
    androidx.compose.runtime.SideEffect {
        val activity = view.context as? android.app.Activity ?: return@SideEffect
        androidx.core.view.WindowCompat.getInsetsController(activity.window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
        StuffEdgeFade.refresh(activity)
    }
}

/**
 * Canonical theme wrapper for any screen. Sets the Material scheme, paints the theme background
 * so a light window theme can never leak through, and keeps the system bars legible.
 */
@Composable
fun StuffThemeRoot(content: @Composable () -> Unit) {
    val scheme = rememberStuffColorScheme()
    val hubState by StuffHubPrefs.stateFlow.collectAsState()
    // An app lock overlay owns the screen it covers, so the shell draws no chrome it could be
    // reached through. Not composed at all, because an invisible composable still takes touches.
    val chromeSuppressed by StuffChromeSuppression.suppressed.collectAsState()
    val view = androidx.compose.ui.platform.LocalView.current
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(context) {
        StuffImmersionStore.load(context)
        StuffImmersionStore.registerSyncReceiver(context)
    }
    if (!view.isInEditMode) {
        androidx.compose.runtime.SideEffect {
            val activity = view.context as? android.app.Activity ?: return@SideEffect
            activity.window?.setBackgroundDrawable(
                android.graphics.drawable.ColorDrawable(scheme.background.toArgb())
            )
        }
    }
    StuffSystemBarController(unifiedEnabled = hubState.unifiedStatusBarEnabled)

    val capsules = if (hubState.unifiedStatusBarEnabled || hubState.dynamicIslandEnabled) {
        rememberLiveCapsules(context)
    } else {
        emptyList()
    }
    val notifications = if (hubState.unifiedStatusBarEnabled) rememberStuffNotifications(context) else emptyList()
    val superHubItems = if (hubState.superHubEnabled) rememberSuperHubItems(context) else emptyList()
    val scope = rememberCoroutineScope()
    val shadeProgress = remember { Animatable(0f) }
    val shadeSpring = remember { spring<Float>(dampingRatio = 0.88f, stiffness = 400f) }
    var showLiveDeck by remember { mutableStateOf(false) }
    var showSuperHub by remember { mutableStateOf(false) }
    var shadeAnimJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var superHubHandleOffsetY by remember { mutableFloatStateOf(0f) }
    var shadeInitialPage by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        StuffOsShell.shadeCommands.collect { cmd ->
            when (cmd) {
                is ShadeCommand.StartDrag -> {
                    shadeAnimJob?.cancel()
                    showLiveDeck = false
                    showSuperHub = false
                    shadeInitialPage = cmd.page
                }
                is ShadeCommand.DragBy -> {
                    shadeAnimJob?.cancel()
                    shadeProgress.snapTo((shadeProgress.value + cmd.deltaFraction).coerceIn(0f, 1f))
                }
                is ShadeCommand.EndDrag -> {
                    val target = when {
                        cmd.lastDeltaPx > 12f -> 1f
                        cmd.lastDeltaPx < -12f -> 0f
                        shadeProgress.value < 0.5f -> 0f
                        else -> 1f
                    }
                    shadeAnimJob?.cancel()
                    shadeAnimJob = scope.launch {
                        shadeProgress.animateTo(target, shadeSpring)
                    }
                }
                is ShadeCommand.Open -> {
                    showLiveDeck = false
                    showSuperHub = false
                    shadeInitialPage = cmd.page
                    shadeAnimJob?.cancel()
                    shadeAnimJob = scope.launch {
                        shadeProgress.animateTo(1f, shadeSpring)
                    }
                }
                ShadeCommand.Close -> {
                    shadeAnimJob?.cancel()
                    shadeAnimJob = scope.launch {
                        shadeProgress.animateTo(0f, shadeSpring)
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        StuffOsShell.superHubRequests.collect {
            showLiveDeck = false
            shadeAnimJob?.cancel()
            shadeAnimJob = scope.launch { shadeProgress.snapTo(0f) }
            showSuperHub = true
        }
    }
    LaunchedEffect(chromeSuppressed) {
        if (!chromeSuppressed) return@LaunchedEffect
        // Anything open when the overlay appeared closes, so the chrome does not come back
        // wearing the panel the user left behind it.
        showLiveDeck = false
        showSuperHub = false
        shadeAnimJob?.cancel()
        shadeProgress.snapTo(0f)
        // A banner that arrived behind the overlay would otherwise be composed the moment the
        // chrome comes back, stale and out of context. It is already in the notification store.
        StuffBanners.current.value?.let { StuffBanners.dismiss(it.id) }
    }

    androidx.compose.material3.MaterialTheme(colorScheme = scheme) {
        androidx.compose.material3.Surface(
            color = scheme.background,
            modifier = Modifier.fillMaxSize()
        ) {
            StuffGlassHost(
                modifier = Modifier.fillMaxSize(),
                overlay = {
                    if (hubState.unifiedStatusBarEnabled && !chromeSuppressed) {
                        StuffLiveDeckOverlay(
                            visible = showLiveDeck,
                            capsules = capsules,
                            onDismiss = { showLiveDeck = false }
                        )
                        val screenHeightPx = context.resources.displayMetrics.heightPixels.toFloat().coerceAtLeast(1f)
                        StuffSplitShadeOverlay(
                            revealProgress = shadeProgress.value,
                            initialPage = shadeInitialPage,
                            notifications = notifications,
                            onDragFractionDelta = { deltaFrac ->
                                StuffOsShell.dragShadeBy(deltaFrac)
                            },
                            onDragDelta = { deltaPx ->
                                StuffOsShell.dragShadeBy(deltaPx * StuffOsShell.SHADE_DRAG_MULTIPLIER / screenHeightPx)
                            },
                            onDragEnd = { lastDeltaPx ->
                                StuffOsShell.endShadeDrag(lastDeltaPx)
                            },
                            onDismiss = {
                                StuffOsShell.closeShade()
                            }
                        )
                    }
                    if (hubState.superHubEnabled && !chromeSuppressed) {
                        StuffSuperHubEdgeTab(
                            itemCount = superHubItems.size,
                            onLeft = hubState.superHubOnLeft,
                            offsetY = superHubHandleOffsetY,
                            onOffsetYChange = { superHubHandleOffsetY = it },
                            onOpen = { showSuperHub = true },
                            modifier = Modifier.align(
                                if (hubState.superHubOnLeft) androidx.compose.ui.Alignment.CenterStart
                                else androidx.compose.ui.Alignment.CenterEnd
                            )
                        )
                        StuffSuperHubDrawer(
                            visible = showSuperHub,
                            items = superHubItems,
                            onLeft = hubState.superHubOnLeft,
                            anchorOffsetY = superHubHandleOffsetY,
                            onDismiss = { showSuperHub = false }
                        )
                    }
                    if (!chromeSuppressed) {
                        StuffBannerHost(
                            modifier = Modifier.align(androidx.compose.ui.Alignment.TopCenter)
                        )
                    }
                }
            ) { sourceModifier ->
                Box(modifier = sourceModifier.fillMaxSize()) {
                    content()
                    if (hubState.unifiedStatusBarEnabled && !chromeSuppressed) {
                        StuffUnifiedStatusBar(
                            capsules = capsules,
                            notificationCount = notifications.size,
                            onOpenLiveDeck = {
                                scope.launch { shadeProgress.snapTo(0f) }
                                showLiveDeck = !showLiveDeck
                            },
                            onOpenShade = { page ->
                                StuffOsShell.openShade(page)
                            },
                            modifier = Modifier.align(androidx.compose.ui.Alignment.TopCenter),
                            showLiveCapsules = !hubState.dynamicIslandEnabled
                        )
                    }
                    if (hubState.dynamicIslandEnabled && !chromeSuppressed) {
                        StuffDynamicIsland(
                            modifier = Modifier.align(androidx.compose.ui.Alignment.TopCenter),
                            geometry = StuffIslandGeometry.resolve(
                                offsetY = hubState.dynamicIslandOffsetY,
                                widthScale = hubState.dynamicIslandWidthScale,
                                heightDp = hubState.dynamicIslandHeightDp
                            ),
                            idlePill = hubState.dynamicIslandIdlePill,
                            capsules = capsules
                        )
                    }
                }
            }
        }
    }
}
