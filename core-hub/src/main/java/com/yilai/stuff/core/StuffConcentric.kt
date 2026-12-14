package com.yilai.stuff.core

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Concentric corner radii for nested surfaces.
 *
 * Giving a child the same radius as its parent makes the corner gap bulge: 4dp of padding
 * reads as ~6dp at the corner, and even a 1dp border pushes the child in. Plain subtraction
 * (outer - padding) fixes small insets but collapses to a square corner once the padding gets
 * past half the radius, so the rule is piecewise instead:
 *
 *  - concentric zone, inset <= 0.5R: child = R - inset
 *  - floor zone, inset <= 1.25R: child = 0.5R
 *  - transition, inset < 2R: linear from 0.5R back to the child's own radius
 *  - independent, inset >= 2R: child keeps its own radius
 *
 * The inset must include the border width, not just padding.
 */
object StuffConcentric {

    fun innerRadius(outerRadius: Dp, inset: Dp, ownRadius: Dp): Dp {
        val outer = outerRadius.value
        val own = ownRadius.value
        if (outer <= 0f) return ownRadius
        val d = inset.value.coerceAtLeast(0f)
        val inner = when {
            d <= 0.5f * outer -> outer - d
            d <= 1.25f * outer -> 0.5f * outer
            d < 2f * outer -> {
                val t = ((d - 1.25f * outer) / (0.75f * outer)).coerceIn(0f, 1f)
                (0.5f * outer) + t * (own - 0.5f * outer)
            }
            else -> own
        }
        return inner.coerceAtLeast(0f).dp
    }

    fun innerRadius(outerRadius: Dp, borderWidth: Dp, padding: Dp, ownRadius: Dp): Dp =
        innerRadius(outerRadius, borderWidth + padding, ownRadius)

    fun innerShape(outerRadius: Dp, borderWidth: Dp, padding: Dp, ownRadius: Dp): RoundedCornerShape =
        RoundedCornerShape(innerRadius(outerRadius, borderWidth, padding, ownRadius))
}

/** What a container tells its children about itself, so they can stay concentric with it. */
data class StuffConcentricContext(
    val outerRadius: Dp,
    val inset: Dp
)

val LocalStuffConcentric = compositionLocalOf<StuffConcentricContext?> { null }

/**
 * Publishes a container's radius and inset to everything inside it. Any nested surface can then
 * ask for [nestedShape] and stay visually balanced when the container's radius, border or
 * padding changes.
 */
@Composable
fun StuffConcentricScope(
    outerRadius: Dp,
    borderWidth: Dp,
    padding: Dp,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(
        LocalStuffConcentric provides StuffConcentricContext(
            outerRadius = outerRadius,
            inset = borderWidth + padding
        ),
        content = content
    )
}

/**
 * Shape for a nested surface: concentric with the enclosing container when there is one, and the
 * given standalone radius when there is not.
 */
@Composable
fun nestedShape(ownRadius: Dp = StuffRadii.medium): RoundedCornerShape {
    val context = LocalStuffConcentric.current ?: return RoundedCornerShape(ownRadius)
    return RoundedCornerShape(StuffConcentric.innerRadius(context.outerRadius, context.inset, ownRadius))
}

/** Clips to the concentric shape of whatever container this sits in. */
@Composable
fun Modifier.nestedClip(ownRadius: Dp = StuffRadii.medium): Modifier =
    clip(nestedShape(ownRadius))
