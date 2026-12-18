package com.yilai.stuff.core

import android.app.Activity
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.PowerManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.telephony.SignalStrength
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.yilai.stuff.core.hotspot.HotspotNfcReader
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.collectAsState
import kotlin.math.abs
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.collectAsState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Reply
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Surface
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val HarmonySpecularBorder = Color(0x38FFFFFF)

// Battery saver tint. Warm amber rather than a pure #FFFF00, which reads as a hazard sign.
private val PowerSaverAmber = Color(0xFFFFC24B)

sealed class ShadeCommand {
    data class StartDrag(val page: Int) : ShadeCommand()
    data class DragBy(val deltaFraction: Float) : ShadeCommand()
    data class EndDrag(val lastDeltaPx: Float) : ShadeCommand()
    data class Open(val page: Int) : ShadeCommand()
    data object Close : ShadeCommand()
}

object StuffOsShell {
    const val SHADE_DRAG_MULTIPLIER = 1.0f
    val shadeCommands = MutableSharedFlow<ShadeCommand>(extraBufferCapacity = 64)
    val superHubRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 4)

    fun startShadeDrag(page: Int) {
        shadeCommands.tryEmit(ShadeCommand.StartDrag(page.coerceIn(0, 1)))
    }

    fun dragShadeBy(deltaFraction: Float) {
        shadeCommands.tryEmit(ShadeCommand.DragBy(deltaFraction))
    }

    fun endShadeDrag(lastDeltaPx: Float) {
        shadeCommands.tryEmit(ShadeCommand.EndDrag(lastDeltaPx))
    }

    fun openShade(initialPage: Int = 1) {
        shadeCommands.tryEmit(ShadeCommand.Open(initialPage.coerceIn(0, 1)))
    }

    fun closeShade() {
        shadeCommands.tryEmit(ShadeCommand.Close)
    }

    fun openSuperHub() {
        superHubRequests.tryEmit(Unit)
    }
}

private data class OsQuickTileSpec(
    val id: String,
    val label: String,
    val subtitle: String,
    val icon: ImageVector,
    val active: Boolean,
    val onClick: () -> Unit,
    val onLongClick: () -> Unit = onClick
)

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
        val content = activity.findViewById<android.view.View>(android.R.id.content)
        if (unifiedEnabled) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.statusBars())
            // Hiding the system bar zeroes its inset; restore it to the unified bar's height so
            // screens keep their top padding while content draws edge-to-edge behind the bar.
            val density = view.resources.displayMetrics.density
            androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(content) { _, insets ->
                val cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout()).top
                val needed = maxOf(cutout, (32f * density).toInt())
                val sb = insets.getInsets(WindowInsetsCompat.Type.statusBars())
                if (sb.top >= needed) insets else {
                    androidx.core.view.WindowInsetsCompat.Builder(insets)
                        .setInsets(
                            WindowInsetsCompat.Type.statusBars(),
                            androidx.core.graphics.Insets.of(0, needed, 0, 0)
                        )
                        .build()
                }
            }
            androidx.core.view.ViewCompat.requestApplyInsets(content)
        } else {
            androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(content, null)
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
    modifier: Modifier = Modifier,
    // The island takes over live capsules when it's on, so they don't render twice.
    showLiveCapsules: Boolean = true
) {
    val context = LocalContext.current
    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    var timeLabel by remember { mutableStateOf(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())) }
    var batteryPct by remember { mutableIntStateOf(100) }
    var batteryCharging by remember { mutableStateOf(false) }
    var powerSaverOn by remember { mutableStateOf(false) }
    var wifiOn by remember { mutableStateOf(false) }
    var wifiLevel by remember { mutableIntStateOf(4) }
    var simLevels by remember { mutableStateOf<List<Int>>(emptyList()) }
    var cellularBadge by remember { mutableStateOf("") }
    var airplaneOn by remember { mutableStateOf(false) }
    var mobileDataOn by remember { mutableStateOf(true) }
    var barWidthPx by remember { mutableIntStateOf(1080) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val hasTickingCapsule = capsules.any { it.chronometerBaseMs != null && it.isRunning }

    // Event-driven clock & battery broadcasts (instant updates, zero polling battery cost)
    DisposableEffect(context) {
        fun updateClock() {
            timeLabel = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        }
        fun updateBatteryFromIntent(intent: Intent?) {
            if (intent == null) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            if (level >= 0) {
                batteryPct = ((level * 100f) / scale).toInt().coerceIn(0, 100)
            }
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            batteryCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
        }
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        fun updateSaver() {
            powerSaverOn = runCatching { powerManager?.isPowerSaveMode == true }.getOrDefault(false)
        }
        updateClock()
        updateSaver()
        updateBatteryFromIntent(context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)))

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_TIME_TICK,
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED -> updateClock()
                    Intent.ACTION_BATTERY_CHANGED -> updateBatteryFromIntent(intent)
                    PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> updateSaver()
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        runCatching { context.registerReceiver(receiver, filter) }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    // Event-driven Wi-Fi connectivity & RSSI signal level (0..4)
    DisposableEffect(context) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

        fun rssiToLevel(rssi: Int): Int {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
                runCatching {
                    val max = wm.maxSignalLevel.coerceAtLeast(1)
                    ((wm.calculateSignalLevel(rssi) * 4f) / max).toInt().coerceIn(0, 4)
                }.getOrDefault(3)
            } else {
                when {
                    rssi >= -55 -> 4
                    rssi >= -67 -> 3
                    rssi >= -78 -> 2
                    rssi >= -88 -> 1
                    else -> 0
                }
            }
        }

        fun refreshWifi(caps: NetworkCapabilities? = cm?.getNetworkCapabilities(cm.activeNetwork)) {
            val connected = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            wifiOn = connected
            if (connected) {
                val rssiFromCaps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    (caps?.transportInfo as? WifiInfo)?.rssi
                } else null
                val rssi = rssiFromCaps ?: runCatching {
                    @Suppress("DEPRECATION")
                    wm?.connectionInfo?.rssi
                }.getOrNull() ?: -60
                wifiLevel = if (rssi == Int.MIN_VALUE || rssi == -127) 3 else rssiToLevel(rssi)
            }
        }
        refreshWifi()

        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                refreshWifi(cm?.getNetworkCapabilities(network))
            }
            override fun onLost(network: Network) {
                refreshWifi()
            }
            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                refreshWifi(networkCapabilities)
            }
        }
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        runCatching { cm?.registerNetworkCallback(request, networkCallback) }

        val rssiReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                refreshWifi()
            }
        }
        runCatching {
            context.registerReceiver(rssiReceiver, IntentFilter(WifiManager.RSSI_CHANGED_ACTION))
        }
        onDispose {
            runCatching { cm?.unregisterNetworkCallback(networkCallback) }
            runCatching { context.unregisterReceiver(rssiReceiver) }
        }
    }

    // Airplane mode and mobile data. A radio that is off must not advertise a network type:
    // airplane shows the airplane glyph and no bars, data off keeps the bars but drops 5G/4G.
    DisposableEffect(context) {
        val resolver = context.contentResolver
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager

        fun readAirplane(): Boolean = runCatching {
            Settings.Global.getInt(resolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
        }.getOrDefault(false)

        fun readMobileData(): Boolean {
            // Per-subscription toggle is the one the Settings UI actually writes. The legacy
            // global "mobile_data" key stays 1 on dual-SIM devices, which made the bar keep
            // advertising 4G/5G after data was switched off.
            val subIds: List<Int> = runCatching {
                val sm = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE)
                    as? SubscriptionManager
                sm?.activeSubscriptionInfoList?.map { it.subscriptionId } ?: emptyList()
            }.getOrDefault(emptyList())
            for (subId in subIds) {
                val perSub = Settings.Global.getInt(resolver, "mobile_data$subId", -1)
                if (perSub == 1) return true
            }
            val byTelephony = runCatching { tm?.isDataEnabled }.getOrNull()
            if (byTelephony != null) return byTelephony
            return runCatching {
                Settings.Global.getInt(resolver, "mobile_data", 0) == 1
            }.getOrDefault(false)
        }

        airplaneOn = readAirplane()
        mobileDataOn = readMobileData()

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_AIRPLANE_MODE_CHANGED -> {
                        airplaneOn = intent.getBooleanExtra("state", readAirplane())
                        mobileDataOn = readMobileData()
                    }
                    "android.intent.action.ANY_DATA_STATE",
                    "android.telephony.action.DEFAULT_DATA_SUBSCRIPTION_CHANGED" -> {
                        mobileDataOn = readMobileData()
                    }
                }
            }
        }
        runCatching {
            context.registerReceiver(
                receiver,
                IntentFilter().apply {
                    addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
                    addAction("android.intent.action.ANY_DATA_STATE")
                    addAction("android.telephony.action.DEFAULT_DATA_SUBSCRIPTION_CHANGED")
                }
            )
        }

        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                mobileDataOn = readMobileData()
            }
        }
        runCatching {
            resolver.registerContentObserver(
                Settings.Global.getUriFor("mobile_data"), false, observer
            )
        }
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
            runCatching { resolver.unregisterContentObserver(observer) }
        }
    }

    // Event-driven Cellular per-SIM signal strength (single & dual SIM) + 5G/4G display badge
    DisposableEffect(context) {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val sm = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
        val activeSubs: List<Int> = runCatching {
            sm?.activeSubscriptionInfoList?.map { it.subscriptionId }?.take(2).orEmpty()
        }.getOrDefault(emptyList())
        val defaultDataSubId = SubscriptionManager.getDefaultDataSubscriptionId()

        val levelsByIndex = IntArray(activeSubs.size.coerceAtLeast(1)) { 0 }
        val registeredCallbacks = mutableListOf<Pair<TelephonyManager, TelephonyCallback>>()

        fun mapNetworkBadge(info: TelephonyDisplayInfo): String {
            return when (info.overrideNetworkType) {
                TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED -> "5G+"
                TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA,
                TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA_MMWAVE -> "5G"
                TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_LTE_CA,
                TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_LTE_ADVANCED_PRO -> "4G+"
                else -> when (info.networkType) {
                    TelephonyManager.NETWORK_TYPE_NR -> "5G"
                    TelephonyManager.NETWORK_TYPE_LTE -> "4G"
                    TelephonyManager.NETWORK_TYPE_HSPAP,
                    TelephonyManager.NETWORK_TYPE_HSPA,
                    TelephonyManager.NETWORK_TYPE_HSDPA,
                    TelephonyManager.NETWORK_TYPE_HSUPA,
                    TelephonyManager.NETWORK_TYPE_UMTS -> "3G"
                    TelephonyManager.NETWORK_TYPE_EDGE,
                    TelephonyManager.NETWORK_TYPE_GPRS -> "E"
                    else -> ""
                }
            }
        }

        if (tm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val targets: List<Pair<Int, TelephonyManager>> = if (activeSubs.isNotEmpty()) {
                activeSubs.mapIndexed { idx, subId -> idx to tm.createForSubscriptionId(subId) }
            } else {
                listOf(0 to tm)
            }
            targets.forEach { (idx, subTm) ->
                val isDataSub = activeSubs.isEmpty() ||
                    activeSubs.getOrNull(idx) == defaultDataSubId ||
                    (defaultDataSubId == SubscriptionManager.INVALID_SUBSCRIPTION_ID && idx == 0)
                val initialLevel = runCatching { subTm.signalStrength?.level?.coerceIn(0, 4) }.getOrNull()
                if (initialLevel != null) levelsByIndex[idx] = initialLevel

                val cb = if (isDataSub) {
                    object : TelephonyCallback(),
                        TelephonyCallback.SignalStrengthsListener,
                        TelephonyCallback.DisplayInfoListener {
                        override fun onSignalStrengthsChanged(signalStrength: SignalStrength) {
                            levelsByIndex[idx] = signalStrength.level.coerceIn(0, 4)
                            simLevels = levelsByIndex.toList()
                        }
                        override fun onDisplayInfoChanged(telephonyDisplayInfo: TelephonyDisplayInfo) {
                            cellularBadge = mapNetworkBadge(telephonyDisplayInfo)
                        }
                    }
                } else {
                    object : TelephonyCallback(), TelephonyCallback.SignalStrengthsListener {
                        override fun onSignalStrengthsChanged(signalStrength: SignalStrength) {
                            levelsByIndex[idx] = signalStrength.level.coerceIn(0, 4)
                            simLevels = levelsByIndex.toList()
                        }
                    }
                }
                val ok = runCatching {
                    subTm.registerTelephonyCallback(context.mainExecutor, cb)
                    true
                }.getOrDefault(false)
                if (ok) {
                    registeredCallbacks.add(subTm to cb)
                }
            }
            if (activeSubs.isNotEmpty() || levelsByIndex.any { it > 0 }) {
                simLevels = levelsByIndex.toList()
            }
        }
        onDispose {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                registeredCallbacks.forEach { (subTm, cb) ->
                    runCatching { subTm.unregisterTelephonyCallback(cb) }
                }
            }
        }
    }

    LaunchedEffect(hasTickingCapsule) {
        while (hasTickingCapsule) {
            nowMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val visibleCapsules = if (showLiveCapsules) capsules.take(2) else emptyList()
    val overflowCount = if (showLiveCapsules) (capsules.size - 2).coerceAtLeast(0) else 0
    val barHeight = maxOf(cutoutTop, 32.dp)
    val screenHeightPx = context.resources.displayMetrics.heightPixels.toFloat().coerceAtLeast(1f)

    val fadeColor = MaterialTheme.colorScheme.surface

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight)
            .onSizeChanged { barWidthPx = it.width.coerceAtLeast(1) }
            .pointerInput(barWidthPx) {
                var lastDelta = 0f
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        lastDelta = 0f
                        val page = if (offset.x < barWidthPx * 0.5f) 0 else 1
                        StuffOsShell.startShadeDrag(page)
                    },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        lastDelta = dragAmount
                        StuffOsShell.dragShadeBy(dragAmount * StuffOsShell.SHADE_DRAG_MULTIPLIER / screenHeightPx)
                    },
                    onDragEnd = {
                        StuffOsShell.endShadeDrag(lastDelta)
                    },
                    onDragCancel = {
                        StuffOsShell.endShadeDrag(-20f)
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
                horizontalArrangement = Arrangement.Start
            ) {
            Row(
                modifier = Modifier.statusElementFade(fadeColor),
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
                                .padding(horizontal = 7.dp, vertical = 0.5.dp)
                        ) {
                            Text(
                                text = if (notificationCount > 99) "99+" else notificationCount.toString(),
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
            }

            // Center camera punch-hole clearance
            Spacer(Modifier.width(36.dp))

            // Right: Connectivity (Wi-Fi signal, 5G/4G, single/dual SIM bars) + Pill Battery
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .statusElementFade(fadeColor)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onOpenShade(1) }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                val fgColor = MaterialTheme.colorScheme.onSurface
                // Each indicator stands on its own. Airplane mode only takes the radio away, so it
                // hides the signal bars and nothing else: Wi-Fi survives it, and Wi-Fi does not
                // swallow the bars while the radio is still registered.
                if (airplaneOn) {
                    Icon(
                        imageVector = Icons.Rounded.AirplanemodeActive,
                        contentDescription = "Airplane mode",
                        tint = fgColor,
                        modifier = Modifier.size(14.dp)
                    )
                }
                if (wifiOn) {
                    StatusBarWifiIcon(level = wifiLevel, color = fgColor)
                }
                // The network type belongs to the mobile connection, so it only shows when mobile
                // is actually carrying things. On Wi-Fi it would just be noise next to the bars.
                if (!airplaneOn && !wifiOn && mobileDataOn && cellularBadge.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(3.5.dp))
                            .background(fgColor)
                            .padding(horizontal = 3.5.dp, vertical = 0.5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = cellularBadge,
                            fontSize = 8.sp,
                            lineHeight = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.surface
                        )
                    }
                }
                if (!airplaneOn && simLevels.isNotEmpty()) {
                    StatusBarCellularIcon(simLevels = simLevels, color = fgColor)
                }
                StatusBarPillBattery(
                    percent = batteryPct,
                    charging = batteryCharging,
                    saver = powerSaverOn,
                    fgColor = fgColor,
                    surfaceColor = MaterialTheme.colorScheme.surface
                )
            }
        }
    }
}


/**
 * Soft feathered fade behind each status bar cluster: expands horizontally and vertically with
 * bleed and uses a radial falloff inside a rounded rect so there are no hard side edges.
 */
private fun Modifier.statusElementFade(color: Color): Modifier = drawWithCache {
    val bleedX = 14.dp.toPx()
    val above = 12.dp.toPx()
    val below = 18.dp.toPx()
    val left = -bleedX
    val top = -above
    val drawWidth = size.width + bleedX * 2f
    val drawHeight = size.height + above + below
    val cornerRadius = minOf(drawWidth, drawHeight) * 0.45f
    val path = Path().apply {
        addRoundRect(
            RoundRect(
                Rect(left, top, left + drawWidth, top + drawHeight),
                topLeft = CornerRadius(cornerRadius),
                topRight = CornerRadius(cornerRadius),
                bottomRight = CornerRadius(cornerRadius),
                bottomLeft = CornerRadius(cornerRadius)
            )
        )
    }
    val featherColor = Color.Black
    val center = Offset(size.width / 2f, size.height * 0.35f)
    val radius = maxOf(drawWidth, drawHeight) * 0.62f
    val brush = Brush.radialGradient(
        0.0f to featherColor.copy(alpha = 0.52f),
        0.55f to featherColor.copy(alpha = 0.28f),
        1.0f to Color.Transparent,
        center = center,
        radius = radius.coerceAtLeast(1f)
    )
    onDrawBehind {
        drawPath(path = path, brush = brush)
    }
}

@Composable
private fun StatusBarWifiIcon(level: Int, color: Color) {
    Canvas(modifier = Modifier.size(width = 15.dp, height = 13.dp)) {
        val cx = size.width / 2f
        val cy = size.height * 0.88f
        val strokeW = size.width * 0.11f
        val dimColor = color.copy(alpha = 0.28f)
        // Dot (level >= 1)
        drawCircle(
            color = if (level >= 1) color else dimColor,
            radius = strokeW * 0.72f,
            center = Offset(cx, cy)
        )
        val radii = listOf(size.height * 0.34f, size.height * 0.58f, size.height * 0.82f)
        radii.forEachIndexed { idx, r ->
            val lit = level >= (idx + 2)
            drawArc(
                color = if (lit) color else dimColor,
                startAngle = -135f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(cx - r, cy - r),
                size = androidx.compose.ui.geometry.Size(r * 2f, r * 2f),
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
private fun StatusBarCellularIcon(simLevels: List<Int>, color: Color) {
    val dual = simLevels.size >= 2
    val sim1 = simLevels.getOrElse(0) { 0 }
    val sim2 = simLevels.getOrElse(1) { 0 }
    val dimColor = color.copy(alpha = 0.28f)
    Canvas(modifier = Modifier.size(width = 15.dp, height = 13.dp)) {
        val barCount = 4
        val gap = size.width * 0.12f
        val barW = (size.width - gap * (barCount - 1)) / barCount
        val corner = androidx.compose.ui.geometry.CornerRadius(barW / 2f, barW / 2f)
        if (!dual) {
            for (i in 0 until barCount) {
                val frac = (i + 1) / barCount.toFloat()
                val h = size.height * (0.28f + 0.72f * frac)
                val x = i * (barW + gap)
                val y = size.height - h
                drawRoundRect(
                    color = if (sim1 >= i + 1) color else dimColor,
                    topLeft = Offset(x, y),
                    size = androidx.compose.ui.geometry.Size(barW, h),
                    cornerRadius = corner
                )
            }
        } else {
            // Dual-SIM stacked bars matching reference: taller ascending bars on top (SIM 1),
            // compact lower bars directly underneath (SIM 2).
            val lowerH = size.height * 0.22f
            val rowGap = size.height * 0.10f
            val upperBottom = size.height - lowerH - rowGap
            for (i in 0 until barCount) {
                val frac = (i + 1) / barCount.toFloat()
                val h = upperBottom * (0.34f + 0.66f * frac)
                val x = i * (barW + gap)
                drawRoundRect(
                    color = if (sim1 >= i + 1) color else dimColor,
                    topLeft = Offset(x, upperBottom - h),
                    size = androidx.compose.ui.geometry.Size(barW, h),
                    cornerRadius = corner
                )
                drawRoundRect(
                    color = if (sim2 >= i + 1) color else dimColor,
                    topLeft = Offset(x, size.height - lowerH),
                    size = androidx.compose.ui.geometry.Size(barW, lowerH),
                    cornerRadius = corner
                )
            }
        }
    }
}

@Composable
private fun StatusBarPillBattery(
    percent: Int,
    charging: Boolean,
    saver: Boolean,
    fgColor: Color,
    surfaceColor: Color
) {
    val fillFraction = (percent / 100f).coerceIn(0f, 1f)
    val fillColor = when {
        charging -> Color(0xFF34D399)
        saver -> PowerSaverAmber
        percent <= 15 -> Color(0xFFF87171)
        else -> fgColor
    }
    // The state colours are saturated, so they take dark text in both themes.
    val onStateColor = charging || saver || percent <= 15
    Box(
        modifier = Modifier
            .width(30.dp)
            .height(15.dp)
            .clip(RoundedCornerShape(50))
            .background(fgColor.copy(alpha = 0.28f)),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .fillMaxWidth(fillFraction)
                .background(fillColor)
        )
        Text(
            text = percent.toString(),
            fontSize = 9.5.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            color = when {
                onStateColor -> Color(0xFF14160F)
                fillFraction >= 0.45f -> surfaceColor
                else -> fgColor
            }
        )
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
    var replyCapsuleId by remember { mutableStateOf<String?>(null) }
    var replyText by remember { mutableStateOf("") }

    BackHandler(enabled = visible) { onDismiss() }

    LaunchedEffect(visible) {
        if (!visible) {
            replyCapsuleId = null
            replyText = ""
        }
    }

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
                .padding(top = 42.dp, start = 14.dp, end = 14.dp)
        ) {
            StuffLiquidGlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                shape = RoundedCornerShape(26.dp),
                variant = StuffGlassVariant.REGULAR
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .imePadding()
                        .verticalScroll(rememberScrollState())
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
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }

                    if (capsules.isEmpty()) {
                        Text(
                            text = "No active tasks right now.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        capsules.forEach { capsule ->
                            val accent = Color(capsule.accentArgb)
                            val timerText = formatCapsuleTimer(capsule, nowMs)
                            val liveProgress = StuffLiveCapsuleProgress.effectiveProgress(capsule, nowMs)
                            var swipeOffsetX by remember(capsule.id) { mutableFloatStateOf(0f) }
                            val dismissPx = with(androidx.compose.ui.platform.LocalDensity.current) { 110.dp.toPx() }
                            StuffLiquidGlassSurface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .offset { IntOffset(swipeOffsetX.roundToInt(), 0) }
                                    .pointerInput(capsule.id) {
                                        detectHorizontalDragGestures(
                                            onHorizontalDrag = { change, dragAmount ->
                                                change.consume()
                                                swipeOffsetX += dragAmount
                                            },
                                            onDragEnd = {
                                                if (abs(swipeOffsetX) > dismissPx) {
                                                    StuffLiveCapsuleStore.remove(context, capsule.id)
                                                }
                                                swipeOffsetX = 0f
                                            },
                                            onDragCancel = { swipeOffsetX = 0f }
                                        )
                                    }
                                    .clickable {
                                        onDismiss()
                                        if (capsule.appId.isNotBlank()) {
                                            MiniAppWindowLauncher.launch(context, capsule.appId)
                                        }
                                    },
                                shape = RoundedCornerShape(20.dp),
                                variant = StuffGlassVariant.REGULAR
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(accent.copy(alpha = 0.14f))
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier.size(36.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .background(accent.copy(alpha = 0.24f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = capsuleIcon(capsule.iconKey),
                                                    contentDescription = null,
                                                    tint = accent,
                                                    modifier = Modifier.size(17.dp)
                                                )
                                            }
                                            liveProgress?.let { p ->
                                                Canvas(modifier = Modifier.size(36.dp)) {
                                                    drawArc(
                                                        color = Color.White.copy(alpha = 0.16f),
                                                        startAngle = -90f,
                                                        sweepAngle = 360f,
                                                        useCenter = false,
                                                        style = Stroke(width = 2.5.dp.toPx())
                                                    )
                                                    drawArc(
                                                        color = accent,
                                                        startAngle = -90f,
                                                        sweepAngle = 360f * p.coerceIn(0f, 1f),
                                                        useCenter = false,
                                                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                                                    )
                                                }
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = capsule.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White,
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
                                                    color = Color.White.copy(alpha = 0.75f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        capsule.actions.forEach { action ->
                                            IconButton(
                                                onClick = {
                                                    if (action.inputLabel != null) {
                                                        replyCapsuleId =
                                                            if (replyCapsuleId == capsule.id) null else capsule.id
                                                        replyText = ""
                                                    } else {
                                                        StuffLiveCapsuleStore.invokeAction(context, action)
                                                        if (action.removesCapsule) {
                                                            StuffLiveCapsuleStore.remove(context, capsule.id)
                                                        }
                                                    }
                                                },
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (action.inputLabel != null && replyCapsuleId == capsule.id) {
                                                            accent.copy(alpha = 0.5f)
                                                        } else {
                                                            Color.White.copy(alpha = 0.16f)
                                                        }
                                                    )
                                            ) {
                                                Icon(
                                                    imageVector = capsuleActionIcon(action.iconKey),
                                                    contentDescription = action.label,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                    val replyAction = capsule.actions.firstOrNull { it.inputLabel != null }
                                    if (replyCapsuleId == capsule.id && replyAction != null) {
                                        val sendReply = {
                                            val text = replyText.trim()
                                            if (text.isNotEmpty()) {
                                                StuffLiveCapsuleStore.invokeAction(context, replyAction, text)
                                                if (replyAction.removesCapsule) {
                                                    StuffLiveCapsuleStore.remove(context, capsule.id)
                                                }
                                                replyCapsuleId = null
                                                replyText = ""
                                            }
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(Color.White.copy(alpha = 0.12f))
                                                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            BasicTextField(
                                                value = replyText,
                                                onValueChange = { replyText = it },
                                                modifier = Modifier.weight(1f),
                                                singleLine = true,
                                                textStyle = TextStyle(
                                                    color = Color.White,
                                                    fontSize = 14.sp
                                                ),
                                                cursorBrush = SolidColor(accent),
                                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                                keyboardActions = KeyboardActions(onSend = { sendReply() }),
                                                decorationBox = { inner ->
                                                    if (replyText.isEmpty()) {
                                                        Text(
                                                            text = replyAction.inputLabel.orEmpty(),
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            color = Color.White.copy(alpha = 0.5f)
                                                        )
                                                    }
                                                    inner()
                                                }
                                            )
                                            IconButton(
                                                onClick = sendReply,
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Send,
                                                    contentDescription = "Send",
                                                    tint = if (replyText.isBlank()) Color.White.copy(alpha = 0.4f) else accent,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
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
    revealProgress: Float,
    initialPage: Int,
    notifications: List<StuffNotificationItem>,
    onDragFractionDelta: ((Float) -> Unit)? = null,
    onDragDelta: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    if (revealProgress <= 0.005f) return

    val pagerState = rememberPagerState(initialPage = initialPage.coerceIn(0, 1)) { 2 }
    var screenHeightPx by remember { mutableFloatStateOf(2400f) }
    val handleDrag: (Float) -> Unit = { dy ->
        if (onDragFractionDelta != null) {
            onDragFractionDelta(dy / screenHeightPx.coerceAtLeast(1f))
        } else {
            onDragDelta(dy)
        }
    }

    BackHandler(enabled = revealProgress > 0.25f) { onDismiss() }

    LaunchedEffect(initialPage, revealProgress > 0.01f) {
        if (revealProgress <= 0.08f) {
            pagerState.scrollToPage(initialPage.coerceIn(0, 1))
        }
    }

    val scrimAlpha = (revealProgress * 0.64f).coerceIn(0f, 0.64f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { screenHeightPx = it.height.toFloat().coerceAtLeast(1f) }
            .background(Color.Black.copy(alpha = scrimAlpha))
            .navigationBarsPadding()
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = revealProgress >= 0.99f,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = -(1f - revealProgress) * screenHeightPx
                    alpha = (0.25f + 0.75f * revealProgress).coerceIn(0f, 1f)
                }
        ) { page ->
            if (page == 0) {
                NotificationCenterPage(
                    notifications = notifications,
                    revealProgress = revealProgress,
                    onDragDelta = handleDrag,
                    onDragEnd = onDragEnd,
                    onDismiss = onDismiss
                )
            } else {
                ControlCenterPage(
                    isVisible = revealProgress > 0.35f && pagerState.currentPage == 1,
                    revealProgress = revealProgress,
                    onDragDelta = handleDrag,
                    onDragEnd = onDragEnd,
                    onDismiss = onDismiss
                )
            }
        }

        // Bottom grab handle: always dismisses 1:1 from the bottom regardless of list scroll.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(Unit) {
                    var lastDelta = 0f
                    detectVerticalDragGestures(
                        onDragStart = { lastDelta = 0f },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            lastDelta = dragAmount
                            handleDrag(dragAmount)
                        },
                        onDragEnd = { onDragEnd(lastDelta) },
                        onDragCancel = { onDragEnd(lastDelta) }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.35f * revealProgress.coerceIn(0f, 1f)))
            )
        }
    }
}

@Composable
private fun NotificationCenterPage(
    notifications: List<StuffNotificationItem>,
    revealProgress: Float,
    onDragDelta: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var hasAccess by remember { mutableStateOf(StuffNotificationStore.hasNotificationAccess(context)) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                hasAccess = StuffNotificationStore.hasNotificationAccess(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val listState = rememberLazyListState()
    val currentReveal by rememberUpdatedState(revealProgress)
    var lastUpDelta by remember { mutableFloatStateOf(0f) }
    var gestureStartedAtBottom by remember { mutableStateOf(false) }
    var draggingShade by remember { mutableStateOf(false) }

    val closeOnBottomConnection = remember(listState) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if ((draggingShade || currentReveal < 0.999f) && available.y != 0f) {
                    if (currentReveal >= 0.999f && available.y > 0f) {
                        draggingShade = false
                        return Offset.Zero
                    }
                    draggingShade = true
                    lastUpDelta = available.y
                    onDragDelta(available.y)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (gestureStartedAtBottom && available.y < 0f && !listState.canScrollForward) {
                    draggingShade = true
                    lastUpDelta = available.y
                    onDragDelta(available.y)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (draggingShade || currentReveal < 0.999f) {
                    draggingShade = false
                    val flingDelta = when {
                        available.y < -180f -> -32f
                        available.y > 180f -> 32f
                        else -> lastUpDelta
                    }
                    lastUpDelta = 0f
                    onDragEnd(flingDelta)
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(notifications.isEmpty()) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        if (event.type == androidx.compose.ui.input.pointer.PointerEventType.Press) {
                            gestureStartedAtBottom = notifications.isEmpty() || !listState.canScrollForward
                            lastUpDelta = 0f
                        }
                    }
                }
            }
            .nestedScroll(closeOnBottomConnection)
            .pointerInput(notifications.isEmpty()) {
                var lastDelta = 0f
                detectVerticalDragGestures(
                    onDragStart = { lastDelta = 0f },
                    onVerticalDrag = { change, dragAmount ->
                        val canControlShade = draggingShade ||
                            currentReveal < 0.999f ||
                            (gestureStartedAtBottom && (notifications.isEmpty() || (dragAmount < 0f && !listState.canScrollForward)))
                        if (canControlShade) {
                            change.consume()
                            draggingShade = true
                            lastDelta = dragAmount
                            onDragDelta(dragAmount)
                        }
                    },
                    onDragEnd = {
                        if (draggingShade || gestureStartedAtBottom) {
                            draggingShade = false
                            onDragEnd(lastDelta)
                        }
                    },
                    onDragCancel = {
                        if (draggingShade || gestureStartedAtBottom) {
                            draggingShade = false
                            onDragEnd(lastDelta)
                        }
                    }
                )
            }
            .padding(top = 40.dp, start = 16.dp, end = 16.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                    var lastDelta = 0f
                    detectVerticalDragGestures(
                        onDragStart = { lastDelta = 0f },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            lastDelta = dragAmount
                            onDragDelta(dragAmount)
                        },
                        onDragEnd = { onDragEnd(lastDelta) },
                        onDragCancel = { onDragEnd(lastDelta) }
                    )
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Notifications",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!hasAccess) {
                    TextButton(onClick = { StuffNotificationStore.openNotificationAccessSettings(context) }) {
                        Text("Allow all apps", fontSize = 12.sp, color = Color.White.copy(alpha = 0.85f))
                    }
                }
                if (notifications.isNotEmpty()) {
                    TextButton(onClick = { StuffNotificationStore.clearAll(context) }) {
                        Text("Clear all", fontSize = 12.sp, color = Color.White.copy(alpha = 0.85f))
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
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Notifications,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.45f),
                        modifier = Modifier.size(34.dp)
                    )
                    Text(
                        text = "No notifications",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                }
            }
        } else {
            val groups = remember(notifications) {
                notifications
                    .groupBy { if (!it.isExternal && it.appId.isNotBlank()) "app:${it.appId}" else "pkg:${it.sourcePackage}" }
                    .toList()
                    .sortedByDescending { (_, items) -> items.maxOf { it.timestampMs } }
            }
            LazyColumn(
                state = listState,
                userScrollEnabled = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                groups.forEach { (groupKey, groupItems) ->
                    item(key = "header_$groupKey") {
                        val head = groupItems.first()
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                        ) {
                            StuffNotificationAppIcon(
                                appId = head.appId,
                                sourcePackage = head.sourcePackage,
                                isExternal = head.isExternal,
                                size = 18.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = head.appName.ifBlank { head.sourcePackage },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.weight(1f)
                            )
                            if (groupItems.size > 1) {
                                Text(
                                    text = "${groupItems.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.6f)
                                )
                                Spacer(Modifier.width(8.dp))
                                TextButton(
                                    onClick = { groupItems.forEach { StuffNotificationStore.dismiss(context, it) } },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) {
                                    Text("Clear", fontSize = 11.sp, color = Color.White.copy(alpha = 0.7f))
                                }
                            }
                        }
                    }
                    items(groupItems, key = { it.id }) { item ->
                        var notifOffsetX by remember(item.id) { mutableFloatStateOf(0f) }
                        val dismissPx = with(androidx.compose.ui.platform.LocalDensity.current) { 110.dp.toPx() }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .offset { IntOffset(notifOffsetX.roundToInt(), 0) }
                                .pointerInput(item.id) {
                                    detectHorizontalDragGestures(
                                        onHorizontalDrag = { change, dragAmount ->
                                            if (abs(notifOffsetX + dragAmount) > 18f) {
                                                change.consume()
                                            }
                                            notifOffsetX += dragAmount
                                        },
                                        onDragEnd = {
                                            if (abs(notifOffsetX) > dismissPx) {
                                                StuffNotificationStore.dismiss(context, item)
                                            }
                                            notifOffsetX = 0f
                                        },
                                        onDragCancel = { notifOffsetX = 0f }
                                    )
                                },
                            shape = RoundedCornerShape(18.dp),
                            color = Color.White.copy(alpha = 0.10f)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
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
                                    StuffNotificationAppIcon(
                                        appId = item.appId,
                                        sourcePackage = item.sourcePackage,
                                        isExternal = item.isExternal,
                                        size = 16.dp
                                    )
                                    Spacer(Modifier.width(6.dp))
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
                                        color = Color.White.copy(alpha = 0.72f)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    IconButton(
                                        onClick = { StuffNotificationStore.dismiss(context, item) },
                                        modifier = Modifier.size(22.dp)
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(14.dp))
                                    }
                                }
                                if (item.title.isNotBlank()) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                }
                                if (item.body.isNotBlank()) {
                                    Text(
                                        text = item.body,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.8f),
                                        maxLines = 3,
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
    }
}

@Composable
private fun ControlCenterPage(
    isVisible: Boolean,
    revealProgress: Float,
    onDragDelta: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var config by remember { mutableStateOf(StuffQuickPanelConfig.load(context)) }
    var liveCards by remember { mutableStateOf(StuffLiveCardStore.read(context)) }
    var isEditing by remember { mutableStateOf(false) }

    var timeLabel by remember { mutableStateOf(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())) }
    var dateLabel by remember { mutableStateOf(SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(Date())) }
    var batteryPct by remember { mutableIntStateOf(100) }
    var batteryCharging by remember { mutableStateOf(false) }
    var wifiOn by remember { mutableStateOf(false) }
    var mobileDataOn by remember { mutableStateOf(false) }
    var btOn by remember { mutableStateOf(false) }
    var torchOn by remember { mutableStateOf(false) }
    var autoRotateOn by remember { mutableStateOf(false) }
    var dndOn by remember { mutableStateOf(false) }

    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVol = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var volumeFrac by remember {
        mutableFloatStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol)
    }
    var brightnessFrac by remember {
        val cur = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        }.getOrDefault(128)
        mutableFloatStateOf((cur / 255f).coerceIn(0f, 1f))
    }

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

    var hotspotOn by remember {
        val f = File(context.applicationContext.filesDir, "stuff_hotspot_state.txt")
        mutableStateOf(runCatching { f.exists() && f.readText().trim() == "1" }.getOrDefault(false))
    }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == "com.yilai.hotspot.STATE_CHANGED") {
                    hotspotOn = intent.getBooleanExtra("running", false)
                }
            }
        }
        runCatching {
            context.registerReceiver(
                receiver,
                IntentFilter("com.yilai.hotspot.STATE_CHANGED"),
                Context.RECEIVER_NOT_EXPORTED
            )
        }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    var azimuthDeg by remember { mutableFloatStateOf(0f) }
    var pitchDeg by remember { mutableFloatStateOf(0f) }
    var rollDeg by remember { mutableFloatStateOf(0f) }

    DisposableEffect(isVisible, config.showCompassLevel, isEditing) {
        if (!isVisible || !config.showCompassLevel || isEditing) {
            onDispose { }
        } else {
            val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            val rotSensor = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            val listener = object : SensorEventListener {
                private val rotMatrix = FloatArray(9)
                private val orientation = FloatArray(3)
                override fun onSensorChanged(event: SensorEvent) {
                    SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                    SensorManager.getOrientation(rotMatrix, orientation)
                    azimuthDeg = ((Math.toDegrees(orientation[0].toDouble()) + 360.0) % 360.0).toFloat()
                    pitchDeg = Math.toDegrees(orientation[1].toDouble()).toFloat()
                    rollDeg = Math.toDegrees(orientation[2].toDouble()).toFloat()
                }
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            if (rotSensor != null) {
                sm.registerListener(listener, rotSensor, SensorManager.SENSOR_DELAY_UI)
            }
            onDispose { sm?.unregisterListener(listener) }
        }
    }

    LaunchedEffect(isVisible) {
        while (isVisible) {
            val now = Date()
            timeLabel = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
            dateLabel = SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(now)
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            batteryPct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.coerceIn(0, 100) ?: 100
            batteryCharging = bm?.isCharging == true
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            wifiOn = runCatching { wm?.isWifiEnabled == true }.getOrDefault(false)
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
            mobileDataOn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
            val btm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            btOn = runCatching { btm?.adapter?.isEnabled == true }.getOrDefault(false)
            autoRotateOn = runCatching {
                Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
            }.getOrDefault(false)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            dndOn = runCatching {
                nm != null && nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
            }.getOrDefault(false)
            volumeFrac = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol
            liveCards = StuffLiveCardStore.read(context)
            delay(2_000L)
        }
    }

    fun setBrightness(fraction: Float) {
        val f = fraction.coerceIn(0f, 1f)
        brightnessFrac = f
        val act = context as? Activity
        act?.window?.attributes = act.window.attributes.apply { screenBrightness = f }
        if (Settings.System.canWrite(context)) {
            runCatching {
                Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, (f * 255f).roundToInt().coerceIn(0, 255))
            }
        }
    }

    fun setVolume(fraction: Float) {
        val f = fraction.coerceIn(0f, 1f)
        volumeFrac = f
        val target = (f * maxVol).roundToInt().coerceIn(0, maxVol)
        runCatching { audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0) }
    }

    fun openSettingsIntent(action: String) {
        runCatching {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            onDismiss()
        }
    }

    val allTileSpecs = mapOf(
        "wifi" to OsQuickTileSpec(
            id = "wifi",
            label = "Wi-Fi",
            subtitle = if (wifiOn) "On" else "Off",
            icon = Icons.Rounded.Wifi,
            active = wifiOn,
            onClick = { openSettingsIntent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) },
            onLongClick = { openSettingsIntent(Settings.ACTION_WIFI_SETTINGS) }
        ),
        "mobile_data" to OsQuickTileSpec(
            id = "mobile_data",
            label = "Mobile Data",
            subtitle = if (mobileDataOn) "Active" else "Standby",
            icon = Icons.Rounded.SignalCellularAlt,
            active = mobileDataOn,
            onClick = { openSettingsIntent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) },
            onLongClick = { openSettingsIntent(Settings.ACTION_DATA_ROAMING_SETTINGS) }
        ),
        "bluetooth" to OsQuickTileSpec(
            id = "bluetooth",
            label = "Bluetooth",
            subtitle = if (btOn) "On" else "Off",
            icon = Icons.Rounded.Bluetooth,
            active = btOn,
            onClick = { openSettingsIntent(Settings.ACTION_BLUETOOTH_SETTINGS) },
            onLongClick = { openSettingsIntent(Settings.ACTION_BLUETOOTH_SETTINGS) }
        ),
        "hotspot" to OsQuickTileSpec(
            id = "hotspot",
            label = "Hotspot",
            subtitle = if (hotspotOn) "Active" else "Off",
            icon = Icons.Rounded.WifiTethering,
            active = hotspotOn,
            onClick = {
                val intent = Intent("com.yilai.hotspot.TOGGLE").apply {
                    component = ComponentName(context.packageName, "com.eli.hotspot.HotspotForegroundService")
                }
                runCatching {
                    if (!hotspotOn) ContextCompat.startForegroundService(context, intent)
                    else context.startService(intent)
                    hotspotOn = !hotspotOn
                }.onFailure {
                    Toast.makeText(context, "Unable to toggle Hotspot", Toast.LENGTH_SHORT).show()
                }
            },
            onLongClick = {
                onDismiss()
                runCatching {
                    val intent = Intent().apply {
                        component = ComponentName(context.packageName, "com.yilai.minios.StuffSettingsActivity")
                        putExtra("com.yilai.minios.EXTRA_INITIAL_SECTION", "CONNECTIONS")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                }
            }
        ),
        "torch" to OsQuickTileSpec(
            id = "torch",
            label = "Torch",
            subtitle = if (torchOn) "On" else "Off",
            icon = if (torchOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
            active = torchOn,
            onClick = {
                val camId = backTorchCameraId
                if (camId != null && cameraManager != null) {
                    runCatching {
                        cameraManager.setTorchMode(camId, !torchOn)
                        torchOn = !torchOn
                    }.onFailure {
                        Toast.makeText(context, "Flashlight unavailable", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    Toast.makeText(context, "No flashlight on this device", Toast.LENGTH_SHORT).show()
                }
            }
        ),
        "qr_scanner" to OsQuickTileSpec(
            id = "qr_scanner",
            label = "QR Scanner",
            subtitle = "Scan code",
            icon = Icons.Rounded.QrCodeScanner,
            active = false,
            onClick = {
                onDismiss()
                runCatching {
                    val intent = Intent().apply {
                        setClassName(context.packageName, "com.eli.camera.MainActivity")
                        putExtra("stuff_start_mode", "qr")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                }.onFailure {
                    StuffHandoffs.openMiniApp(context, "camera")
                }
            }
        ),
        "auto_rotate" to OsQuickTileSpec(
            id = "auto_rotate",
            label = "Auto-Rotate",
            subtitle = if (autoRotateOn) "On" else "Locked",
            icon = Icons.Rounded.ScreenRotation,
            active = autoRotateOn,
            onClick = {
                if (Settings.System.canWrite(context)) {
                    val next = if (autoRotateOn) 0 else 1
                    Settings.System.putInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, next)
                    autoRotateOn = next == 1
                } else {
                    runCatching {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                                Uri.parse("package:${context.packageName}")
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            }
        ),
        "dnd" to OsQuickTileSpec(
            id = "dnd",
            label = "Do Not Disturb",
            subtitle = if (dndOn) "On" else "Off",
            icon = Icons.Rounded.DoNotDisturbOn,
            active = dndOn,
            onClick = {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                if (nm != null && nm.isNotificationPolicyAccessGranted) {
                    val nextFilter = if (dndOn) NotificationManager.INTERRUPTION_FILTER_ALL else NotificationManager.INTERRUPTION_FILTER_PRIORITY
                    nm.setInterruptionFilter(nextFilter)
                    dndOn = !dndOn
                } else {
                    openSettingsIntent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                }
            },
            onLongClick = { openSettingsIntent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS) }
        )
    )

    val activeTiles = config.enabledTiles.mapNotNull { allTileSpecs[it] }
    val scrollState = rememberScrollState()
    val currentReveal by rememberUpdatedState(revealProgress)
    var lastUpDelta by remember { mutableFloatStateOf(0f) }
    // Whether the list was already at its end when this gesture began. Without it, one continuous
    // scroll that runs out of list would hand its leftover to the shade and close the panel in the
    // same flick. Closing has to be a fresh gesture that starts on an already-finished list.
    var gestureStartedAtBottom by remember { mutableStateOf(false) }
    var draggingShade by remember { mutableStateOf(false) }

    val swipeCloseConnection = remember(scrollState) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if ((draggingShade || currentReveal < 0.999f) && available.y != 0f) {
                    if (currentReveal >= 0.999f && available.y > 0f) {
                        draggingShade = false
                        return Offset.Zero
                    }
                    draggingShade = true
                    lastUpDelta = available.y
                    onDragDelta(available.y)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (gestureStartedAtBottom && available.y < 0f && scrollState.value >= scrollState.maxValue) {
                    draggingShade = true
                    lastUpDelta = available.y
                    onDragDelta(available.y)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (draggingShade || currentReveal < 0.999f) {
                    draggingShade = false
                    val flingDelta = when {
                        available.y < -180f -> -32f
                        available.y > 180f -> 32f
                        else -> lastUpDelta
                    }
                    lastUpDelta = 0f
                    onDragEnd(flingDelta)
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        if (event.type == androidx.compose.ui.input.pointer.PointerEventType.Press) {
                            gestureStartedAtBottom = scrollState.value >= scrollState.maxValue
                            lastUpDelta = 0f
                        }
                    }
                }
            }
            .nestedScroll(swipeCloseConnection)
            .pointerInput(Unit) {
                var lastDelta = 0f
                var movedShade = false
                detectVerticalDragGestures(
                    onDragStart = {
                        lastDelta = 0f
                        movedShade = false
                    },
                    onVerticalDrag = { change, dragAmount ->
                        val canControlShade = draggingShade ||
                            currentReveal < 0.999f ||
                            (gestureStartedAtBottom && dragAmount < 0f && scrollState.value >= scrollState.maxValue)
                        if (canControlShade) {
                            change.consume()
                            draggingShade = true
                            lastDelta = dragAmount
                            movedShade = true
                            onDragDelta(dragAmount)
                        }
                    },
                    onDragEnd = {
                        if (movedShade || draggingShade) {
                            draggingShade = false
                            onDragEnd(lastDelta)
                        }
                    },
                    onDragCancel = {
                        if (movedShade || draggingShade) {
                            draggingShade = false
                            onDragEnd(lastDelta)
                        }
                    }
                )
            }
            .verticalScroll(scrollState, enabled = true)
            .padding(top = 40.dp, start = 16.dp, end = 16.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header: Time, Date, Battery + small Edit & Settings buttons at top-right
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                    var lastDelta = 0f
                    detectVerticalDragGestures(
                        onDragStart = { lastDelta = 0f },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            lastDelta = dragAmount
                            onDragDelta(dragAmount)
                        },
                        onDragEnd = { onDragEnd(lastDelta) },
                        onDragCancel = { onDragEnd(lastDelta) }
                    )
                }
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = timeLabel,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.78f)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (batteryCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                            contentDescription = null,
                            tint = if (batteryCharging) Color(0xFF4ADE80) else Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "$batteryPct%",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                }
            }

            var showProfileDialog by remember { mutableStateOf(false) }
            val activeProfile = remember {
                com.yilai.stuff.core.profiles.StuffProfileRegistry.activeProfile(context)
            }
            StuffGlassIconButton(
                icon = Icons.Rounded.Person,
                contentDescription = activeProfile?.name?.let { "Profile: $it" } ?: "Profile",
                onClick = { showProfileDialog = true },
                tint = Color.White,
                variant = StuffGlassVariant.REGULAR
            )
            Spacer(Modifier.width(8.dp))
            StuffGlassIconButton(
                icon = if (isEditing) Icons.Rounded.Check else Icons.Rounded.Edit,
                contentDescription = if (isEditing) "Done customizing" else "Customize quick panel",
                onClick = { isEditing = !isEditing },
                tint = if (isEditing) MaterialTheme.colorScheme.primary else Color.White,
                variant = StuffGlassVariant.REGULAR
            )
            Spacer(Modifier.width(8.dp))
            StuffGlassIconButton(
                icon = Icons.Rounded.Settings,
                contentDescription = "Stuff Settings",
                onClick = {
                    onDismiss()
                    runCatching {
                        val intent = Intent().apply {
                            component = ComponentName(context.packageName, "com.yilai.minios.StuffSettingsActivity")
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    }
                },
                tint = Color.White,
                variant = StuffGlassVariant.REGULAR
            )
            if (showProfileDialog) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { showProfileDialog = false },
                    title = { Text(activeProfile?.name ?: "Profile") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (activeProfile?.hasPin == true) {
                                androidx.compose.material3.TextButton(
                                    onClick = {
                                        showProfileDialog = false
                                        onDismiss()
                                        com.yilai.stuff.core.profiles.StuffSessionSupervisor.lockActiveSession(context)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Lock profile") }
                            }
                            androidx.compose.material3.TextButton(
                                onClick = {
                                    showProfileDialog = false
                                    onDismiss()
                                    com.yilai.stuff.core.profiles.StuffSessionSupervisor.requestLogout(context)
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Switch profile") }
                            androidx.compose.material3.TextButton(
                                onClick = {
                                    showProfileDialog = false
                                    onDismiss()
                                    com.yilai.stuff.core.profiles.StuffSessionSupervisor.requestLogout(context)
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Log out") }
                            androidx.compose.material3.TextButton(
                                onClick = {
                                    showProfileDialog = false
                                    onDismiss()
                                    runCatching {
                                        val intent = Intent().apply {
                                            component = ComponentName(context.packageName, "com.yilai.minios.StuffSettingsActivity")
                                            putExtra("com.yilai.minios.EXTRA_INITIAL_SECTION", "PROFILES")
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        context.startActivity(intent)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Manage profiles") }
                        }
                    },
                    confirmButton = {},
                    dismissButton = {
                        androidx.compose.material3.TextButton(onClick = { showProfileDialog = false }) {
                            Text("Close")
                        }
                    }
                )
            }
        }

        if (isEditing) {
            OsQuickPanelCustomizer(
                config = config,
                tileLabels = allTileSpecs.mapValues { it.value.label },
                onUpdateConfig = { updated ->
                    config = updated
                    StuffQuickPanelConfig.save(context, updated)
                }
            )
        } else {
            val hasSliders = config.showBrightnessSlider || config.showVolumeSlider
            if (hasSliders && config.sliderStyle == StuffQuickSliderStyle.VERTICAL) {
                val topTiles = activeTiles.take(4)
                val restTiles = activeTiles.drop(4)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1.35f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        topTiles.chunked(2).forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                row.forEach { tile ->
                                    OsQuickPanelTile(
                                        spec = tile,
                                        compact = true,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(82.dp)
                                    )
                                }
                                if (row.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .weight(0.85f)
                            .height(174.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (config.showBrightnessSlider) {
                            OsVerticalGlassSlider(
                                value = brightnessFrac,
                                onValueChange = ::setBrightness,
                                icon = Icons.Rounded.BrightnessHigh,
                                label = "Bright",
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }
                        if (config.showVolumeSlider) {
                            OsVerticalGlassSlider(
                                value = volumeFrac,
                                onValueChange = ::setVolume,
                                icon = if (volumeFrac <= 0.01f) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                label = "Vol",
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }
                    }
                }

                restTiles.chunked(2).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        row.forEach { tile ->
                            OsQuickPanelTile(
                                spec = tile,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(74.dp)
                            )
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            } else {
                activeTiles.chunked(2).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        row.forEach { tile ->
                            OsQuickPanelTile(
                                spec = tile,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(76.dp)
                            )
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                if (config.showBrightnessSlider) {
                    OsHorizontalGlassSlider(
                        value = brightnessFrac,
                        onValueChange = ::setBrightness,
                        icon = Icons.Rounded.BrightnessHigh,
                        label = "Brightness"
                    )
                }
                if (config.showVolumeSlider) {
                    OsHorizontalGlassSlider(
                        value = volumeFrac,
                        onValueChange = ::setVolume,
                        icon = if (volumeFrac <= 0.01f) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        label = "Volume"
                    )
                }
            }

            if (config.showCompassLevel) {
                OsCompassLevelGlassCard(
                    azimuthDeg = azimuthDeg,
                    pitchDeg = pitchDeg,
                    rollDeg = rollDeg
                )
            }

            if (config.showNowPlaying && !liveCards.musicTitle.isNullOrBlank()) {
                StuffLiquidGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onDismiss()
                            StuffHandoffs.openMiniApp(context, "music")
                        },
                    shape = RoundedCornerShape(24.dp),
                    variant = StuffGlassVariant.REGULAR
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = liveCards.musicTitle.orEmpty(),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = liveCards.musicSubtitle ?: "Now Playing",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.7f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = {
                            runCatching {
                                context.startService(
                                    Intent("com.eli.music.ACTION_PLAY_PAUSE")
                                        .setClassName(context.packageName, "com.eli.music.MusicPlaybackService")
                                )
                            }
                        }) {
                            Icon(
                                imageVector = if (liveCards.musicPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Play or pause",
                                tint = Color.White
                            )
                        }
                        IconButton(onClick = {
                            runCatching {
                                context.startService(
                                    Intent("com.eli.music.ACTION_NEXT")
                                        .setClassName(context.packageName, "com.eli.music.MusicPlaybackService")
                                )
                            }
                        }) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Next track",
                                tint = Color.White
                            )
                        }
                    }
                }
            }

            StuffHotspotNearbyCard()
        }
    }
}

/**
 * Join a nearby Stuff hotspot straight from the control centre, no Hotspot app needed.
 * Scan is user-initiated and stops as soon as the panel goes away.
 */
@Composable
private fun StuffHotspotNearbyCard() {
    val context = LocalContext.current
    val accent = MaterialTheme.colorScheme.primary
    var scanning by remember { mutableStateOf(false) }
    var hosts by remember { mutableStateOf(listOf<StuffHotspotLink.Host>()) }
    var selected by remember { mutableStateOf<StuffHotspotLink.Host?>(null) }
    var passText by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val connectedName by StuffHotspotLink.connectedHostName.collectAsState()
    val vpnActive by StuffHotspotLink.vpnActive.collectAsState()
    val pendingConsent by StuffHotspotLink.pendingVpnConsent.collectAsState()
    var errorText by remember { mutableStateOf<String?>(null) }

    val activity = context as? Activity
    val vpnConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        StuffHotspotLink.onVpnConsentResult(context, result.resultCode == Activity.RESULT_OK)
    }
    LaunchedEffect(pendingConsent) {
        val intent = pendingConsent ?: return@LaunchedEffect
        runCatching { vpnConsentLauncher.launch(intent) }
    }

    DisposableEffect(activity, connectedName) {
        if (activity != null && connectedName == null) {
            HotspotNfcReader.enable(
                activity = activity,
                onPayload = { payload ->
                    busy = true
                    errorText = null
                    val creds = StuffHotspotLink.Credentials(
                        ssid = payload.ssid,
                        passphrase = payload.passphrase,
                        hostIp = payload.hostIp,
                        name = payload.name,
                        httpPort = payload.httpPort,
                        socksPort = payload.socksPort,
                        dnsPort = payload.dnsPort
                    )
                    StuffHotspotLink.join(context, creds) { status ->
                        busy = false
                        if (status.startsWith("Could not")) errorText = status
                    }
                },
                onError = { err -> errorText = err }
            )
        }
        onDispose {
            StuffHotspotLink.stopScan(context)
            if (activity != null) HotspotNfcReader.disable(activity)
        }
    }

    fun beginScan() {
        errorText = null
        if (!StuffHotspotLink.hasPermissions(context)) {
            val activity = context as? Activity
            val perms = if (android.os.Build.VERSION.SDK_INT >= 31) {
                arrayOf(android.Manifest.permission.BLUETOOTH_SCAN, android.Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION)
            }
            if (activity != null) {
                requestStuffPermissionsDialog(
                    activity = activity,
                    miniAppId = "hotspot",
                    permissions = perms,
                    requestCode = 9004,
                    onGranted = {
                        hosts = emptyList()
                        scanning = StuffHotspotLink.startScan(context) { host ->
                            hosts = (hosts.filterNot { it.device.address == host.device.address } + host)
                        }
                        if (!scanning) errorText = "Turn on Bluetooth to find Stuff hotspots"
                    },
                    onDenied = { errorText = "Bluetooth permission needed" }
                )
            } else {
                errorText = "Bluetooth permission needed"
            }
            return
        }
        hosts = emptyList()
        scanning = StuffHotspotLink.startScan(context) { host ->
            hosts = hosts.filterNot { it.device.address == host.device.address } + host
        }
        if (!scanning) errorText = "Turn on Bluetooth to find Stuff hotspots"
    }

    fun connect() {
        val host = selected ?: return
        if (passText.isBlank() || busy) return
        busy = true
        errorText = null
        StuffHotspotLink.stopScan(context)
        scanning = false
        StuffHotspotLink.requestCredentials(context, host.device, passText.trim()) { creds ->
            if (creds == null) {
                busy = false
                errorText = "Wrong password or host unavailable"
            } else {
                StuffHotspotLink.join(context, creds) { status ->
                    busy = false
                    if (status.startsWith("Connected")) {
                        selected = null
                        passText = ""
                        errorText = null
                    } else if (status.startsWith("Could not")) {
                        errorText = status
                    }
                }
            }
        }
    }

    StuffLiquidGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        variant = StuffGlassVariant.REGULAR
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.WifiTethering,
                    contentDescription = null,
                    tint = if (connectedName != null) accent else Color.White.copy(alpha = 0.8f),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = connectedName?.let { "Connected to $it" } ?: "Stuff hotspot",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            connectedName != null && vpnActive -> "Internet active"
                            connectedName != null -> "Setting up internet…"
                            busy -> "Connecting…"
                            scanning -> "Looking nearby…"
                            HotspotNfcReader.isNfcEnabled(context) -> "Tap via NFC or find nearby"
                            else -> "Join a nearby Stuff phone"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.6f),
                        maxLines = 1
                    )
                }
                when {
                    connectedName != null -> TextButton(onClick = {
                        StuffHotspotLink.leave(context)
                    }) { Text("Leave", color = Color.White.copy(alpha = 0.8f)) }
                    busy || scanning -> CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = accent,
                        strokeWidth = 2.dp
                    )
                    else -> TextButton(onClick = ::beginScan) { Text("Find", color = accent) }
                }
            }

            if (errorText != null) {
                Text(
                    text = errorText.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFFF8A80)
                )
            }

            hosts.forEach { host ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = if (selected?.device?.address == host.device.address) 0.14f else 0.07f))
                        .clickable {
                            selected = host
                            errorText = null
                            StuffHotspotLink.stopScan(context)
                            scanning = false
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = host.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (selected?.device?.address == host.device.address) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (selected != null && connectedName == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.12f))
                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value = passText,
                        onValueChange = { passText = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                        cursorBrush = SolidColor(accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { connect() }),
                        decorationBox = { inner ->
                            if (passText.isEmpty()) {
                                Text(
                                    text = "Stuff password",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.5f)
                                )
                            }
                            inner()
                        }
                    )
                    IconButton(onClick = ::connect, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Send,
                            contentDescription = "Connect",
                            tint = if (passText.isBlank() || busy) Color.White.copy(alpha = 0.4f) else accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OsQuickPanelTile(
    spec: OsQuickTileSpec,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val accent = MaterialTheme.colorScheme.primary
    StuffLiquidGlassSurface(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .combinedClickable(
                onClick = spec.onClick,
                onLongClick = spec.onLongClick
            ),
        shape = RoundedCornerShape(22.dp),
        variant = StuffGlassVariant.REGULAR
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (spec.active) accent.copy(alpha = 0.34f) else Color.Transparent)
                .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = 10.dp)
        ) {
            if (compact) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (spec.active) accent else Color.White.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = spec.icon,
                            contentDescription = spec.label,
                            tint = if (spec.active) MaterialTheme.colorScheme.onPrimary else Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = spec.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.align(Alignment.CenterStart)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(if (spec.active) accent else Color.White.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = spec.icon,
                            contentDescription = spec.label,
                            tint = if (spec.active) MaterialTheme.colorScheme.onPrimary else Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = spec.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = spec.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OsVerticalGlassSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.primary
    StuffLiquidGlassSurface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        variant = StuffGlassVariant.REGULAR
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        onValueChange(1f - (offset.y / size.height.toFloat()).coerceIn(0f, 1f))
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        onValueChange(1f - (change.position.y / size.height.toFloat()).coerceIn(0f, 1f))
                    }
                }
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(value.coerceIn(0f, 1f))
                    .background(accent.copy(alpha = 0.78f))
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(20.dp))
                Text(
                    text = "${(value * 100).roundToInt()}%",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.9f)
                )
            }
        }
    }
}

@Composable
private fun OsHorizontalGlassSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    icon: ImageVector,
    label: String
) {
    val accent = MaterialTheme.colorScheme.primary
    StuffLiquidGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
        shape = RoundedCornerShape(24.dp),
        variant = StuffGlassVariant.REGULAR
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        onValueChange((offset.x / size.width.toFloat()).coerceIn(0f, 1f))
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        onValueChange((change.position.x / size.width.toFloat()).coerceIn(0f, 1f))
                    }
                }
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .fillMaxWidth(value.coerceIn(0f, 1f))
                    .background(accent.copy(alpha = 0.72f))
            )
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(20.dp))
                Text(label, style = MaterialTheme.typography.labelLarge, color = Color.White, modifier = Modifier.weight(1f))
                Text("${(value * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.9f))
            }
        }
    }
}

@Composable
private fun OsCompassLevelGlassCard(
    azimuthDeg: Float,
    pitchDeg: Float,
    rollDeg: Float
) {
    val isLevel = abs(pitchDeg) < 1.5f && abs(rollDeg) < 1.5f
    val cardinal = when (((azimuthDeg + 22.5f) % 360f).toInt() / 45) {
        0 -> "N"; 1 -> "NE"; 2 -> "E"; 3 -> "SE"; 4 -> "S"; 5 -> "SW"; 6 -> "W"; else -> "NW"
    }
    val accent = if (isLevel) Color(0xFF4ADE80) else MaterialTheme.colorScheme.primary

    StuffLiquidGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        variant = StuffGlassVariant.REGULAR
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Canvas(modifier = Modifier.size(48.dp)) {
                val r = size.minDimension / 2f - 2f
                val c = Offset(size.width / 2f, size.height / 2f)
                drawCircle(Color.White.copy(alpha = 0.25f), radius = r, center = c, style = Stroke(2f))
                val rad = (-azimuthDeg - 90f) * (PI / 180.0)
                val tip = Offset(c.x + cos(rad).toFloat() * (r - 4f), c.y + sin(rad).toFloat() * (r - 4f))
                drawLine(Color(0xFFF87171), c, tip, strokeWidth = 4f)
                drawCircle(Color.White, radius = 3.5f, center = c)
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Explore, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Text("${azimuthDeg.roundToInt()}° $cardinal", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
                Text(
                    text = if (isLevel) "Level (0°)" else "Pitch ${pitchDeg.roundToInt()}° • Roll ${rollDeg.roundToInt()}°",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isLevel) Color(0xFF4ADE80) else Color.White.copy(alpha = 0.72f)
                )
            }
            Canvas(modifier = Modifier.size(48.dp)) {
                val r = size.minDimension / 2f - 2f
                val c = Offset(size.width / 2f, size.height / 2f)
                drawCircle(Color.White.copy(alpha = 0.25f), radius = r, center = c, style = Stroke(2f))
                drawCircle(accent.copy(alpha = 0.5f), radius = r * 0.32f, center = c, style = Stroke(2f))
                val nx = (rollDeg / 35f).coerceIn(-1f, 1f)
                val ny = (pitchDeg / 35f).coerceIn(-1f, 1f)
                drawCircle(accent, radius = 6.5f, center = Offset(c.x + nx * (r - 7f), c.y + ny * (r - 7f)))
            }
        }
    }
}

@Composable
private fun OsQuickPanelCustomizer(
    config: StuffQuickPanelConfig,
    tileLabels: Map<String, String>,
    onUpdateConfig: (StuffQuickPanelConfig) -> Unit
) {
    StuffLiquidGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        variant = StuffGlassVariant.REGULAR
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Customize Quick Panel", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Color.White)
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Vertical sliders", color = Color.White, modifier = Modifier.weight(1f))
                Switch(
                    checked = config.sliderStyle == StuffQuickSliderStyle.VERTICAL,
                    onCheckedChange = { vertical ->
                        onUpdateConfig(config.copy(sliderStyle = if (vertical) StuffQuickSliderStyle.VERTICAL else StuffQuickSliderStyle.HORIZONTAL))
                    }
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Brightness slider", color = Color.White, modifier = Modifier.weight(1f))
                Switch(checked = config.showBrightnessSlider, onCheckedChange = { onUpdateConfig(config.copy(showBrightnessSlider = it)) })
            }
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Volume slider", color = Color.White, modifier = Modifier.weight(1f))
                Switch(checked = config.showVolumeSlider, onCheckedChange = { onUpdateConfig(config.copy(showVolumeSlider = it)) })
            }
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Compass & bubble level", color = Color.White, modifier = Modifier.weight(1f))
                Switch(checked = config.showCompassLevel, onCheckedChange = { onUpdateConfig(config.copy(showCompassLevel = it)) })
            }
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Now Playing bar", color = Color.White, modifier = Modifier.weight(1f))
                Switch(checked = config.showNowPlaying, onCheckedChange = { onUpdateConfig(config.copy(showNowPlaying = it)) })
            }
            Text("Tiles & Order", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.8f), modifier = Modifier.padding(top = 4.dp))
            val orderedAll = config.enabledTiles + StuffQuickPanelConfig.ALL_TILES.filter { it !in config.enabledTiles }
            orderedAll.forEach { tileId ->
                val enabled = tileId in config.enabledTiles
                val idx = config.enabledTiles.indexOf(tileId)
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(tileLabels[tileId] ?: tileId, color = if (enabled) Color.White else Color.White.copy(alpha = 0.5f), modifier = Modifier.weight(1f))
                    if (enabled) {
                        IconButton(
                            onClick = {
                                if (idx > 0) {
                                    val next = config.enabledTiles.toMutableList()
                                    val item = next.removeAt(idx)
                                    next.add(idx - 1, item)
                                    onUpdateConfig(config.copy(enabledTiles = next))
                                }
                            },
                            enabled = idx > 0,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                        IconButton(
                            onClick = {
                                if (idx in 0 until config.enabledTiles.lastIndex) {
                                    val next = config.enabledTiles.toMutableList()
                                    val item = next.removeAt(idx)
                                    next.add(idx + 1, item)
                                    onUpdateConfig(config.copy(enabledTiles = next))
                                }
                            },
                            enabled = idx in 0 until config.enabledTiles.lastIndex,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = { on ->
                            val next = if (on) config.enabledTiles + tileId else config.enabledTiles.filterNot { it == tileId }
                            onUpdateConfig(config.copy(enabledTiles = next))
                        }
                    )
                }
            }
        }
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

internal fun formatCapsuleTimer(capsule: StuffLiveCapsule, nowMs: Long): String? {
    val base = capsule.chronometerBaseMs ?: return null
    val ms = if (!capsule.isRunning) {
        base.coerceAtLeast(0L)
    } else if (capsule.chronometerCountDown) {
        (base - nowMs).coerceAtLeast(0L)
    } else {
        (nowMs - base).coerceAtLeast(0L)
    }
    val totalSec = ms / 1000L
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0L) {
        String.format(Locale.UK, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.UK, "%d:%02d", mins, secs)
    }
}

internal fun capsuleIcon(key: String): ImageVector = when (key) {
    "music" -> Icons.Rounded.MusicNote
    "timer" -> Icons.Rounded.HourglassTop
    "stopwatch" -> Icons.Rounded.Timer
    "mic" -> Icons.Rounded.Mic
    "transfer" -> Icons.Rounded.SwapVert
    "hotspot" -> Icons.Rounded.WifiTethering
    "message" -> Icons.Rounded.ChatBubble
    else -> Icons.Rounded.Notifications
}

internal fun capsuleActionIcon(key: String): ImageVector = when (key) {
    "play" -> Icons.Rounded.PlayArrow
    "pause" -> Icons.Rounded.Pause
    "next" -> Icons.Rounded.SkipNext
    "prev" -> Icons.Rounded.SkipPrevious
    "stop" -> Icons.Rounded.Stop
    "reset" -> Icons.Rounded.Refresh
    "reply" -> Icons.Rounded.Reply
    "send" -> Icons.Rounded.Send
    "check" -> Icons.Rounded.Check
    else -> Icons.Rounded.PlayArrow
}
