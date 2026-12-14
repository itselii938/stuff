package com.yilai.stuff.kit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yilai.stuff.core.StuffSprings

/**
 * The fold fraction of the chrome: 0 is the full header with the search band, 1 is the bare
 * 56dp header.
 *
 * [StuffMiniAppScreen] uses it, and so does any screen that builds its own body (Music, Camera,
 * a viewfinder) but still wants the same header to fold at the same point in the scroll. One
 * formula, one spring, so two screens can never disagree about when the chrome goes away.
 */
@Composable
fun rememberStuffChromeFraction(collapse: Float, pinned: Boolean): Float {
    val pinT by animateFloatAsState(
        targetValue = if (pinned) 0f else 1f,
        animationSpec = StuffSprings.spatial(),
        label = "chromeFraction"
    )
    return (if (pinned) pinT else collapse).coerceIn(0f, 1f)
}

/** Height of the header with the search band present, or the bare band without it. */
fun stuffHeaderHeight(hasSearch: Boolean): Dp =
    StuffSpace.header + if (hasSearch) StuffSpace.gapTight + StuffSpace.searchBand else 0.dp

/** Scroll offset past which the chrome is fully folded, in pixels. */
const val StuffCollapseDistance: Float = 96f
