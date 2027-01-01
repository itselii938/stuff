package com.yilai.stuff.core

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Dynamic Island: wraps the physical top-center camera cutout in one seamless black shape.
 * Collapsed splits icon left and live status right around the cutout hole; expanded pushes all
 * content cleanly below the cutout and renders tailored controls per capsule type.
 *
 * Tap collapsed to expand; long-press collapsed or expanded card to open the owning app;
 * swipe up, tap outside, or press Back to collapse.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StuffDynamicIsland(
    modifier: Modifier = Modifier,
    geometry: StuffIslandGeometry = StuffIslandGeometry.DEFAULT,
    idlePill: Boolean = false,
    capsules: List<StuffLiveCapsule>? = null,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current

    var localCapsules by remember {
        mutableStateOf(capsules ?: StuffLiveCapsuleStore.readAll(context))
    }
    if (capsules == null) {
        DisposableEffect(context) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    localCapsules = StuffLiveCapsuleStore.readAll(context)
                }
            }
            runCatching {
                context.registerReceiver(
                    receiver,
                    IntentFilter(StuffLiveCapsuleStore.ACTION_CAPSULES_CHANGED),
                    Context.RECEIVER_NOT_EXPORTED
                )
            }
            onDispose { runCatching { context.unregisterReceiver(receiver) } }
        }
    }

    val activeCapsules = capsules ?: localCapsules
    val cutoutInsetTopPx = WindowInsets.displayCutout.getTop(density)
    val cutout = remember(view, configuration, density, cutoutInsetTopPx) {
        val dc = view.rootWindowInsets?.displayCutout
        val screenW = view.width.takeIf { it > 0 } ?: context.resources.displayMetrics.widthPixels
        val candidates = dc?.boundingRects?.takeIf { it.isNotEmpty() }
            ?: listOfNotNull(dc?.boundingRectTop)
        val topCenter = candidates.firstOrNull { rect ->
            rect.width() > 0 &&
                rect.height() > 0 &&
                rect.top < 240 &&
                rect.centerX() in (screenW * 0.30f).toInt()..(screenW * 0.70f).toInt()
        }
        if (topCenter != null) {
            with(density) {
                StuffIslandCutout(
                    topDp = topCenter.top.toDp().value,
                    bottomDp = topCenter.bottom.toDp().value,
                    widthDp = topCenter.width().toDp().value,
                )
            }
        } else {
            StuffIslandCutout()
        }
    }
    val layout = remember(cutout, geometry.offsetY) {
        StuffIslandGeometry.resolveLayout(cutout, geometry.offsetY)
    }

    var expanded by remember { mutableStateOf(false) }
    var selectedIndex by remember { mutableIntStateOf(0) }
    var replyingCapsuleId by remember { mutableStateOf<String?>(null) }
    var replyText by remember { mutableStateOf("") }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val hasLiveTicker = activeCapsules.any {
        it.isRunning && (it.chronometerBaseMs != null || (it.durationMs != null && it.positionMs != null))
    }
    LaunchedEffect(hasLiveTicker, expanded, activeCapsules.size) {
        if (!hasLiveTicker) return@LaunchedEffect
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(500L)
        }
    }

    if (activeCapsules.isEmpty()) {
        LaunchedEffect(Unit) {
            expanded = false
            selectedIndex = 0
            replyingCapsuleId = null
            replyText = ""
        }
        if (!idlePill) return
        Box(
            modifier = modifier.padding(top = layout.anchorTopDp.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.Black,
                modifier = Modifier.size(
                    width = (layout.cutoutGapWidthDp + 44f).coerceAtLeast(80f).dp,
                    height = layout.collapsedHeightDp.dp,
                ),
            ) {}
        }
        return
    }

    val safeIndex = selectedIndex.coerceIn(0, activeCapsules.lastIndex)
    val active = activeCapsules[safeIndex]
    val accent = Color(StuffLiveCapsuleProgress.visibleAccentArgb(active.accentArgb))
    val timerText = formatCapsuleTimer(active, nowMs)
    LaunchedEffect(active.id, active.positionMs, active.positionUpdatedAtMs, active.isRunning) {
        nowMs = System.currentTimeMillis()
    }
    val collapsedMusicProgress = if (active.appId == "music") {
        StuffLiveCapsuleProgress.effectiveProgress(active, nowMs)?.coerceIn(0f, 1f)
    } else null

    if (!expanded) {
        Box(
            modifier = modifier.padding(top = layout.anchorTopDp.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.Black,
                    modifier = Modifier
                        .height(layout.collapsedHeightDp.dp)
                        .animateContentSize(spring(dampingRatio = 0.82f, stiffness = 420f))
                        .combinedClickable(
                            onClick = { expanded = true },
                            onLongClick = {
                                if (active.appId.isNotBlank()) {
                                    MiniAppWindowLauncher.launch(context, active.appId)
                                }
                            },
                        ),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (collapsedMusicProgress != null) {
                            Canvas(modifier = Modifier.matchParentSize()) {
                                val fillW = size.width * collapsedMusicProgress
                                drawRect(
                                    color = accent.copy(alpha = if (active.isRunning) 0.42f else 0.24f),
                                    topLeft = Offset.Zero,
                                    size = Size(fillW, size.height),
                                )
                                val barH = 2.5.dp.toPx()
                                drawRect(
                                    color = Color.White.copy(alpha = 0.14f),
                                    topLeft = Offset(0f, size.height - barH),
                                    size = Size(size.width, barH),
                                )
                                drawRect(
                                    color = accent.copy(alpha = if (active.isRunning) 0.95f else 0.60f),
                                    topLeft = Offset(0f, size.height - barH),
                                    size = Size(fillW, barH),
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                        Icon(
                            imageVector = capsuleIcon(active.iconKey),
                            contentDescription = active.title,
                            tint = if (active.isRunning) accent else Color.White.copy(alpha = 0.6f),
                            modifier = Modifier.size(16.dp),
                        )
                        if (layout.cutoutGapWidthDp > 0f) {
                            Spacer(Modifier.width(layout.cutoutGapWidthDp.dp))
                        } else {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = active.title,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 110.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        CollapsedRightWing(
                            capsule = active,
                            accent = accent,
                            timerText = timerText,
                            nowMs = nowMs,
                        )
                        }
                    }
                }

                if (activeCapsules.size >= 2) {
                    val secondaryIndex = if (safeIndex == 0) 1 else 0
                    val secondary = activeCapsules[secondaryIndex]
                    Surface(
                        shape = CircleShape,
                        color = Color.Black,
                        modifier = Modifier
                            .size(layout.collapsedHeightDp.dp)
                            .combinedClickable(
                                onClick = {
                                    selectedIndex = secondaryIndex
                                    expanded = true
                                },
                                onLongClick = {
                                    if (secondary.appId.isNotBlank()) {
                                        MiniAppWindowLauncher.launch(context, secondary.appId)
                                    }
                                },
                            ),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = capsuleIcon(secondary.iconKey),
                                contentDescription = secondary.title,
                                tint = Color(StuffLiveCapsuleProgress.visibleAccentArgb(secondary.accentArgb)),
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
            }
        }
        return
    }

    var dragOffsetY by remember(active.id) { mutableFloatStateOf(0f) }
    var musicScrubbing by remember(active.id) { mutableStateOf(false) }
    var musicScrubFraction by remember(active.id) { mutableFloatStateOf(0f) }
    var pendingSeekFraction by remember(active.id) { mutableStateOf<Float?>(null) }
    LaunchedEffect(active.positionMs, active.positionUpdatedAtMs) {
        pendingSeekFraction = null
    }
    val expandedMusicProgress = if (active.appId == "music") {
        when {
            musicScrubbing -> musicScrubFraction.coerceIn(0f, 1f)
            pendingSeekFraction != null -> pendingSeekFraction!!.coerceIn(0f, 1f)
            else -> StuffLiveCapsuleProgress.effectiveProgress(active, nowMs)?.coerceIn(0f, 1f)
        }
    } else null
    val collapseThresholdPx = with(density) { 48.dp.toPx() }
    val collapse: () -> Unit = {
        expanded = false
        dragOffsetY = 0f
        replyingCapsuleId = null
        replyText = ""
    }

    BackHandler(enabled = true) { collapse() }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.28f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = collapse,
                ),
        )

        Surface(
            shape = RoundedCornerShape(32.dp),
            color = Color.Black,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = layout.anchorTopDp.dp, start = 12.dp, end = 12.dp)
                .offset { IntOffset(0, dragOffsetY.roundToInt()) }
                .fillMaxWidth()
                .widthIn(max = 380.dp)
                .animateContentSize(spring(dampingRatio = 0.82f, stiffness = 400f))
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                    onLongClick = {
                        if (active.appId.isNotBlank()) {
                            collapse()
                            MiniAppWindowLauncher.launch(context, active.appId)
                        }
                    },
                )
                .pointerInput(collapseThresholdPx) {
                    var lastDelta = 0f
                    detectVerticalDragGestures(
                        onDragStart = {
                            dragOffsetY = 0f
                            lastDelta = 0f
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            dragOffsetY = (dragOffsetY + dragAmount).coerceIn(-collapseThresholdPx * 2.2f, 20f)
                            lastDelta = dragAmount
                        },
                        onDragEnd = {
                            if (dragOffsetY < -collapseThresholdPx || lastDelta < -14f) {
                                collapse()
                            } else {
                                dragOffsetY = 0f
                            }
                        },
                        onDragCancel = { dragOffsetY = 0f },
                    )
                },
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                if (expandedMusicProgress != null) {
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val fillW = size.width * expandedMusicProgress
                        drawRect(
                            color = accent.copy(alpha = if (active.isRunning) 0.30f else 0.18f),
                            topLeft = Offset.Zero,
                            size = Size(fillW, size.height),
                        )
                        if (expandedMusicProgress > 0.01f && expandedMusicProgress < 0.99f) {
                            val edgeW = 2.dp.toPx()
                            drawRect(
                                color = accent.copy(alpha = if (active.isRunning) 0.55f else 0.30f),
                                topLeft = Offset((fillW - edgeW).coerceAtLeast(0f), 0f),
                                size = Size(edgeW, size.height),
                            )
                        }
                        val barH = 3.5.dp.toPx()
                        drawRect(
                            color = Color.White.copy(alpha = 0.12f),
                            topLeft = Offset(0f, size.height - barH),
                            size = Size(size.width, barH),
                        )
                        drawRect(
                            color = accent.copy(alpha = if (active.isRunning) 0.95f else 0.60f),
                            topLeft = Offset(0f, size.height - barH),
                            size = Size(fillW, barH),
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            top = layout.expandedContentTopDp.dp,
                            start = 18.dp,
                            end = 18.dp,
                            bottom = 16.dp,
                        ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                if (activeCapsules.size >= 2) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        activeCapsules.take(3).forEachIndexed { idx, item ->
                            val selected = idx == safeIndex
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (selected) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.06f),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(28.dp)
                                    .clickable {
                                        selectedIndex = idx
                                        replyingCapsuleId = null
                                        replyText = ""
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = capsuleIcon(item.iconKey),
                                        contentDescription = null,
                                        tint = Color(StuffLiveCapsuleProgress.visibleAccentArgb(item.accentArgb)),
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) Color.White else Color.White.copy(alpha = 0.65f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                // Header row (long-press anywhere on card or tap header opens the owning app)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .combinedClickable(
                            onClick = {
                                if (active.appId.isNotBlank()) {
                                    collapse()
                                    MiniAppWindowLauncher.launch(context, active.appId)
                                }
                            },
                            onLongClick = {
                                if (active.appId.isNotBlank()) {
                                    collapse()
                                    MiniAppWindowLauncher.launch(context, active.appId)
                                }
                            },
                        )
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = capsuleIcon(active.iconKey),
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = active.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (active.subtitle.isNotBlank()) {
                            Text(
                                text = active.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.68f),
                                maxLines = if (active.appId == "sms") 2 else 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (!active.isRunning || active.appId == "sms") {
                        IconButton(
                            onClick = {
                                StuffLiveCapsuleStore.remove(context, active.id)
                                val remainingCount = if (capsules == null) {
                                    val updated = StuffLiveCapsuleStore.readAll(context)
                                    localCapsules = updated
                                    updated.size
                                } else {
                                    activeCapsules.count { it.id != active.id }
                                }
                                if (remainingCount == 0) collapse()
                            },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss",
                                tint = Color.White.copy(alpha = 0.65f),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }

                // Tailored controls per capsule type
                ExpandedCapsuleControls(
                    context = context,
                    capsule = active,
                    accent = accent,
                    timerText = timerText,
                    nowMs = nowMs,
                    musicScrubbing = musicScrubbing,
                    musicScrubFraction = musicScrubFraction,
                    pendingSeekFraction = pendingSeekFraction,
                    onMusicScrubChange = { fraction ->
                        musicScrubbing = true
                        musicScrubFraction = fraction
                    },
                    onMusicScrubFinished = { fraction ->
                        musicScrubbing = false
                        pendingSeekFraction = fraction
                    },
                    isReplying = replyingCapsuleId == active.id,
                    replyText = replyText,
                    onReplyTextChange = { replyText = it },
                    onStartReply = { replyingCapsuleId = active.id },
                    onActionInvoked = { removes ->
                        val remainingCount = if (removes && capsules == null) {
                            val updated = StuffLiveCapsuleStore.readAll(context)
                            localCapsules = updated
                            updated.size
                        } else if (removes) {
                            activeCapsules.count { it.id != active.id }
                        } else {
                            activeCapsules.size
                        }
                        if (removes && remainingCount == 0) {
                            collapse()
                        }
                        replyingCapsuleId = null
                        replyText = ""
                    },
                )
                }
            }
        }
    }
}

@Composable
private fun CollapsedRightWing(
    capsule: StuffLiveCapsule,
    accent: Color,
    timerText: String?,
    nowMs: Long,
) {
    val progress = StuffLiveCapsuleProgress.effectiveProgress(capsule, nowMs)
    when {
        timerText != null -> {
            Text(
                text = timerText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (capsule.isRunning) accent else Color.White.copy(alpha = 0.7f),
                style = TextStyle(fontFeatureSettings = "tnum"),
                maxLines = 1,
            )
        }
        capsule.appId == "music" -> {
            Icon(
                imageVector = if (capsule.isRunning) Icons.Rounded.GraphicEq else Icons.Rounded.Pause,
                contentDescription = if (capsule.isRunning) "Playing" else "Paused",
                tint = if (capsule.isRunning) accent else Color.White.copy(alpha = 0.7f),
                modifier = Modifier.size(15.dp),
            )
        }
        progress != null -> {
            Text(
                text = "${(progress * 100).toInt()}%",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                style = TextStyle(fontFeatureSettings = "tnum"),
                maxLines = 1,
            )
        }
        capsule.appId == "hotspot" -> {
            Text(
                text = capsule.badgeText.ifBlank { "0" },
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                style = TextStyle(fontFeatureSettings = "tnum"),
                maxLines = 1,
            )
        }
        capsule.badgeText.isNotBlank() -> {
            Text(
                text = capsule.badgeText.take(8),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = accent,
                maxLines = 1,
            )
        }
        capsule.appId == "sms" -> {
            Text(
                text = "New",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                maxLines = 1,
            )
        }
        else -> {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accent),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExpandedCapsuleControls(
    context: Context,
    capsule: StuffLiveCapsule,
    accent: Color,
    timerText: String?,
    nowMs: Long,
    musicScrubbing: Boolean,
    musicScrubFraction: Float,
    pendingSeekFraction: Float?,
    onMusicScrubChange: (Float) -> Unit,
    onMusicScrubFinished: (Float) -> Unit,
    isReplying: Boolean,
    replyText: String,
    onReplyTextChange: (String) -> Unit,
    onStartReply: () -> Unit,
    onActionInvoked: (Boolean) -> Unit,
) {
    val inputAction = capsule.actions.firstOrNull { it.inputLabel != null }
    val buttonActions = capsule.actions.filter { it.inputLabel == null }

    fun fireAction(action: StuffCapsuleAction, input: String? = null) {
        StuffLiveCapsuleStore.invokeAction(context, action, input)
        if (action.removesCapsule) {
            StuffLiveCapsuleStore.remove(context, capsule.id)
        }
        onActionInvoked(action.removesCapsule)
    }

    when {
        capsule.appId == "music" -> {
            val liveProgress = StuffLiveCapsuleProgress.effectiveProgress(capsule, nowMs)
            val durMs = capsule.durationMs?.takeIf { it > 0L }
            val posMs = StuffLiveCapsuleProgress.effectivePositionMs(capsule, nowMs)
            val shownFraction = when {
                musicScrubbing -> musicScrubFraction
                pendingSeekFraction != null -> pendingSeekFraction
                else -> liveProgress ?: 0f
            }

            if (liveProgress != null || durMs != null) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Slider(
                        value = shownFraction.coerceIn(0f, 1f),
                        onValueChange = { onMusicScrubChange(it) },
                        onValueChangeFinished = {
                            val finalFraction = musicScrubFraction.coerceIn(0f, 1f)
                            onMusicScrubFinished(finalFraction)
                            if (durMs != null) {
                                val targetMs = (finalFraction * durMs).toLong()
                                runCatching {
                                    val seekIntent = Intent("com.eli.music.ACTION_SEEK_TO").apply {
                                        component = ComponentName(context.packageName, "com.eli.music.MusicPlaybackService")
                                        putExtra("seek_position_ms", targetMs)
                                    }
                                    context.startService(seekIntent)
                                }
                            }
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = accent,
                            inactiveTrackColor = Color.White.copy(alpha = 0.22f),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(26.dp),
                    )
                    if (durMs != null) {
                        val displayPos = if (musicScrubbing || pendingSeekFraction != null) {
                            (shownFraction.coerceIn(0f, 1f) * durMs).toLong()
                        } else {
                            posMs ?: 0L
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = formatDurationMs(displayPos),
                                fontSize = 10.sp,
                                color = Color.White.copy(alpha = 0.72f),
                                style = TextStyle(fontFeatureSettings = "tnum"),
                            )
                            Text(
                                text = formatDurationMs(durMs),
                                fontSize = 10.sp,
                                color = Color.White.copy(alpha = 0.72f),
                                style = TextStyle(fontFeatureSettings = "tnum"),
                            )
                        }
                    }
                }
            }
            if (buttonActions.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    buttonActions.take(4).forEach { action ->
                        val isPrimary = action.iconKey == "play" || action.iconKey == "pause"
                        Surface(
                            shape = CircleShape,
                            color = if (isPrimary) Color.White else Color.White.copy(alpha = 0.12f),
                            modifier = Modifier
                                .size(if (isPrimary) 48.dp else 40.dp)
                                .clickable { fireAction(action) },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = capsuleActionIcon(action.iconKey),
                                    contentDescription = action.label,
                                    tint = if (isPrimary) Color.Black else Color.White,
                                    modifier = Modifier.size(if (isPrimary) 24.dp else 20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        timerText != null -> {
            val ringProgress = StuffLiveCapsuleProgress.effectiveProgress(capsule, nowMs)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (ringProgress != null) {
                        Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                drawArc(
                                    color = Color.White.copy(alpha = 0.16f),
                                    startAngle = -90f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    style = Stroke(width = 3.5.dp.toPx()),
                                )
                                drawArc(
                                    color = accent,
                                    startAngle = -90f,
                                    sweepAngle = 360f * ringProgress.coerceIn(0f, 1f),
                                    useCenter = false,
                                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round),
                                )
                            }
                            Icon(
                                imageVector = capsuleIcon(capsule.iconKey),
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Text(
                        text = timerText,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (capsule.isRunning) accent else Color.White,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    buttonActions.take(3).forEach { action ->
                        val isPrimary = action.iconKey == "play" || action.iconKey == "pause"
                        Surface(
                            shape = CircleShape,
                            color = if (isPrimary) accent else Color.White.copy(alpha = 0.14f),
                            modifier = Modifier
                                .size(42.dp)
                                .clickable { fireAction(action) },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = capsuleActionIcon(action.iconKey),
                                    contentDescription = action.label,
                                    tint = if (isPrimary) Color.Black else Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        capsule.appId == "hotspot" -> {
            val count = capsule.badgeText.toIntOrNull() ?: 0
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "$count",
                        fontSize = 28.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accent,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                    Text(
                        text = if (count == 1) "client connected" else "clients connected",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.72f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    buttonActions.take(2).forEach { action ->
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier
                                .size(42.dp)
                                .clickable { fireAction(action) },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = capsuleActionIcon(action.iconKey),
                                    contentDescription = action.label,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        inputAction != null -> {
            if (isReplying) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.12f))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        if (replyText.isEmpty()) {
                            Text(
                                text = inputAction.inputLabel ?: "Reply",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.48f),
                            )
                        }
                        BasicTextField(
                            value = replyText,
                            onValueChange = onReplyTextChange,
                            singleLine = true,
                            textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                            cursorBrush = SolidColor(accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = accent,
                        modifier = Modifier
                            .size(38.dp)
                            .clickable(enabled = replyText.isNotBlank()) {
                                fireAction(inputAction, replyText.trim())
                            },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Send,
                                contentDescription = "Send",
                                tint = Color.Black,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = accent.copy(alpha = 0.22f),
                        modifier = Modifier
                            .size(40.dp)
                            .clickable { onStartReply() },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = capsuleActionIcon(inputAction.iconKey),
                                contentDescription = inputAction.label,
                                tint = accent,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                    buttonActions.take(2).forEach { action ->
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier
                                .size(40.dp)
                                .clickable { fireAction(action) },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = capsuleActionIcon(action.iconKey),
                                    contentDescription = action.label,
                                    tint = Color.White,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        else -> {
            val progress = StuffLiveCapsuleProgress.effectiveProgress(capsule, nowMs)
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(50)),
                    color = accent,
                    trackColor = Color.White.copy(alpha = 0.16f),
                    strokeCap = StrokeCap.Round,
                    drawStopIndicator = {},
                )
            }
            if (buttonActions.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    buttonActions.take(3).forEach { action ->
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier
                                .size(40.dp)
                                .clickable { fireAction(action) },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = capsuleActionIcon(action.iconKey),
                                    contentDescription = action.label,
                                    tint = Color.White,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatDurationMs(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L)) / 1000L
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.UK, "%d:%02d", mins, secs)
}
