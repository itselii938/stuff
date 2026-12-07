package com.yilai.stuff.kit

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Spacing and sizing for every mini-app. If a screen needs a number that is not here,
 * the number is wrong or the token set is missing one, not the screen.
 */
object StuffSpace {
    /** Screen gutter, left and right, on every screen. */
    val gutter: Dp = 20.dp
    /** Gutter inside a card. */
    val gutterTight: Dp = 16.dp
    /** Floating header band height. */
    val header: Dp = 56.dp
    /** List row height. Same everywhere. */
    val row: Dp = 72.dp
    /** Gap between rows and sections. */
    val gap: Dp = 12.dp
    val gapTight: Dp = 8.dp
    /** Leading slot inside a row. */
    val leading: Dp = 22.dp
    /** Circular control: bubble, icon button, small action. */
    val control: Dp = 44.dp
    val hairline: Dp = 1.dp
    /** Search band height when expanded. */
    val searchBand: Dp = 44.dp
}

/** Type scale: title 22/28, body 16/22, secondary 13/18, label 11/14 tracked. */
object StuffType {
    val title = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp
    )
    val body = TextStyle(fontSize = 16.sp, lineHeight = 22.sp)
    val secondary = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)
    val label = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.8.sp,
        fontWeight = FontWeight.Medium
    )
}

/**
 * One hairline weight for the whole product: 13% of the ink. It flips with the theme instead of
 * always being white, so the border is visible on a light canvas and does not turn grey on dark.
 */
@Composable
fun stuffHairline(): Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.13f)
