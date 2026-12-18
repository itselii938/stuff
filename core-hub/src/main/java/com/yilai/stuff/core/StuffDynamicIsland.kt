package com.yilai.stuff.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * Dynamic Island: wraps the physical top-center camera cutout in one seamless black shape.
 * Collapsed splits icon left and live status right around the cutout hole; expanded pushes all
 * content cleanly below the cutout and renders tailored controls per capsule type.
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

    val hasTickingTimer = activeCapsules.any { it.chronometerBaseMs != null && it.isRunning }
    LaunchedEffect(hasTickingTimer, expanded, activeCapsules.size) {
        if (!hasTickingTimer) return@LaunchedEffect
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1_000L)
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
    val accent = Color(active.accentArgb)
    val timerText = formatCapsuleTimer(active, nowMs)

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
                        )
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
                            .clickable {
                                selectedIndex = secondaryIndex
                                expanded = true
                            },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = capsuleIcon(secondary.iconKey),
                                contentDescription = secondary.title,
                                tint = Color(secondary.accentArgb),
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
            }
        }
        return
    }

    val collapse: () -> Unit = {
        expanded = false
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
                .fillMaxWidth()
                .widthIn(max = 380.dp)
                .animateContentSize(spring(dampingRatio = 0.82f, stiffness = 400f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .pointerInput(Unit) {
                    var totalDrag = 0f
                    var lastDelta = 0f
                    detectVerticalDragGestures(
                        onDragStart = {
                            totalDrag = 0f
                            lastDelta = 0f
                        },
                        onVerticalDrag = { _, dragAmount ->
                            totalDrag += dragAmount
                            lastDelta = dragAmount
                        },
                        onDragEnd = {
                            if (totalDrag < -90f || lastDelta < -20f) {
                                collapse()
                            }
                        },
                    )
                },
        ) {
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
                                        tint = Color(item.accentArgb),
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

                // Header row: icon + title/subtitle + open/dismiss
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            collapse()
                            if (active.appId.isNotBlank()) {
                                MiniAppWindowLauncher.launch(context, active.appId)
                            }
                        }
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
                                if (capsules == null) {
                                    localCapsules = StuffLiveCapsuleStore.readAll(context)
                                }
                                if (activeCapsules.size <= 1) collapse()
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
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Open",
                            tint = Color.White.copy(alpha = 0.45f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                // Tailored controls per capsule type
                ExpandedCapsuleControls(
                    context = context,
                    capsule = active,
                    accent = accent,
                    timerText = timerText,
                    isReplying = replyingCapsuleId == active.id,
                    replyText = replyText,
                    onReplyTextChange = { replyText = it },
                    onStartReply = { replyingCapsuleId = active.id },
                    onActionInvoked = { removes ->
                        if (removes && capsules == null) {
                            localCapsules = StuffLiveCapsuleStore.readAll(context)
                        }
                        if (removes && activeCapsules.size <= 1) {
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

@Composable
private fun CollapsedRightWing(
    capsule: StuffLiveCapsule,
    accent: Color,
    timerText: String?,
) {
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
        capsule.progress != null -> {
            Text(
                text = "${(capsule.progress.coerceIn(0f, 1f) * 100).toInt()}%",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                style = TextStyle(fontFeatureSettings = "tnum"),
                maxLines = 1,
            )
        }
        capsule.appId == "hotspot" -> {
            Text(
                text = capsule.badgeText.ifBlank { "On" },
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = accent,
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

@Composable
private fun ExpandedCapsuleControls(
    context: Context,
    capsule: StuffLiveCapsule,
    accent: Color,
    timerText: String?,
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
            if (capsule.progress != null) {
                LinearProgressIndicator(
                    progress = { capsule.progress.coerceIn(0f, 1f) },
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = timerText,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (capsule.isRunning) accent else Color.White,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = accent.copy(alpha = 0.22f),
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .clickable { onStartReply() },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        ) {
                            Icon(
                                imageVector = capsuleActionIcon(inputAction.iconKey),
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = inputAction.label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White,
                            )
                        }
                    }
                    buttonActions.take(2).forEach { action ->
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color.White.copy(alpha = 0.12f),
                            modifier = Modifier
                                .height(36.dp)
                                .clickable { fireAction(action) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = capsuleActionIcon(action.iconKey),
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = action.label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
            }
        }

        else -> {
            if (capsule.progress != null) {
                LinearProgressIndicator(
                    progress = { capsule.progress.coerceIn(0f, 1f) },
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    buttonActions.take(3).forEach { action ->
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color.White.copy(alpha = 0.12f),
                            modifier = Modifier
                                .height(36.dp)
                                .clickable { fireAction(action) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = capsuleActionIcon(action.iconKey),
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = action.label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
