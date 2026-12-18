package com.yilai.minios.ui.components

import android.app.Activity
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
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
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yilai.minios.data.QuickPanelConfig
import com.yilai.minios.data.QuickPanelSliderStyle
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffGlassVariant
import com.yilai.stuff.core.StuffHandoffs
import com.yilai.stuff.core.StuffLiquidGlassSurface
import com.yilai.stuff.core.StuffLiveCardsSnapshot
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private data class QuickTileSpec(
    val id: String,
    val label: String,
    val subtitle: String,
    val icon: ImageVector,
    val active: Boolean,
    val onClick: () -> Unit,
    val onLongClick: (() -> Unit)? = null
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QuickPanelOverlay(
    revealProgress: Float,
    config: QuickPanelConfig,
    liveCards: StuffLiveCardsSnapshot,
    onUpdateConfig: (QuickPanelConfig) -> Unit,
    onMusicPlayPause: () -> Unit,
    onMusicNext: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val visible = revealProgress > 0.005f
    BackHandler(enabled = revealProgress > 0.25f) { onDismiss() }

    if (!visible) return

    val context = LocalContext.current
    var isEditing by remember { mutableStateOf(false) }

        // Live clock & battery
        var timeLabel by remember { mutableStateOf("") }
        var dateLabel by remember { mutableStateOf("") }
        var batteryPct by remember { mutableIntStateOf(100) }
        var batteryCharging by remember { mutableStateOf(false) }

        // Live hardware states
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

        // Camera torch callback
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

        // Hotspot state + cross-process broadcast listener
        var hotspotOn by remember {
            val f = java.io.File(context.applicationContext.filesDir, "stuff_hotspot_state.txt")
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

        // Compass & bubble level sensor (active ONLY while panel is open & compass is enabled)
        var azimuthDeg by remember { mutableFloatStateOf(0f) }
        var pitchDeg by remember { mutableFloatStateOf(0f) }
        var rollDeg by remember { mutableFloatStateOf(0f) }

        DisposableEffect(config.showCompassLevel, isEditing) {
            if (!config.showCompassLevel || isEditing) {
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
                        val az = ((Math.toDegrees(orientation[0].toDouble()) + 360.0) % 360.0).toFloat()
                        val pitch = Math.toDegrees(orientation[1].toDouble()).toFloat()
                        val roll = Math.toDegrees(orientation[2].toDouble()).toFloat()
                        azimuthDeg = az
                        pitchDeg = pitch
                        rollDeg = roll
                    }
                    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
                }
                if (rotSensor != null) {
                    sm.registerListener(listener, rotSensor, SensorManager.SENSOR_DELAY_UI)
                }
                onDispose { sm?.unregisterListener(listener) }
            }
        }

        fun refreshSystemStates() {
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
        }

        LaunchedEffect(Unit) {
            while (true) {
                refreshSystemStates()
                delay(2_000L)
            }
        }

        fun setBrightness(fraction: Float) {
            val f = fraction.coerceIn(0f, 1f)
            brightnessFrac = f
            val act = context as? Activity
            act?.window?.attributes = act?.window?.attributes?.apply { screenBrightness = f }
            if (Settings.System.canWrite(context)) {
                runCatching {
                    Settings.System.putInt(
                        context.contentResolver,
                        Settings.System.SCREEN_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                    )
                    Settings.System.putInt(
                        context.contentResolver,
                        Settings.System.SCREEN_BRIGHTNESS,
                        (f * 255f).roundToInt().coerceIn(0, 255)
                    )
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
            "wifi" to QuickTileSpec(
                id = "wifi",
                label = "Wi-Fi",
                subtitle = if (wifiOn) "On" else "Off",
                icon = Icons.Rounded.Wifi,
                active = wifiOn,
                onClick = { openSettingsIntent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) },
                onLongClick = { openSettingsIntent(Settings.ACTION_WIFI_SETTINGS) }
            ),
            "mobile_data" to QuickTileSpec(
                id = "mobile_data",
                label = "Mobile Data",
                subtitle = if (mobileDataOn) "Active" else "Standby",
                icon = Icons.Rounded.SignalCellularAlt,
                active = mobileDataOn,
                onClick = { openSettingsIntent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) },
                onLongClick = { openSettingsIntent(Settings.ACTION_DATA_ROAMING_SETTINGS) }
            ),
            "bluetooth" to QuickTileSpec(
                id = "bluetooth",
                label = "Bluetooth",
                subtitle = if (btOn) "On" else "Off",
                icon = Icons.Rounded.Bluetooth,
                active = btOn,
                onClick = { openSettingsIntent(Settings.ACTION_BLUETOOTH_SETTINGS) },
                onLongClick = { openSettingsIntent(Settings.ACTION_BLUETOOTH_SETTINGS) }
            ),
            "hotspot" to QuickTileSpec(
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
                        if (!hotspotOn) {
                            androidx.core.content.ContextCompat.startForegroundService(context, intent)
                        } else {
                            context.startService(intent)
                        }
                        hotspotOn = !hotspotOn
                    }.onFailure {
                        Toast.makeText(context, "Unable to toggle Hotspot", Toast.LENGTH_SHORT).show()
                    }
                },
                onLongClick = {
                    onDismiss()
                    StuffHandoffs.openMiniApp(context, "hotspot")
                }
            ),
            "torch" to QuickTileSpec(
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
            "qr_scanner" to QuickTileSpec(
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
            "auto_rotate" to QuickTileSpec(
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
            "dnd" to QuickTileSpec(
                id = "dnd",
                label = "Do Not Disturb",
                subtitle = if (dndOn) "On" else "Off",
                icon = Icons.Rounded.DoNotDisturbOn,
                active = dndOn,
                onClick = {
                    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    if (nm != null && nm.isNotificationPolicyAccessGranted) {
                        val nextFilter = if (dndOn) {
                            NotificationManager.INTERRUPTION_FILTER_ALL
                        } else {
                            NotificationManager.INTERRUPTION_FILTER_PRIORITY
                        }
                        nm.setInterruptionFilter(nextFilter)
                        dndOn = !dndOn
                    } else {
                        openSettingsIntent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                    }
                }
            )
        )

        val activeTiles = config.enabledTiles.mapNotNull { allTileSpecs[it] }

        // Scrim + continuous 1:1 vertical drag to pull up/down
        val p = revealProgress.coerceIn(0f, 1f)
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.44f * p))
                .pointerInput(Unit) {
                    var lastDelta = 0f
                    detectVerticalDragGestures(
                        onDragStart = { lastDelta = 0f },
                        onVerticalDrag = { _, delta ->
                            lastDelta = delta
                            onDragDelta(delta)
                        },
                        onDragEnd = { onDragEnd(lastDelta) },
                        onDragCancel = { onDragEnd(0f) }
                    )
                }
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        translationY = -(1f - p) * size.height.coerceAtLeast(900f) * 0.55f
                        alpha = (p * 1.4f).coerceIn(0f, 1f)
                    }
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .verticalScroll(rememberScrollState(), enabled = revealProgress > 0.97f)
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header: Time, date, battery, customize, settings
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = timeLabel,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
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

                    var showProfileSheet by remember { mutableStateOf(false) }
                    val activeProfile = remember(revealProgress) {
                        com.yilai.stuff.core.profiles.StuffProfileRegistry.activeProfile(context)
                    }
                    StuffGlassIconButton(
                        icon = Icons.Rounded.Person,
                        contentDescription = activeProfile?.name?.let { "Profile: $it" } ?: "Profile",
                        onClick = { showProfileSheet = true },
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
                            StuffHandoffs.openMiniApp(context, "settings")
                        },
                        tint = Color.White,
                        variant = StuffGlassVariant.REGULAR
                    )
                    if (showProfileSheet) {
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { showProfileSheet = false },
                            title = { Text(activeProfile?.name ?: "Profile") },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (activeProfile?.hasPin == true) {
                                        androidx.compose.material3.TextButton(
                                            onClick = {
                                                showProfileSheet = false
                                                onDismiss()
                                                com.yilai.stuff.core.profiles.StuffSessionSupervisor.lockActiveSession(context)
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) { Text("Lock profile") }
                                    }
                                    androidx.compose.material3.TextButton(
                                        onClick = {
                                            showProfileSheet = false
                                            onDismiss()
                                            com.yilai.stuff.core.profiles.StuffSessionSupervisor.requestLogout(context)
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text("Switch profile") }
                                    androidx.compose.material3.TextButton(
                                        onClick = {
                                            showProfileSheet = false
                                            onDismiss()
                                            com.yilai.stuff.core.profiles.StuffSessionSupervisor.requestLogout(context)
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text("Log out") }
                                    androidx.compose.material3.TextButton(
                                        onClick = {
                                            showProfileSheet = false
                                            onDismiss()
                                            runCatching {
                                                val intent = android.content.Intent().apply {
                                                    component = android.content.ComponentName(context.packageName, "com.yilai.minios.StuffSettingsActivity")
                                                    putExtra("com.yilai.minios.EXTRA_INITIAL_SECTION", "PROFILES")
                                                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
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
                                androidx.compose.material3.TextButton(onClick = { showProfileSheet = false }) {
                                    Text("Close")
                                }
                            }
                        )
                    }
                }

                if (isEditing) {
                    QuickPanelCustomizer(
                        config = config,
                        tileLabels = allTileSpecs.mapValues { it.value.label },
                        onUpdateConfig = onUpdateConfig
                    )
                } else {
                    // Main layout: If vertical sliders are enabled, place them beside the first 4 tiles
                    val hasSliders = config.showBrightnessSlider || config.showVolumeSlider
                    if (hasSliders && config.sliderStyle == QuickPanelSliderStyle.VERTICAL) {
                        val topTiles = activeTiles.take(4)
                        val restTiles = activeTiles.drop(4)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Left: 2x2 tiles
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
                                            QuickPanelTile(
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

                            // Right: Vertical Liquid Glass Sliders (default!)
                            Row(
                                modifier = Modifier
                                    .weight(0.85f)
                                    .height(174.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (config.showBrightnessSlider) {
                                    VerticalGlassSlider(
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
                                    VerticalGlassSlider(
                                        value = volumeFrac,
                                        onValueChange = ::setVolume,
                                        icon = if (volumeFrac <= 0.01f) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                        label = "Vol",
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                    )
                                }
                            }
                        }

                        // Remaining tiles in 2-column rows
                        restTiles.chunked(2).forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                row.forEach { tile ->
                                    QuickPanelTile(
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
                        // Horizontal sliders mode (or sliders hidden)
                        activeTiles.chunked(2).forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                row.forEach { tile ->
                                    QuickPanelTile(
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
                            HorizontalGlassSlider(
                                value = brightnessFrac,
                                onValueChange = ::setBrightness,
                                icon = Icons.Rounded.BrightnessHigh,
                                label = "Brightness"
                            )
                        }
                        if (config.showVolumeSlider) {
                            HorizontalGlassSlider(
                                value = volumeFrac,
                                onValueChange = ::setVolume,
                                icon = if (volumeFrac <= 0.01f) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                label = "Volume"
                            )
                        }
                    }

                    // Live Compass & Bubble Level Liquid Glass widget
                    if (config.showCompassLevel) {
                        CompassLevelGlassCard(
                            azimuthDeg = azimuthDeg,
                            pitchDeg = pitchDeg,
                            rollDeg = rollDeg
                        )
                    }

                    // Now Playing Liquid Glass bar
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
                                IconButton(onClick = onMusicPlayPause) {
                                    Icon(
                                        imageVector = if (liveCards.musicPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = "Play or pause",
                                        tint = Color.White
                                    )
                                }
                                IconButton(onClick = onMusicNext) {
                                    Icon(
                                        imageVector = Icons.Rounded.SkipNext,
                                        contentDescription = "Next track",
                                        tint = Color.White
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom drag pill hint
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(top = 6.dp, bottom = 4.dp)
                        .width(42.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.45f))
                )
            }
        }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QuickPanelTile(
    spec: QuickTileSpec,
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
                            .background(
                                if (spec.active) accent else Color.White.copy(alpha = 0.14f)
                            ),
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
                            .background(
                                if (spec.active) accent else Color.White.copy(alpha = 0.14f)
                            ),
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
private fun VerticalGlassSlider(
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
                        val frac = 1f - (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                        onValueChange(frac)
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val frac = 1f - (change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                        onValueChange(frac)
                    }
                }
        ) {
            // Fill bar from bottom up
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
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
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
private fun HorizontalGlassSlider(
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
                        val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onValueChange(frac)
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val frac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onValueChange(frac)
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
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${(value * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.9f)
                )
            }
        }
    }
}

@Composable
private fun CompassLevelGlassCard(
    azimuthDeg: Float,
    pitchDeg: Float,
    rollDeg: Float
) {
    val isLevel = abs(pitchDeg) < 1.5f && abs(rollDeg) < 1.5f
    val cardinal = when (((azimuthDeg + 22.5f) % 360f).toInt() / 45) {
        0 -> "N"
        1 -> "NE"
        2 -> "E"
        3 -> "SE"
        4 -> "S"
        5 -> "SW"
        6 -> "W"
        else -> "NW"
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
            // Compass dial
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
                    Text(
                        text = "${azimuthDeg.roundToInt()}° $cardinal",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
                Text(
                    text = if (isLevel) "Level (0°)" else "Pitch ${pitchDeg.roundToInt()}° • Roll ${rollDeg.roundToInt()}°",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isLevel) Color(0xFF4ADE80) else Color.White.copy(alpha = 0.72f)
                )
            }

            // 2D Bubble level target
            Canvas(modifier = Modifier.size(48.dp)) {
                val r = size.minDimension / 2f - 2f
                val c = Offset(size.width / 2f, size.height / 2f)
                drawCircle(Color.White.copy(alpha = 0.25f), radius = r, center = c, style = Stroke(2f))
                drawCircle(accent.copy(alpha = 0.5f), radius = r * 0.32f, center = c, style = Stroke(2f))
                val nx = (rollDeg / 35f).coerceIn(-1f, 1f)
                val ny = (pitchDeg / 35f).coerceIn(-1f, 1f)
                val bubble = Offset(c.x + nx * (r - 7f), c.y + ny * (r - 7f))
                drawCircle(accent, radius = 6.5f, center = bubble)
            }
        }
    }
}

@Composable
private fun QuickPanelCustomizer(
    config: QuickPanelConfig,
    tileLabels: Map<String, String>,
    onUpdateConfig: (QuickPanelConfig) -> Unit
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
            Text(
                text = "Customize Quick Panel",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color.White
            )

            // Slider style toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Vertical sliders", color = Color.White, modifier = Modifier.weight(1f))
                Switch(
                    checked = config.sliderStyle == QuickPanelSliderStyle.VERTICAL,
                    onCheckedChange = { vertical ->
                        onUpdateConfig(
                            config.copy(
                                sliderStyle = if (vertical) QuickPanelSliderStyle.VERTICAL else QuickPanelSliderStyle.HORIZONTAL
                            )
                        )
                    }
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Brightness slider", color = Color.White, modifier = Modifier.weight(1f))
                Switch(
                    checked = config.showBrightnessSlider,
                    onCheckedChange = { onUpdateConfig(config.copy(showBrightnessSlider = it)) }
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Volume slider", color = Color.White, modifier = Modifier.weight(1f))
                Switch(
                    checked = config.showVolumeSlider,
                    onCheckedChange = { onUpdateConfig(config.copy(showVolumeSlider = it)) }
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Compass & bubble level", color = Color.White, modifier = Modifier.weight(1f))
                Switch(
                    checked = config.showCompassLevel,
                    onCheckedChange = { onUpdateConfig(config.copy(showCompassLevel = it)) }
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Now Playing bar", color = Color.White, modifier = Modifier.weight(1f))
                Switch(
                    checked = config.showNowPlaying,
                    onCheckedChange = { onUpdateConfig(config.copy(showNowPlaying = it)) }
                )
            }

            Text(
                text = "Tiles & Order",
                style = MaterialTheme.typography.labelLarge,
                color = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.padding(top = 4.dp)
            )

            val orderedAll = config.enabledTiles + QuickPanelConfig.ALL_TILES.filter { it !in config.enabledTiles }
            orderedAll.forEach { tileId ->
                val enabled = tileId in config.enabledTiles
                val idx = config.enabledTiles.indexOf(tileId)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tileLabels[tileId] ?: tileId,
                        color = if (enabled) Color.White else Color.White.copy(alpha = 0.5f),
                        modifier = Modifier.weight(1f)
                    )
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
                            val next = if (on) {
                                config.enabledTiles + tileId
                            } else {
                                config.enabledTiles.filterNot { it == tileId }
                            }
                            onUpdateConfig(config.copy(enabledTiles = next))
                        }
                    )
                }
            }
        }
    }
}
