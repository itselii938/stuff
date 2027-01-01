package com.yilai.stuff.core

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Shared bottom-anchored Stuff modal popup matching the system "Save to Passwords" autofill
 * sheet: rounded liquid-glass surface, drag handle, clear title, optional body/content, and
 * stacked full-width pill actions.
 */
@Composable
fun StuffPopup(
    onDismissRequest: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    primaryLabel: String? = null,
    onPrimaryClick: (() -> Unit)? = null,
    primaryEnabled: Boolean = true,
    destructive: Boolean = false,
    secondaryLabel: String? = null,
    onSecondaryClick: (() -> Unit)? = onDismissRequest,
    secondaryEnabled: Boolean = true,
    tertiaryLabel: String? = null,
    onTertiaryClick: (() -> Unit)? = null,
    tertiaryDestructive: Boolean = false,
    dismissOnBackPress: Boolean = true,
    dismissOnScrimClick: Boolean = true,
    scrollableContent: Boolean = true,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    StuffPopupSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        dismissOnBackPress = dismissOnBackPress,
        dismissOnScrimClick = dismissOnScrimClick,
        maxHeightFraction = 0.88f,
    ) {
        Text(
            text = rememberImmersed(title),
            fontSize = 20.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface,
        )
        val hasMessage = !message.isNullOrBlank()
        if (hasMessage || content != null) {
            Spacer(Modifier.height(if (hasMessage) 8.dp else 14.dp))
            val bodyMod = if (scrollableContent) {
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            } else {
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
            }
            Column(
                modifier = bodyMod,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (hasMessage) {
                    Text(
                        text = rememberImmersed(message!!),
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = scheme.onSurfaceVariant,
                    )
                    if (content != null) {
                        Spacer(Modifier.height(4.dp))
                    }
                }
                if (content != null) {
                    content()
                }
            }
        }
        if (primaryLabel != null || secondaryLabel != null || tertiaryLabel != null) {
            Spacer(Modifier.height(18.dp))
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (primaryLabel != null && onPrimaryClick != null) {
                    Button(
                        onClick = onPrimaryClick,
                        enabled = primaryEnabled,
                        shape = StuffRadii.pillShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (destructive) scheme.error else scheme.primary,
                            contentColor = if (destructive) scheme.onError else scheme.onPrimary,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Text(
                            text = primaryLabel,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                if (secondaryLabel != null && onSecondaryClick != null) {
                    FilledTonalButton(
                        onClick = onSecondaryClick,
                        enabled = secondaryEnabled,
                        shape = StuffRadii.pillShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = scheme.surfaceContainerHigh,
                            contentColor = scheme.onSurface,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Text(
                            text = secondaryLabel,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
                if (tertiaryLabel != null && onTertiaryClick != null) {
                    TextButton(
                        onClick = onTertiaryClick,
                        shape = StuffRadii.pillShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp),
                    ) {
                        Text(
                            text = tertiaryLabel,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (tertiaryDestructive) scheme.error else scheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Shared bottom-anchored modal sheet container with scrim, [BackHandler], swipe-down dismiss,
 * drag handle, IME/navigation padding, and [StuffLiquidGlassSurface] ([StuffGlassVariant.SHEET]).
 */
@Composable
fun StuffPopupSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    dismissOnBackPress: Boolean = true,
    dismissOnScrimClick: Boolean = true,
    maxHeightFraction: Float = 0.88f,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val dragOffsetY = remember { Animatable(0f) }
    val screenHeightDp = LocalConfiguration.current.screenHeightDp.dp
    val maxSheetHeight = screenHeightDp * maxHeightFraction.coerceIn(0.3f, 0.95f)

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = dismissOnBackPress,
            dismissOnClickOutside = false,
        ),
    ) {
        BackHandler(enabled = dismissOnBackPress) {
            onDismissRequest()
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.56f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = dismissOnScrimClick,
                    onClick = onDismissRequest,
                )
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            StuffLiquidGlassSurface(
                modifier = modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .heightIn(max = maxSheetHeight)
                    .offset { IntOffset(0, dragOffsetY.value.roundToInt().coerceAtLeast(0)) }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { delta ->
                            scope.launch {
                                dragOffsetY.snapTo((dragOffsetY.value + delta).coerceAtLeast(0f))
                            }
                        },
                        onDragStopped = { velocity ->
                            if (dragOffsetY.value > 180f || velocity > 900f) {
                                onDismissRequest()
                                scope.launch { dragOffsetY.snapTo(0f) }
                            } else {
                                scope.launch {
                                    dragOffsetY.animateTo(0f, StuffSprings.spatialFast())
                                }
                            }
                        },
                    ),
                shape = StuffRadii.largeShape,
                variant = StuffGlassVariant.SHEET,
                hazeState = null,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(36.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(scheme.onSurfaceVariant.copy(alpha = 0.34f)),
                    )
                    Spacer(Modifier.height(14.dp))
                    content()
                }
            }
        }
    }
}
