package com.yilai.stuff.core

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp

/**
 * Shared swipe-to-delete row used across mini-apps. Swipe left to delete, optionally swipe right
 * to archive. Colors come from the theme (error for delete), never hardcoded. The row snaps back
 * after the gesture; the caller removes the item from its list (and may show a confirm dialog first).
 */
@Composable
fun StuffSwipeToDelete(
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onArchive: (() -> Unit)? = null,
    isArchived: Boolean = false,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.EndToStart -> {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onDelete()
                    false
                }
                SwipeToDismissBoxValue.StartToEnd -> {
                    if (onArchive != null) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onArchive()
                    }
                    false
                }
                else -> false
            }
        }
    )

    SwipeToDismissBox(
        state = dismissState,
        modifier = modifier,
        enableDismissFromStartToEnd = enabled && onArchive != null,
        enableDismissFromEndToStart = enabled,
        backgroundContent = {
            val dir = dismissState.dismissDirection
            val bg: Color
            val align: Alignment
            val icon: ImageVector?
            when (dir) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    bg = MaterialTheme.colorScheme.primaryContainer
                    align = Alignment.CenterStart
                    icon = if (isArchived) Icons.Default.Unarchive else Icons.Default.Archive
                }
                SwipeToDismissBoxValue.EndToStart -> {
                    bg = MaterialTheme.colorScheme.error
                    align = Alignment.CenterEnd
                    icon = Icons.Default.Delete
                }
                else -> {
                    bg = Color.Transparent
                    align = Alignment.Center
                    icon = null
                }
            }
            Box(
                contentAlignment = align,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(bg)
                    .padding(horizontal = 24.dp)
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (dir == SwipeToDismissBoxValue.EndToStart) {
                            MaterialTheme.colorScheme.onError
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        }
                    )
                }
            }
        },
        content = { content() }
    )
}