package com.yilai.stuff.core

import android.app.Activity
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val HarmonySpecularBorder = Color(0x38FFFFFF)

object StuffOsShell {
    val shadeRequests = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val superHubRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 4)

    fun openShade(initialPage: Int = 1) {
        shadeRequests.tryEmit(initialPage.coerceIn(0, 1))
    }

    fun openSuperHub() {
        superHubRequests.tryEmit(Unit)
    }
}

@Composable
internal fun rememberLiveCapsules(context: Context): List<StuffLiveCapsule> {
    var capsules by remember { mutableStateOf(StuffLiveCapsuleStore.readAll(context)) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == StuffLiveCapsuleStore.ACTION_CAPSULES_CHANGED) {
                    capsules = StuffLiveCapsuleStore.readAll(context)
                }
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
    return capsules
}

@Composable
internal fun rememberStuffNotifications(context: Context): List<StuffNotificationItem> {
    var items by remember { mutableStateOf(StuffNotificationStore.readAll(context)) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == StuffNotificationStore.ACTION_NOTIFICATIONS_CHANGED) {
                    items = StuffNotificationStore.readAll(context)
                }
            }
        }
        runCatching {
            context.registerReceiver(
                receiver,
                IntentFilter(StuffNotificationStore.ACTION_NOTIFICATIONS_CHANGED),
                Context.RECEIVER_NOT_EXPORTED
            )
        }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return items
}

@Composable
fun StuffSystemBarController(unifiedEnabled: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    SideEffect {
        val activity = view.context as? Activity ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(activity.window, view)
        if (unifiedEnabled) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.statusBars())
        } else {
            controller.show(WindowInsetsCompat.Type.statusBars())
        }
    }
}

@Composable
fun StuffUnifiedStatusBar(
    capsules: List<StuffLiveCapsule>,
    notificationCount: Int,
    onOpenLiveDeck: () -> Unit,
    onOpenShade: (initialPage: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    var timeLabel by remember { mutableStateOf(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())) }
    var batteryPct by remember { mutableIntStateOf(100) }
    var batteryCharging by remember { mutableStateOf(false) }
    var wifiOn by remember { mutableStateOf(false) }
    var cellularOn by remember { mutableStateOf(false) }
    var barWidthPx by remember { mutableIntStateOf(1080) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val hasTickingCapsule = capsules.any { it.chronometerBaseMs != null && it.isRunning }

    LaunchedEffect(Unit) {
        while (true) {
            timeLabel = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            batteryPct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.coerceIn(0, 100) ?: 100
            batteryCharging = bm?.isCharging == true
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
            wifiOn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            cellularOn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
            delay(15_000L)
        }
    }

    LaunchedEffect(hasTickingCapsule) {
        while (hasTickingCapsule) {
            nowMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val visibleCapsules = capsules.take(2)
    val overflowCount = (capsules.size - 2).coerceAtLeast(0)

    val barHeight = maxOf(cutoutTop, 32.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.62f)
                    )
                )
            )
            .height(barHeight)
            .onSizeChanged { barWidthPx = it.width.coerceAtLeast(1) }
            .pointerInput(barWidthPx) {
                var dragX = 0f
                var totalDy = 0f
                var triggered = false
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        dragX = offset.x
                        totalDy = 0f
                        triggered = false
                    },
                    onVerticalDrag = { _, dragAmount ->
                        totalDy += dragAmount
                        if (!triggered && totalDy > 24f) {
                            triggered = true
                            val page = if (dragX < barWidthPx * 0.5f) 0 else 1
                            onOpenShade(page)
                        }
                    }
                )
            }
            .padding(top = 2.dp, start = 14.dp, end = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left of camera cutout: Clock + unread badge + up to 2 Live Capsules + "+N" overflow
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onOpenShade(0) }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (notificationCount > 0) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
                                .border(0.8.dp, HarmonySpecularBorder, RoundedCornerShape(8.dp))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = if (notificationCount > 9) "9+" else notificationCount.toString(),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                visibleCapsules.forEach { capsule ->
                    CompactLiveCapsulePill(
                        capsule = capsule,
                        nowMs = nowMs,
                        onClick = onOpenLiveDeck
                    )
                }
                if (overflowCount > 0) {
                    Box(
                        modifier = Modifier
                            .height(22.dp)
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f))
                            .border(1.dp, HarmonySpecularBorder, RoundedCornerShape(50))
                            .clickable(onClick = onOpenLiveDeck)
                            .padding(horizontal = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "+$overflowCount",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Center camera punch-hole clearance
            Spacer(Modifier.width(36.dp))

            // Right: Connectivity + Battery (tap opens Control Center)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onOpenShade(1) }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                if (wifiOn) {
                    Icon(
                        imageVector = Icons.Rounded.Wifi,
                        contentDescription = "Wi-Fi",
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                } else if (cellularOn) {
                    Icon(
                        imageVector = Icons.Rounded.SignalCellularAlt,
                        contentDescription = "Cellular",
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Icon(
                    imageVector = if (batteryCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                    contentDescription = "Battery",
                    modifier = Modifier.size(14.dp),
                    tint = if (batteryCharging) Color(0xFF34D399) else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "$batteryPct%",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun CompactLiveCapsulePill(
    capsule: StuffLiveCapsule,
    nowMs: Long,
    onClick: () -> Unit
) {
    val accent = Color(capsule.accentArgb)
    val label = remember(capsule, nowMs) {
        formatCapsuleCompactText(capsule, nowMs)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .widthIn(max = 112.dp)
            .height(22.dp)
            .shadow(4.dp, RoundedCornerShape(50), ambientColor = accent.copy(alpha = 0.25f))
            .clip(RoundedCornerShape(50))
            .background(
                Brush.horizontalGradient(
                    listOf(
                        accent.copy(alpha = 0.22f),
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
                    )
                )
            )
            .border(1.dp, HarmonySpecularBorder, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp)
    ) {
        Icon(
            imageVector = capsuleIcon(capsule.iconKey),
            contentDescription = capsule.title,
            tint = accent,
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun StuffLiveDeckOverlay(
    visible: Boolean,
    capsules: List<StuffLiveCapsule>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    BackHandler(enabled = visible) { onDismiss() }

    LaunchedEffect(visible, capsules) {
        if (!visible) return@LaunchedEffect
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(spring(stiffness = 400f)) + scaleIn(
            initialScale = 0.92f,
            animationSpec = spring(dampingRatio = 0.88f, stiffness = 400f)
        ),
        exit = fadeOut(spring(stiffness = 450f)) + scaleOut(targetScale = 0.94f)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.42f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .padding(top = 48.dp, start = 14.dp, end = 14.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(18.dp, RoundedCornerShape(26.dp))
                    .clip(RoundedCornerShape(26.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f))
                    .border(1.2.dp, HarmonySpecularBorder, RoundedCornerShape(26.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Live Activities",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", modifier = Modifier.size(18.dp))
                    }
                }

                if (capsules.isEmpty()) {
                    Text(
                        text = "No active tasks right now.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    capsules.forEach { capsule ->
                        val accent = Color(capsule.accentArgb)
                        val timerText = formatCapsuleTimer(capsule, nowMs)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            accent.copy(alpha = 0.16f),
                                            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
                                        )
                                    )
                                )
                                .border(1.dp, HarmonySpecularBorder, RoundedCornerShape(20.dp))
                                .clickable {
                                    onDismiss()
                                    if (capsule.appId.isNotBlank()) {
                                        MiniAppWindowLauncher.launch(context, capsule.appId)
                                    }
                                }
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(accent.copy(alpha = 0.22f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = capsuleIcon(capsule.iconKey),
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = capsule.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sub = listOfNotNull(
                                        capsule.subtitle.takeIf { it.isNotBlank() },
                                        timerText
                                    ).joinToString(" • ")
                                    if (sub.isNotBlank()) {
                                        Text(
                                            text = sub,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                capsule.actions.forEach { action ->
                                    IconButton(
                                        onClick = { StuffLiveCapsuleStore.invokeAction(context, action) },
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.65f))
                                    ) {
                                        Icon(
                                            imageVector = capsuleActionIcon(action.iconKey),
                                            contentDescription = action.label,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                            capsule.progress?.let { p ->
                                LinearProgressIndicator(
                                    progress = { p.coerceIn(0f, 1f) },
                                    color = accent,
                                    trackColor = accent.copy(alpha = 0.18f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StuffSplitShadeOverlay(
    visible: Boolean,
    initialPage: Int,
    notifications: List<StuffNotificationItem>,
    capsules: List<StuffLiveCapsule>,
    onOpenLiveDeck: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = initialPage.coerceIn(0, 1)) { 2 }

    BackHandler(enabled = visible) { onDismiss() }

    LaunchedEffect(visible, initialPage) {
        if (visible) {
            pagerState.scrollToPage(initialPage.coerceIn(0, 1))
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(spring(stiffness = 400f)) + slideInVertically(
            animationSpec = spring(dampingRatio = 0.88f, stiffness = 400f)
        ) { -it / 4 },
        exit = fadeOut(spring(stiffness = 450f)) + slideOutVertically { -it / 4 }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.88f))
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { onDismiss() })
                }
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 44.dp, bottom = 14.dp)
            ) {
                // Page indicator tabs (Notifications | Control Center)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ShadeTabPill(
                        label = "Notifications",
                        selected = pagerState.currentPage == 0,
                        onClick = { scope.launch { pagerState.animateScrollToPage(0) } }
                    )
                    Spacer(Modifier.width(8.dp))
                    ShadeTabPill(
                        label = "Control Center",
                        selected = pagerState.currentPage == 1,
                        onClick = { scope.launch { pagerState.animateScrollToPage(1) } }
                    )
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) { page ->
                    if (page == 0) {
                        NotificationCenterPage(
                            notifications = notifications,
                            onDismiss = onDismiss
                        )
                    } else {
                        MiniOsControlCenterPage(
                            capsules = capsules,
                            onOpenLiveDeck = {
                                onDismiss()
                                onOpenLiveDeck()
                            },
                            onDismiss = onDismiss
                        )
                    }
                }

                // Bottom swipe-up dismiss handle
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            var dy = 0f
                            detectVerticalDragGestures(
                                onDragStart = { dy = 0f },
                                onVerticalDrag = { _, dragAmount ->
                                    dy += dragAmount
                                    if (dy < -36f) onDismiss()
                                }
                            )
                        }
                        .clickable { onDismiss() }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(42.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
                    )
                }
            }
        }
    }
}

@Composable
private fun ShadeTabPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f)
            )
            .border(1.dp, HarmonySpecularBorder, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun NotificationCenterPage(
    notifications: List<StuffNotificationItem>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val hasAccess = remember { StuffNotificationStore.hasNotificationAccess(context) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Notifications",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!hasAccess) {
                    TextButton(onClick = { StuffNotificationStore.openNotificationAccessSettings(context) }) {
                        Text("Enable all apps", fontSize = 12.sp)
                    }
                }
                if (notifications.isNotEmpty()) {
                    TextButton(onClick = { StuffNotificationStore.clearAll(context) }) {
                        Text("Clear all", fontSize = 12.sp)
                    }
                }
            }
        }

        if (notifications.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Notifications,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(32.dp)
                    )
                    Text(
                        text = "No notifications",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(notifications, key = { it.id }) { item ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f))
                            .border(1.dp, HarmonySpecularBorder, RoundedCornerShape(22.dp))
                            .clickable {
                                onDismiss()
                                if (!item.isExternal && item.appId.isNotBlank()) {
                                    MiniAppWindowLauncher.launch(context, item.appId) {
                                        item.deepLinkAction?.let { action = it }
                                        item.deepLinkData?.let { data = Uri.parse(it) }
                                        addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                    }
                                } else if (item.sourcePackage.isNotBlank()) {
                                    runCatching {
                                        context.packageManager.getLaunchIntentForPackage(item.sourcePackage)
                                            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            ?.let { context.startActivity(it) }
                                    }
                                }
                            }
                            .padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = item.appName.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(item.timestampMs)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            IconButton(
                                onClick = { StuffNotificationStore.dismiss(context, item) },
                                modifier = Modifier.size(22.dp)
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(14.dp))
                            }
                        }
                        if (item.title.isNotBlank()) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (item.body.isNotBlank()) {
                            Text(
                                text = item.body,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniOsControlCenterPage(
    capsules: List<StuffLiveCapsule>,
    onOpenLiveDeck: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVol = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var volumeFrac by remember { mutableFloatStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol) }
    var brightnessFrac by remember {
        val cur = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        }.getOrDefault(128)
        mutableFloatStateOf((cur / 255f).coerceIn(0.05f, 1f))
    }
    var wifiOn by remember {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        mutableStateOf(runCatching { wm?.isWifiEnabled == true }.getOrDefault(false))
    }
    var btOn by remember {
        val btm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        mutableStateOf(runCatching { btm?.adapter?.isEnabled == true }.getOrDefault(false))
    }
    var hotspotOn by remember {
        val f = File(context.applicationContext.filesDir, "stuff_hotspot_state.txt")
        mutableStateOf(runCatching { f.exists() && f.readText().trim() == "1" }.getOrDefault(false))
    }
    var torchOn by remember { mutableStateOf(false) }

    val cameraManager = remember { context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager }
    val backTorchCameraId = remember(cameraManager) {
        runCatching {
            cameraManager?.cameraIdList?.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            }
        }.getOrNull()
    }

    DisposableEffect(cameraManager, backTorchCameraId) {
        val cb = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                if (cameraId == backTorchCameraId) torchOn = enabled
            }
        }
        runCatching { cameraManager?.registerTorchCallback(cb, null) }
        onDispose { runCatching { cameraManager?.unregisterTorchCallback(cb) } }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 2x2 Connectivity & Quick Toggles Card
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ControlTile(
                icon = Icons.Rounded.Wifi,
                label = "Wi-Fi",
                active = wifiOn,
                modifier = Modifier.weight(1f),
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        onDismiss()
                    }
                }
            )
            ControlTile(
                icon = Icons.Rounded.Bluetooth,
                label = "Bluetooth",
                active = btOn,
                modifier = Modifier.weight(1f),
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        onDismiss()
                    }
                }
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ControlTile(
                icon = Icons.Rounded.WifiTethering,
                label = if (hotspotOn) "Hotspot On" else "Hotspot",
                active = hotspotOn,
                modifier = Modifier.weight(1f),
                onClick = {
                    val intent = Intent("com.yilai.hotspot.TOGGLE").apply {
                        component = ComponentName(context.packageName, "com.eli.hotspot.HotspotForegroundService")
                    }
                    runCatching {
                        if (!hotspotOn) ContextCompat.startForegroundService(context, intent)
                        else context.startService(intent)
                        hotspotOn = !hotspotOn
                    }
                }
            )
            ControlTile(
                icon = if (torchOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                label = if (torchOn) "Torch On" else "Torch",
                active = torchOn,
                modifier = Modifier.weight(1f),
                onClick = {
                    val camId = backTorchCameraId
                    if (camId != null && cameraManager != null) {
                        runCatching {
                            cameraManager.setTorchMode(camId, !torchOn)
                            torchOn = !torchOn
                        }.onFailure {
                            Toast.makeText(context, "Flashlight unavailable", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            )
        }

        // Sliders Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f))
                .border(1.dp, HarmonySpecularBorder, RoundedCornerShape(24.dp))
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.BrightnessHigh, contentDescription = "Brightness", modifier = Modifier.size(18.dp))
                Slider(
                    value = brightnessFrac,
                    onValueChange = { f ->
                        brightnessFrac = f
                        val act = context as? Activity
                        act?.window?.attributes = act.window.attributes.apply { screenBrightness = f }
                        if (Settings.System.canWrite(context)) {
                            runCatching {
                                Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                                Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, (f * 255f).roundToInt().coerceIn(10, 255))
                            }
                        }
                    },
                    colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier.weight(1f)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Volume", modifier = Modifier.size(18.dp))
                Slider(
                    value = volumeFrac,
                    onValueChange = { f ->
                        volumeFrac = f
                        val target = (f * maxVol).roundToInt().coerceIn(0, maxVol)
                        runCatching { audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0) }
                    },
                    colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (capsules.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f))
                    .border(1.dp, HarmonySpecularBorder, RoundedCornerShape(22.dp))
                    .clickable(onClick = onOpenLiveDeck)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${capsules.size} Live ${if (capsules.size == 1) "Activity" else "Activities"}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Open Deck →",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        Spacer(Modifier.weight(1f))

        // Quick footer: Home + SuperHub + Hub Settings
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ControlTile(
                icon = Icons.Rounded.Home,
                label = "Home",
                active = false,
                modifier = Modifier.weight(1f),
                onClick = {
                    onDismiss()
                    runCatching {
                        val intent = Intent().apply {
                            component = ComponentName(context.packageName, "com.yilai.stuff.StuffLauncherActivity")
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        }
                        context.startActivity(intent)
                    }
                }
            )
            ControlTile(
                icon = Icons.Rounded.SwapVert,
                label = "SuperHub",
                active = false,
                modifier = Modifier.weight(1f),
                onClick = {
                    onDismiss()
                    StuffOsShell.openSuperHub()
                }
            )
            ControlTile(
                icon = Icons.Rounded.Settings,
                label = "Settings",
                active = false,
                modifier = Modifier.weight(1f),
                onClick = {
                    onDismiss()
                    runCatching {
                        val intent = Intent().apply {
                            component = ComponentName(context.packageName, "com.eli.launcher.StuffSettingsActivity")
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    }
                }
            )
        }
    }
}

@Composable
private fun ControlTile(
    icon: ImageVector,
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .height(56.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(
                if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
            )
            .border(1.dp, HarmonySpecularBorder, RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatCapsuleCompactText(capsule: StuffLiveCapsule, nowMs: Long): String {
    val timer = formatCapsuleTimer(capsule, nowMs)
    return when {
        timer != null -> timer
        capsule.badgeText.isNotBlank() -> capsule.badgeText
        capsule.progress != null -> "${(capsule.progress * 100).roundToInt().coerceIn(0, 100)}%"
        else -> capsule.title.take(12)
    }
}

private fun formatCapsuleTimer(capsule: StuffLiveCapsule, nowMs: Long): String? {
    val base = capsule.chronometerBaseMs ?: return null
    val ms = if (!capsule.isRunning) {
        base.coerceAtLeast(0L)
    } else if (capsule.chronometerCountDown) {
        (base - nowMs).coerceAtLeast(0L)
    } else {
        (nowMs - base).coerceAtLeast(0L)
    }
    val totalSec = ms / 1000L
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.UK, "%d:%02d", mins, secs)
}

private fun capsuleIcon(key: String): ImageVector = when (key) {
    "music" -> Icons.Rounded.MusicNote
    "timer" -> Icons.Rounded.HourglassTop
    "stopwatch" -> Icons.Rounded.Timer
    "mic" -> Icons.Rounded.Mic
    "transfer" -> Icons.Rounded.SwapVert
    "hotspot" -> Icons.Rounded.WifiTethering
    else -> Icons.Rounded.Notifications
}

private fun capsuleActionIcon(key: String): ImageVector = when (key) {
    "play" -> Icons.Rounded.PlayArrow
    "pause" -> Icons.Rounded.Pause
    "next" -> Icons.Rounded.SkipNext
    "stop" -> Icons.Rounded.Stop
    "reset" -> Icons.Rounded.Refresh
    else -> Icons.Rounded.PlayArrow
}
