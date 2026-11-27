package com.eli.camera

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.withSign

@Composable
fun PermissionRationale(
    evaluation: CameraPermissionEvaluation,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f))
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.22f),
                        RoundedCornerShape(28.dp)
                    )
                    .padding(horizontal = 24.dp, vertical = 28.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PhotoCamera,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(42.dp)
                    )
                }
                Text(
                    text = "Camera Access",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = evaluation.message,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = {
                        if (evaluation.action == PermissionUiAction.OPEN_SETTINGS) {
                            onOpenSettings()
                        } else {
                            onRequestPermission()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("permission_primary_button")
                ) {
                    Text(evaluation.primaryButtonLabel)
                }
                if (evaluation.action == PermissionUiAction.OPEN_SETTINGS) {
                    OutlinedButton(
                        onClick = onRequestPermission,
                        modifier = Modifier.testTag("permission_retry_button")
                    ) {
                        Text("Retry Permission")
                    }
                }
            }
        }
    }
}

@Composable
fun LensSwitcherPills(
    options: List<LensPresetOption>,
    activePreset: LensPreset?,
    onSelectPreset: (LensPresetOption) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val visibleOptions = options.filter { it.isVisible }
    if (visibleOptions.isEmpty()) return

    Row(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(24.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .testTag("lens_switcher_row"),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        visibleOptions.forEach { option ->
            val isSelected = activePreset == option.preset
            val containerColor = when {
                isSelected -> MaterialTheme.colorScheme.primary
                option.isSupported -> Color.White.copy(alpha = 0.12f)
                else -> Color.White.copy(alpha = 0.05f)
            }
            val textColor = when {
                isSelected -> MaterialTheme.colorScheme.onPrimary
                option.isSupported -> Color.White
                else -> Color.White.copy(alpha = 0.45f)
            }

            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(containerColor)
                    .then(
                        if (!option.isSupported) {
                            Modifier.border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                        } else {
                            Modifier
                        }
                    )
                    .clickable(enabled = enabled) { onSelectPreset(option) }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .alpha(if (option.isSupported) 1f else 0.7f)
                    .testTag("lens_pill_${option.preset.name}")
                    .semantics {
                        selected = isSelected
                        stateDescription = when {
                            !option.isSupported -> "Unavailable"
                            isSelected -> "Selected"
                            else -> "Available"
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = option.displayLabel,
                    color = textColor,
                    fontSize = 12.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}

@Composable
fun ExtensionSelectorBar(
    requestedOption: CameraExtensionOption,
    resolution: ExtensionResolution,
    supportedOptions: Set<CameraExtensionOption>,
    cameraMode: CameraMode,
    onSelectOption: (CameraExtensionOption) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val isVideo = cameraMode == CameraMode.VIDEO
    Column(
        modifier = modifier.testTag("extension_selector_bar"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier
                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CameraExtensionOption.entries.forEach { option ->
                val isSupportedOnLens = option == CameraExtensionOption.OFF || option in supportedOptions
                val isActive = if (isVideo) {
                    option == CameraExtensionOption.OFF
                } else {
                    resolution.effectiveOption == option
                }
                val isRequested = requestedOption == option
                val bgColor = when {
                    isActive -> MaterialTheme.colorScheme.primary
                    isRequested && !isVideo -> Color.White.copy(alpha = 0.2f)
                    else -> Color.Transparent
                }
                val textColor = when {
                    isVideo && option != CameraExtensionOption.OFF -> Color.White.copy(alpha = 0.35f)
                    isActive -> MaterialTheme.colorScheme.onPrimary
                    !isSupportedOnLens -> Color.White.copy(alpha = 0.45f)
                    else -> Color.White
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(bgColor)
                        .clickable(enabled = enabled && !isVideo) { onSelectOption(option) }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag("ext_chip_${option.name}")
                        .semantics {
                            selected = isActive
                            stateDescription = when {
                                isVideo && option != CameraExtensionOption.OFF -> "Disabled in video"
                                !isSupportedOnLens -> "Unavailable on lens"
                                isActive -> "Active"
                                else -> "Inactive"
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = option.label,
                        color = textColor,
                        fontSize = 11.sp,
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        Text(
            text = resolution.statusBadge,
            color = if (resolution.fallbackReason != ExtensionFallbackReason.NONE) {
                Color(0xFFFFD54F)
            } else {
                Color.White.copy(alpha = 0.85f)
            },
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 2.dp)
                .testTag("extension_status_badge")
        )
    }
}

@Composable
fun MicStatusPill(
    hasMicAccess: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (hasMicAccess) Color.Black.copy(alpha = 0.5f)
                else Color(0xFFB71C1C).copy(alpha = 0.75f)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
            .testTag("mic_status_pill"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = if (hasMicAccess) Icons.Default.Mic else Icons.Default.MicOff,
            contentDescription = if (hasMicAccess) "Microphone enabled" else "Microphone muted",
            tint = Color.White,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = if (hasMicAccess) "Audio On" else "Muted • Tap to enable mic",
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun RuleOfThirdsGrid() {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val width = size.width
        val height = size.height

        drawLine(
            color = Color.White.copy(alpha = 0.5f),
            start = Offset(width / 3, 0f),
            end = Offset(width / 3, height),
            strokeWidth = 1.dp.toPx()
        )
        drawLine(
            color = Color.White.copy(alpha = 0.5f),
            start = Offset(2 * width / 3, 0f),
            end = Offset(2 * width / 3, height),
            strokeWidth = 1.dp.toPx()
        )

        drawLine(
            color = Color.White.copy(alpha = 0.5f),
            start = Offset(0f, height / 3),
            end = Offset(width, height / 3),
            strokeWidth = 1.dp.toPx()
        )
        drawLine(
            color = Color.White.copy(alpha = 0.5f),
            start = Offset(0f, 2 * height / 3),
            end = Offset(width, 2 * height / 3),
            strokeWidth = 1.dp.toPx()
        )
    }
}

/**
 * Interactive zoom badge supporting hold-and-drag continuous zoom from [minZoom] (e.g. 0.6x) to
 * [maxZoom] (100.0x) in 0.1x increments with adaptive logarithmic drag sensitivity so higher
 * zoom levels can be reached cleanly in one smooth gesture.
 */
@Composable
fun HoldDragZoomControl(
    displayZoom: Float,
    minZoom: Float,
    maxZoom: Float,
    lensStopZooms: List<Float>,
    onZoomChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val spanPx = remember(density) { with(density) { 260.dp.toPx() } }
    val latestZoom by rememberUpdatedState(displayZoom)
    val latestMin by rememberUpdatedState(minZoom)
    val latestMax by rememberUpdatedState(maxZoom)
    val latestOnZoomChange by rememberUpdatedState(onZoomChange)

    var isScrubbing by remember { mutableStateOf(false) }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AnimatedVisibility(
            visible = isScrubbing,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    text = CameraPolicy.formatZoomLabel(displayZoom),
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                val progress = ((ln(displayZoom.coerceIn(minZoom, maxZoom).toDouble()) -
                    ln(minZoom.toDouble())) /
                    (ln(maxZoom.toDouble()) - ln(minZoom.toDouble())).coerceAtLeast(0.01)).toFloat()
                    .coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .width(220.dp)
                        .height(18.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cy = size.height / 2f
                        drawLine(
                            color = Color.White.copy(alpha = 0.28f),
                            start = Offset(0f, cy),
                            end = Offset(size.width, cy),
                            strokeWidth = 3.dp.toPx()
                        )
                        drawLine(
                            color = Color(0xFFFFD54F),
                            start = Offset(0f, cy),
                            end = Offset(size.width * progress, cy),
                            strokeWidth = 3.dp.toPx()
                        )
                        val lMin = ln(minZoom.toDouble())
                        val lMax = ln(maxZoom.toDouble())
                        (lensStopZooms + listOf(10f, 50f, 100f)).distinct().forEach { mark ->
                            if (mark in minZoom..maxZoom) {
                                val f = ((ln(mark.toDouble()) - lMin) / (lMax - lMin)).toFloat()
                                val x = (size.width * f).coerceIn(2f, size.width - 2f)
                                drawLine(
                                    color = Color.White.copy(alpha = 0.7f),
                                    start = Offset(x, cy - 5.dp.toPx()),
                                    end = Offset(x, cy + 5.dp.toPx()),
                                    strokeWidth = 1.5.dp.toPx()
                                )
                            }
                        }
                        drawCircle(
                            color = Color.White,
                            radius = 6.dp.toPx(),
                            center = Offset(size.width * progress, cy)
                        )
                    }
                }
                Row(
                    modifier = Modifier.width(220.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(CameraPolicy.formatPresetLabel(minZoom), color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp)
                    Text("Drag for 0.6x–100x", color = Color.White.copy(alpha = 0.65f), fontSize = 10.sp)
                    Text("100x", color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp)
                }
            }
        }

        if (isScrubbing || abs(displayZoom - 1f) > 0.001f) {
        Text(
            text = CameraPolicy.formatZoomLabel(displayZoom),
            color = if (isScrubbing) Color(0xFFFFD54F) else Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .clip(CircleShape)
                .background(
                    if (isScrubbing) Color.Black.copy(alpha = 0.78f)
                    else Color.Black.copy(alpha = 0.5f)
                )
                .then(
                    if (isScrubbing) Modifier.border(1.dp, Color(0xFFFFD54F), CircleShape)
                    else Modifier
                )
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startTime = System.currentTimeMillis()
                        val startX = down.position.x
                        var scrubbing = false
                        var anchorZoom = latestZoom
                        var anchorX = startX
                        var lastSnapped = latestZoom

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break

                            val dx = change.position.x - startX
                            val dy = change.position.y - down.position.y
                            val heldMs = System.currentTimeMillis() - startTime
                            if (!scrubbing && (heldMs >= 160L || abs(dx) > 12f)) {
                                scrubbing = true
                                isScrubbing = true
                                anchorZoom = latestZoom
                                anchorX = change.position.x
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                            if (scrubbing) {
                                change.consume()
                                // Combine horizontal drag + optional vertical pull-up for single-hand comfort
                                val effectiveDeltaPx = (change.position.x - anchorX) - (dy * 0.25f)
                                val next = CameraPolicy.applyAdaptiveZoomDrag(
                                    startZoom = anchorZoom,
                                    dragPx = effectiveDeltaPx,
                                    spanPx = spanPx,
                                    minZoom = latestMin,
                                    maxZoom = latestMax
                                )
                                if (next != lastSnapped) {
                                    if (lensStopZooms.any { stop ->
                                            (lastSnapped < stop && next >= stop) || (lastSnapped >= stop && next < stop)
                                        }
                                    ) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    lastSnapped = next
                                    latestOnZoomChange(next)
                                }
                            }
                        }
                        isScrubbing = false
                    }
                }
                .padding(horizontal = 12.dp, vertical = 5.dp)
                .testTag("camera_zoom_badge")
        )
        }
    }
}
