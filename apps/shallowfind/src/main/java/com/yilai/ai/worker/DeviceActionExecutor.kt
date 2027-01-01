package com.yilai.ai.worker

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.ImageReader
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.session.PlaybackState
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.provider.Telephony
import android.speech.tts.TextToSpeech
import android.telecom.TelecomManager
import android.telephony.SmsManager
import android.telephony.TelephonyManager
import android.util.Base64
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import com.yilai.ai.worker.chat.ChatJobs
import com.yilai.ai.worker.chat.ChatRequest
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Executes deep background actions requested remotely or locally:
 * - power_saving: on/off/toggle/status
 * - battery: battery percentage, charging state, temp, health
 * - ring: loud alarm sound on STREAM_ALARM (on/duration/off/stop)
 * - flashlight / torch: on/off/toggle/status + timed duration ("on for 10s") + patterns ("on 1s, off 0.2s, repeat 10", "sos", "strobe")
 * - vibrate: buzz on demand (duration, patterns like "on 1s, off 0.2s, repeat 5", "sos", "pulse", "stop")
 * - screen_on: wake sleeping phone (duration or "off" to lock)
 * - brightness: 0-100%, up, down, max, min, auto, manual, status (needs WRITE_SETTINGS)
 * - media: play, pause, toggle, next, prev, stop, status (with now-playing track info)
 * - wifi / bluetooth / airplane / hotspot: on/off/toggle/status (+ timed hold)
 * - dnd: on/priority, total, alarms, off, toggle, status (+ timed hold)
 * - notifications: read active/recent notifications, filter by app/keyword, or clear/dismiss
 * - notify: trigger outgoing notification or repeating notification schedule via ShallowFind
 * - lock / reboot: lock screen immediately via DeviceAdmin or wake/reboot
 * - apps_list / open_app: list installed apps or launch any app by name or package ID
 * - call_answer / call_reject: answer or reject/end phone call via TelecomManager
 * - volume: audio volume levels & ringer mode (0-100%, up, down, mute, unmute, vibrate, normal)
 * - location: real-time active Fused/GPS fix + reverse geocoded street/suburb/city
 * - tts: speaks text out loud through device speaker (or "stop" to silence)
 * - stats: RAM, storage, uptime, network status
 */
object DeviceActionExecutor {

    private val bgScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private var activeRingtone: Ringtone? = null
    private var ringAutoStopJob: Job? = null
    private var torchPatternJob: Job? = null
    private var vibrateStopJob: Job? = null
    private var dndTimerJob: Job? = null
    private var toneJob: Job? = null
    private var activeToneTrack: AudioTrack? = null
    private var screenWakeLock: PowerManager.WakeLock? = null
    private var screenWakeJob: Job? = null

    private var ttsInstance: TextToSpeech? = null
    private val ttsReady = AtomicBoolean(false)

    @Volatile
    private var isTorchCurrentlyOn: Boolean = false
    private var torchCallbackRegistered = AtomicBoolean(false)

    val SUPPORTED_CAPABILITIES = listOf(
        "ping",
        "permissions",
        "power_saving",
        "battery",
        "stats",
        "network",
        "sensors",
        "ring",
        "tone",
        "flashlight",
        "vibrate",
        "stop_all",
        "screen_on",
        "brightness",
        "screen_timeout",
        "auto_rotate",
        "media",
        "wifi",
        "bluetooth",
        "airplane",
        "hotspot",
        "dnd",
        "volume",
        "notifications",
        "notification_reply",
        "notification_action",
        "notify",
        "clipboard_set",
        "clipboard_get",
        "screenshot",
        "photo",
        "ui_tree",
        "ui_tap",
        "ui_type",
        "ui_scroll",
        "ui_action",
        "lock",
        "reboot",
        "apps_list",
        "open_app",
        "call_answer",
        "call_reject",
        "dial",
        "call_place",
        "sms_send",
        "timer",
        "alarm",
        "maps",
        "web_search",
        "calendar_add",
        "photos",
        "files",
        "location",
        "sms",
        "calls",
        "contacts",
        "calendar",
        "tts",
    )

    fun init(context: Context) {
        val appCtx = context.applicationContext
        if (ttsInstance == null) {
            ttsInstance = TextToSpeech(appCtx) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    ttsInstance?.language = Locale.getDefault()
                    ttsReady.set(true)
                }
            }
        }
        if (torchCallbackRegistered.compareAndSet(false, true)) {
            runCatching {
                val cm = appCtx.getSystemService(CameraManager::class.java)
                cm?.registerTorchCallback(object : CameraManager.TorchCallback() {
                    override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                        isTorchCurrentlyOn = enabled
                    }
                }, Handler(Looper.getMainLooper()))
            }
        }
    }

    suspend fun execute(context: Context, action: String, argument: String): String = withContext(Dispatchers.IO) {
        init(context)
        val act = action.trim().lowercase()
        val arg = argument.trim()
        when (act) {
            "ping", "status_ping" -> pingDevice(context)
            "permissions", "perms", "permission_status" -> formatPermissionsReport(context)
            "power_saving", "power_saver", "battery_saver" -> togglePowerSaving(context, arg)
            "battery", "battery_status" -> getBatteryTelemetry(context)
            "stats", "system_stats", "status" -> getSystemStats(context)
            "network", "wifi_info", "net" -> getNetworkDetails(context)
            "sensors", "sensor" -> readSensors(context, arg)
            "ring", "find_phone", "alarm_sound" -> ringDevice(context, arg)
            "tone", "beep", "melody", "sound_tone" -> controlTone(arg)
            "flashlight", "torch" -> controlFlashlight(context, arg)
            "vibrate", "buzz", "haptic" -> controlVibrate(context, arg)
            "stop_all", "silence_all", "halt" -> stopAllAlerts(context)
            "screen_on", "wake", "wake_screen", "screen" -> controlScreenOn(context, arg)
            "brightness", "screen_brightness" -> controlBrightness(context, arg)
            "screen_timeout", "display_timeout" -> controlScreenTimeout(context, arg)
            "auto_rotate", "rotation", "rotate" -> controlAutoRotate(context, arg)
            "media", "music", "playback" -> controlMedia(context, arg)
            "wifi", "wi-fi" -> controlWifi(context, arg)
            "bluetooth", "bt" -> controlBluetooth(context, arg)
            "airplane", "airplane_mode", "flight_mode" -> controlAirplane(context, arg)
            "hotspot", "tethering", "wifi_ap" -> controlHotspot(context, arg)
            "dnd", "do_not_disturb" -> controlDnd(context, arg)
            "notifications", "notification_read", "notifs" -> WorkerNotificationListenerService.readNotifications(context, arg)
            "notification_reply", "reply_notification", "notif_reply" -> WorkerNotificationListenerService.replyNotification(context, arg)
            "notification_action", "notif_action" -> WorkerNotificationListenerService.triggerNotificationAction(context, arg)
            "notify", "notification_send", "post_notification" -> triggerShallowFindNotification(context, arg)
            "clipboard_set", "clipboard_copy", "copy" -> ClipboardTrampolineActivity.runClipboardOp(context, "set", arg)
            "clipboard_get", "clipboard", "paste" -> ClipboardTrampolineActivity.runClipboardOp(context, "get")
            "screenshot", "screen_capture" -> takeAccessibilityScreenshot(context)
            "photo", "camera", "snap" -> capturePhoto(context, arg)
            "ui_tree", "screen_read", "screen_text", "inspect_ui" -> WorkerAccessibilityService.instance?.getUiTree() ?: accessibilityMissingMsg()
            "ui_tap", "tap", "click" -> WorkerAccessibilityService.instance?.tap(arg) ?: accessibilityMissingMsg()
            "ui_type", "type", "input_text" -> WorkerAccessibilityService.instance?.typeText(arg) ?: accessibilityMissingMsg()
            "ui_scroll", "scroll", "swipe" -> WorkerAccessibilityService.instance?.scroll(arg) ?: accessibilityMissingMsg()
            "ui_action", "global_action" -> WorkerAccessibilityService.instance?.performGlobal(arg) ?: accessibilityMissingMsg()
            "lock", "lock_screen" -> controlLock(context, arg)
            "reboot", "restart" -> rebootDevice(context, arg)
            "apps_list", "apps", "installed_apps", "packages" -> listInstalledApps(context, arg)
            "open_app", "launch", "app_open" -> launchApp(context, arg)
            "call_answer", "answer_call" -> controlPhoneCall(context, "answer")
            "call_reject", "reject_call", "end_call", "hangup" -> controlPhoneCall(context, "reject")
            "dial" -> placeOrDialCall(context, arg, directCall = false)
            "call_place", "call_number", "make_call" -> placeOrDialCall(context, arg, directCall = true)
            "call", "phone_call" -> controlPhoneCall(context, arg)
            "volume", "sound", "audio" -> controlVolume(context, arg)
            "location", "gps", "where" -> getLocation(context)
            "sms", "messages", "texts", "inbox" -> readSms(context, arg)
            "sms_send", "send_sms", "text_send" -> sendSmsMessage(context, arg)
            "calls", "call_log", "recent_calls" -> readCallLog(context, arg)
            "contacts", "contact" -> readContacts(context, arg)
            "calendar", "events", "schedule" -> readCalendar(context, arg)
            "calendar_add", "add_event" -> addCalendarEvent(context, arg)
            "timer", "countdown" -> setDeviceTimer(context, arg)
            "alarm", "set_alarm" -> setDeviceAlarm(context, arg)
            "maps", "navigate", "directions" -> openMapsNavigation(context, arg)
            "web_search", "search", "browse" -> openWebSearch(context, arg)
            "photos", "gallery", "images" -> queryPhotos(context, arg)
            "files", "downloads" -> queryDownloads(context, arg)
            "tts", "speak", "say" -> speakText(context, arg)
            "api_relay" -> executeApiRelay(context, arg)
            else -> "Unknown action '$action'. Available: ${SUPPORTED_CAPABILITIES.joinToString(", ")}"
        }
    }

    // --------------------------------------------------------------------------------------------
    // Duration & Pattern Parsing Helpers
    // --------------------------------------------------------------------------------------------

    /**
     * Parses a duration string like "500ms", "1.5s", "10s", "2m", "1h", or plain number (seconds if <= 300 else ms).
     */
    fun parseDurationMs(raw: String, defaultUnitSeconds: Boolean = true): Long? {
        val s = raw.trim().lowercase()
        if (s.isEmpty()) return null
        val regex = Regex("""(\d+(?:\.\d+)?)\s*(ms|milliseconds?|s|sec|seconds?|m|min|minutes?|h|hr|hours?)?""")
        val m = regex.find(s) ?: return null
        val num = m.groupValues[1].toDoubleOrNull() ?: return null
        val unit = m.groupValues[2]
        return when {
            unit.startsWith("ms") -> num.toLong()
            unit.startsWith("h") -> (num * 3_600_000).toLong()
            unit.startsWith("m") && !unit.startsWith("ms") -> (num * 60_000).toLong()
            unit.startsWith("s") -> (num * 1_000).toLong()
            defaultUnitSeconds -> if (num <= 300.0) (num * 1_000).toLong() else num.toLong()
            else -> if (num <= 30.0) (num * 1_000).toLong() else num.toLong()
        }
    }

    /**
     * Extracts an optional trailing "for <duration>" clause from an argument, e.g. "on for 10s" -> ("on", 10_000L).
     */
    private fun extractForDuration(arg: String): Pair<String, Long?> {
        val forRegex = Regex("""\bfor\s+(\d+(?:\.\d+)?\s*(?:ms|s|sec|seconds?|m|min|minutes?|h|hours?)?)\b""", RegexOption.IGNORE_CASE)
        val m = forRegex.find(arg) ?: return arg.trim() to null
        val durMs = parseDurationMs(m.groupValues[1], defaultUnitSeconds = true)
        val cleaned = arg.removeRange(m.range).trim().trimEnd(',', ';')
        return cleaned to durMs
    }

    data class PulsePattern(
        val stepsMs: List<Long>, // alternating [onMs, offMs, onMs, offMs...]
        val repeatCount: Int,
        val maxDurationMs: Long,
    )

    /**
     * Parses a human pattern description such as:
     * - "on 1s, off 0.2s, repeat 5"
     * - "on 500ms off 200ms for 10s"
     * - "sos", "strobe", "pulse", "double", "heartbeat", "rapid", "blink"
     */
    internal fun parsePulsePattern(arg: String): PulsePattern? {
        val lower = arg.lowercase().trim()
        val (_, explicitForMs) = extractForDuration(lower)
        val repeatMatch = Regex("""\b(?:repeat|x|times)\s*(\d+)\b""").find(lower)
        val explicitRepeats = repeatMatch?.groupValues?.get(1)?.toIntOrNull()

        // Named presets
        when {
            lower.startsWith("sos") -> {
                // Morse S (3x 200ms) O (3x 600ms) S (3x 200ms)
                val steps = listOf(
                    200L, 200L, 200L, 200L, 200L, 400L,
                    600L, 200L, 600L, 200L, 600L, 400L,
                    200L, 200L, 200L, 200L, 200L, 800L
                )
                return PulsePattern(steps, explicitRepeats ?: 1, explicitForMs ?: 30_000L)
            }
            lower.startsWith("strobe") || lower.startsWith("rapid") -> {
                val dur = explicitForMs ?: parseDurationMs(lower.removePrefix("strobe").removePrefix("rapid")) ?: 5_000L
                val reps = explicitRepeats ?: (dur / 250L).toInt().coerceIn(4, 120)
                return PulsePattern(listOf(120L, 120L), reps, dur.coerceAtMost(60_000L))
            }
            lower.startsWith("double") -> {
                return PulsePattern(listOf(200L, 150L, 250L, 400L), explicitRepeats ?: 1, explicitForMs ?: 10_000L)
            }
            lower.startsWith("heartbeat") -> {
                return PulsePattern(listOf(150L, 120L, 220L, 650L), explicitRepeats ?: 4, explicitForMs ?: 15_000L)
            }
            lower.startsWith("pulse") || lower.startsWith("blink") -> {
                val reps = explicitRepeats ?: 5
                return PulsePattern(listOf(500L, 500L), reps, explicitForMs ?: (reps * 1_000L))
            }
        }

        // Sequential "seq:1000,200,500,300" (alternating on, off durations)
        if (lower.startsWith("seq:")) {
            val rawSeq = lower.removePrefix("seq:").substringBefore("repeat").substringBefore("for")
            val tokens = rawSeq.split(Regex("[,;\\s]+")).mapNotNull { tok ->
                val clean = tok.trim()
                if (clean.isEmpty()) null else parseDurationMs(clean, defaultUnitSeconds = false)?.coerceIn(40L, 30_000L)
            }
            if (tokens.isNotEmpty()) {
                val steps = tokens.toMutableList()
                if (steps.size % 2 == 1) steps.add(200L)
                val reps = explicitRepeats ?: 1
                val maxDur = (explicitForMs ?: (steps.sum() * reps)).coerceIn(200L, 120_000L)
                return PulsePattern(steps, reps, maxDur)
            }
        }

        // Custom "on <dur>, off <dur>" pattern
        val onMatch = Regex("""\bon\s+(\d+(?:\.\d+)?\s*(?:ms|s|sec|seconds?|m)?)""").findAll(lower).toList()
        val offMatch = Regex("""\boff\s+(\d+(?:\.\d+)?\s*(?:ms|s|sec|seconds?|m)?)""").findAll(lower).toList()
        if (onMatch.isNotEmpty() && offMatch.isNotEmpty()) {
            val steps = mutableListOf<Long>()
            val count = maxOf(onMatch.size, offMatch.size)
            for (i in 0 until count) {
                val onDur = onMatch.getOrNull(i)?.groupValues?.get(1)?.let { parseDurationMs(it) } ?: 500L
                val offDur = offMatch.getOrNull(i)?.groupValues?.get(1)?.let { parseDurationMs(it) } ?: 300L
                steps.add(onDur.coerceIn(50L, 30_000L))
                steps.add(offDur.coerceIn(50L, 30_000L))
            }
            val cycleMs = steps.sum().coerceAtLeast(100L)
            val maxDur = (explicitForMs ?: ((explicitRepeats ?: 5) * cycleMs)).coerceIn(200L, 120_000L)
            val reps = explicitRepeats ?: (maxDur / cycleMs).toInt().coerceIn(1, 200)
            return PulsePattern(steps, reps, maxDur)
        }
        return null
    }

    // --------------------------------------------------------------------------------------------
    // 1. Power Saving (Bidirectional: on, off, toggle, status)
    // --------------------------------------------------------------------------------------------

    private fun togglePowerSaving(context: Context, arg: String): String {
        val pm = context.getSystemService(PowerManager::class.java)
        val isCurrentlySaving = pm?.isPowerSaveMode == true
        val lower = arg.lowercase().trim()
        val desired: Boolean? = when {
            lower in setOf("on", "true", "enable", "enabled", "1") -> true
            lower in setOf("off", "false", "disable", "disabled", "0") -> false
            lower in setOf("status", "check") -> null
            lower in setOf("toggle", "switch", "") -> !isCurrentlySaving
            else -> !isCurrentlySaving
        }

        if (desired == null) {
            return "Power saving is currently ${if (isCurrentlySaving) "ON" else "OFF"}."
        }

        if (desired == isCurrentlySaving) {
            return "Power saving is already ${if (desired) "ON" else "OFF"}."
        }

        return try {
            val value = if (desired) 1 else 0
            val success = Settings.Global.putInt(context.contentResolver, "low_power", value)
            if (success) {
                "Power saving turned ${if (desired) "ON" else "OFF"}."
            } else {
                "Could not change power saving mode."
            }
        } catch (_: SecurityException) {
            val intent = Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
            "Opened Battery Saver settings on the device (grant WRITE_SECURE_SETTINGS for silent background toggle)."
        } catch (t: Throwable) {
            "Power saving toggle error: ${t.message ?: t.javaClass.simpleName}"
        }
    }

    // --------------------------------------------------------------------------------------------
    // 2. Battery Telemetry
    // --------------------------------------------------------------------------------------------

    private fun getBatteryTelemetry(context: Context): String {
        val ifilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val batteryStatus = context.registerReceiver(null, ifilter) ?: return "Battery status unavailable."

        val level = batteryStatus.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = batteryStatus.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val pct = if (scale > 0) (level * 100 / scale) else level

        val status = batteryStatus.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val chargePlug = batteryStatus.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)
        val plugType = when (chargePlug) {
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_AC -> "AC adapter"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> if (isCharging) "Charging" else "Unplugged"
        }

        val temp = batteryStatus.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0
        val pm = context.getSystemService(PowerManager::class.java)
        val powerSave = if (pm?.isPowerSaveMode == true) "ON" else "OFF"

        return "Battery: $pct% | State: ${if (isCharging) "Charging ($plugType)" else "Discharging"} | Temp: ${temp}°C | Power Saving: $powerSave"
    }

    // --------------------------------------------------------------------------------------------
    // 3. Ring Device (Bidirectional: on/duration, off/stop)
    // --------------------------------------------------------------------------------------------

    private fun ringDevice(context: Context, arg: String): String {
        val lower = arg.lowercase().trim()
        if (lower in setOf("stop", "off", "false", "0", "cancel", "silence", "quiet")) {
            ringAutoStopJob?.cancel()
            ringAutoStopJob = null
            activeRingtone?.stop()
            activeRingtone = null
            return "Stopped ringing."
        }

        val durMs = parseDurationMs(lower, defaultUnitSeconds = true)?.coerceIn(2_000L, 120_000L) ?: 30_000L
        val seconds = (durMs / 1000L).toInt()

        return try {
            val audioManager = context.getSystemService(AudioManager::class.java)
            audioManager?.let { am ->
                val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
                am.setStreamVolume(AudioManager.STREAM_ALARM, maxVol, 0)
            }

            var alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            if (alarmUri == null) {
                alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            }

            ringAutoStopJob?.cancel()
            activeRingtone?.stop()
            val ringtone = RingtoneManager.getRingtone(context, alarmUri)?.apply {
                audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            }

            if (ringtone != null) {
                activeRingtone = ringtone
                ringtone.play()

                ringAutoStopJob = bgScope.launch {
                    delay(durMs)
                    if (activeRingtone === ringtone) {
                        ringtone.stop()
                        activeRingtone = null
                    }
                }
                "Ringing device at max volume for $seconds seconds (use action='ring' with 'stop' or 'off' to silence)."
            } else {
                "Could not load alarm sound."
            }
        } catch (t: Throwable) {
            "Ring error: ${t.message ?: t.javaClass.simpleName}"
        }
    }

    // --------------------------------------------------------------------------------------------
    // 4. Flashlight / Torch (Bidirectional: on, off, toggle, status + timed hold + patterns)
    // --------------------------------------------------------------------------------------------

    private fun controlFlashlight(context: Context, arg: String): String {
        val cm = context.getSystemService(CameraManager::class.java) ?: return "Camera service unavailable."
        val cameraId = runCatching {
            cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull() ?: return "This device has no camera flash."

        val lower = arg.lowercase().trim()
        if (lower == "status" || lower == "check") {
            val runningPattern = torchPatternJob?.isActive == true
            return "Flashlight is currently ${if (isTorchCurrentlyOn) "ON" else "OFF"}${if (runningPattern) " (running pattern)" else ""}."
        }

        // Cancel any previous pattern/timer job before applying new command
        torchPatternJob?.cancel()
        torchPatternJob = null

        if (lower in setOf("off", "0", "false", "disable", "disabled", "stop", "cancel")) {
            return runCatching {
                cm.setTorchMode(cameraId, false)
                isTorchCurrentlyOn = false
                "Flashlight turned OFF."
            }.getOrElse { "Flashlight error: ${it.message}" }
        }

        // Check if pattern requested ("on 1s, off 0.2s, repeat 10", "sos", "strobe", "pulse", "blink")
        val pattern = parsePulsePattern(lower)
        if (pattern != null) {
            torchPatternJob = bgScope.launch {
                val startTime = SystemClock.elapsedRealtime()
                try {
                    for (rep in 0 until pattern.repeatCount) {
                        var idx = 0
                        while (idx < pattern.stepsMs.size && isActive) {
                            if (SystemClock.elapsedRealtime() - startTime >= pattern.maxDurationMs) break
                            val onMs = pattern.stepsMs[idx]
                            val offMs = pattern.stepsMs.getOrElse(idx + 1) { 200L }
                            runCatching {
                                cm.setTorchMode(cameraId, true)
                                isTorchCurrentlyOn = true
                            }
                            delay(onMs)
                            runCatching {
                                cm.setTorchMode(cameraId, false)
                                isTorchCurrentlyOn = false
                            }
                            delay(offMs)
                            idx += 2
                        }
                        if (SystemClock.elapsedRealtime() - startTime >= pattern.maxDurationMs) break
                    }
                } finally {
                    runCatching {
                        cm.setTorchMode(cameraId, false)
                        isTorchCurrentlyOn = false
                    }
                }
            }
            return "Flashlight pattern started (${pattern.repeatCount} cycle(s), max ${pattern.maxDurationMs / 1000.0}s). Send 'off' or 'stop' to cancel."
        }

        // Check for timed hold ("on for 10s", "10s", "for 5s")
        val (baseCmd, holdMs) = extractForDuration(lower)
        val inlineDurMs = holdMs ?: if (baseCmd !in setOf("on", "1", "true", "enable", "toggle", "switch", "")) {
            parseDurationMs(baseCmd, defaultUnitSeconds = true)
        } else null

        val targetEnable = when (baseCmd) {
            "toggle", "switch" -> !isTorchCurrentlyOn
            "off", "0", "false", "disable" -> false
            else -> true
        }

        val strengthMatch = Regex("""(?:strength|level)\s*[:=]?\s*(\d+)""").find(lower)
        val requestedStrength = strengthMatch?.groupValues?.get(1)?.toIntOrNull()

        return try {
            if (targetEnable && requestedStrength != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val chars = cm.getCameraCharacteristics(cameraId)
                val maxLevel = chars.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1
                if (maxLevel > 1) {
                    val level = requestedStrength.coerceIn(1, maxLevel)
                    cm.turnOnTorchWithStrengthLevel(cameraId, level)
                    isTorchCurrentlyOn = true
                    return "Flashlight turned ON at strength $level/$maxLevel."
                }
            }
            cm.setTorchMode(cameraId, targetEnable)
            isTorchCurrentlyOn = targetEnable
            if (targetEnable && inlineDurMs != null && inlineDurMs > 0L) {
                val clampedMs = inlineDurMs.coerceIn(200L, 300_000L)
                torchPatternJob = bgScope.launch {
                    delay(clampedMs)
                    runCatching {
                        cm.setTorchMode(cameraId, false)
                        isTorchCurrentlyOn = false
                    }
                }
                "Flashlight turned ON for ${clampedMs / 1000.0}s (will turn OFF automatically)."
            } else {
                "Flashlight turned ${if (targetEnable) "ON" else "OFF"}."
            }
        } catch (t: Throwable) {
            "Flashlight error: ${t.message ?: t.javaClass.simpleName}"
        }
    }

    // --------------------------------------------------------------------------------------------
    // 5. Vibrate (Bidirectional: on/duration/pattern, off/stop)
    // --------------------------------------------------------------------------------------------

    private fun getVibrator(context: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
    }

    private fun vibrateWithAlarmAttributes(vibrator: Vibrator, effect: VibrationEffect) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val attrs = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM)
            vibrator.vibrate(effect, attrs)
        } else {
            @Suppress("DEPRECATION")
            val audioAttrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, audioAttrs)
        }
    }

    private fun controlVibrate(context: Context, arg: String): String {
        val vibrator = getVibrator(context) ?: return "Vibrator service unavailable."
        if (!vibrator.hasVibrator()) return "This device does not have a vibration motor."

        val lower = arg.lowercase().trim()
        if (lower in setOf("off", "stop", "cancel", "false", "0", "disable")) {
            vibrateStopJob?.cancel()
            vibrateStopJob = null
            vibrator.cancel()
            return "Vibration stopped."
        }

        vibrateStopJob?.cancel()
        vibrateStopJob = null

        // Check for pattern ("on 1s, off 0.2s, repeat 5", "sos", "pulse", "double", "heartbeat", "rapid")
        val pattern = parsePulsePattern(lower)
        if (pattern != null) {
            return try {
                val timings = mutableListOf(0L) // initial delay = 0ms
                val amplitudes = mutableListOf(0)
                for (rep in 0 until pattern.repeatCount) {
                    var i = 0
                    while (i < pattern.stepsMs.size) {
                        val onMs = pattern.stepsMs[i]
                        val offMs = pattern.stepsMs.getOrElse(i + 1) { 150L }
                        timings.add(onMs)
                        amplitudes.add(255)
                        timings.add(offMs)
                        amplitudes.add(0)
                        i += 2
                    }
                }
                val effect = VibrationEffect.createWaveform(timings.toLongArray(), amplitudes.toIntArray(), -1)
                vibrateWithAlarmAttributes(vibrator, effect)
                val totalMs = minOf(timings.sum(), pattern.maxDurationMs)
                vibrateStopJob = bgScope.launch {
                    delay(totalMs)
                    vibrator.cancel()
                }
                "Vibrating pattern (${pattern.repeatCount} cycle(s), ~${(totalMs / 100.0).roundToInt() / 10.0}s). Send 'stop' to cancel."
            } catch (t: Throwable) {
                "Vibrate pattern error: ${t.message ?: t.javaClass.simpleName}"
            }
        }

        // Single buzz with custom or default duration (default 500ms)
        val (_, explicitForMs) = extractForDuration(lower)
        val durationMs = (explicitForMs ?: parseDurationMs(lower, defaultUnitSeconds = false) ?: 500L)
            .coerceIn(50L, 30_000L)

        return try {
            val effect = VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
            vibrateWithAlarmAttributes(vibrator, effect)
            if (durationMs >= 1000L) {
                "Vibrating for ${durationMs / 1000.0}s."
            } else {
                "Vibrated for ${durationMs}ms."
            }
        } catch (t: Throwable) {
            "Vibrate error: ${t.message ?: t.javaClass.simpleName}"
        }
    }

    // --------------------------------------------------------------------------------------------
    // 6. Screen On / Wake & Lock (Bidirectional: wake/on with duration vs off/lock)
    // --------------------------------------------------------------------------------------------

    @Suppress("DEPRECATION")
    private fun controlScreenOn(context: Context, arg: String): String {
        val pm = context.getSystemService(PowerManager::class.java) ?: return "PowerManager unavailable."
        val km = context.getSystemService(KeyguardManager::class.java)
        val lower = arg.lowercase().trim()

        if (lower in setOf("status", "check")) {
            val isOn = pm.isInteractive
            val isLocked = km?.isKeyguardLocked == true
            return "Screen is ${if (isOn) "ON (awake)" else "OFF (sleeping)"} | Keyguard: ${if (isLocked) "Locked" else "Unlocked"}."
        }

        if (lower in setOf("off", "false", "0", "sleep", "lock", "disable")) {
            screenWakeJob?.cancel()
            screenWakeJob = null
            runCatching {
                if (screenWakeLock?.isHeld == true) screenWakeLock?.release()
            }
            screenWakeLock = null
            return controlLock(context, "lock")
        }

        val (_, explicitForMs) = extractForDuration(lower)
        val holdMs = (explicitForMs ?: parseDurationMs(lower, defaultUnitSeconds = true) ?: 10_000L)
            .coerceIn(1_000L, 300_000L)

        return try {
            screenWakeJob?.cancel()
            runCatching {
                if (screenWakeLock?.isHeld == true) screenWakeLock?.release()
            }
            val wl = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                    PowerManager.ACQUIRE_CAUSES_WAKEUP or
                    PowerManager.ON_AFTER_RELEASE,
                "com.yilai.ai.worker:ScreenWakeLock"
            )
            wl.acquire(holdMs)
            screenWakeLock = wl
            screenWakeJob = bgScope.launch {
                delay(holdMs)
                runCatching {
                    if (wl.isHeld) wl.release()
                }
            }
            "Screen woken up and held bright for ${holdMs / 1000}s."
        } catch (t: Throwable) {
            "Screen wake error: ${t.message ?: t.javaClass.simpleName}"
        }
    }

    // --------------------------------------------------------------------------------------------
    // 7. Lock & Reboot (Bidirectional: lock vs wake/screen_on)
    // --------------------------------------------------------------------------------------------

    private fun controlLock(context: Context, arg: String): String {
        val lower = arg.lowercase().trim()
        if (lower in setOf("off", "false", "0", "wake", "unlock", "screen_on")) {
            return controlScreenOn(context, "10s")
        }
        val pm = context.getSystemService(PowerManager::class.java)
        val km = context.getSystemService(KeyguardManager::class.java)
        if (lower in setOf("status", "check")) {
            return "Screen is ${if (pm?.isInteractive == true) "ON" else "OFF"} | Device is ${if (km?.isKeyguardLocked == true) "LOCKED" else "UNLOCKED"}."
        }

        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        val admin = WorkerDeviceAdminReceiver.componentName(context)
        if (dpm != null && dpm.isAdminActive(admin)) {
            return try {
                dpm.lockNow()
                "Screen locked immediately."
            } catch (t: Throwable) {
                "Lock failed: ${t.message}"
            }
        }

        val acc = WorkerAccessibilityService.instance
        if (acc != null) {
            return acc.performGlobal("lock_screen")
        }

        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin)
            putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Allows ShallowFind to lock your screen on demand.")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
        return "Neither Accessibility Service nor Device Admin is enabled yet. Enable Accessibility (preserves fingerprint unlock) or Device Admin in ShallowFind."
    }

    private fun rebootDevice(context: Context, arg: String): String {
        val lower = arg.lowercase().trim()
        if (lower in setOf("cancel", "off", "stop", "false")) {
            return "Reboot cancelled."
        }
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        val admin = WorkerDeviceAdminReceiver.componentName(context)
        // 1. Try DevicePolicyManager.reboot (works if Device Owner)
        if (dpm != null && dpm.isDeviceOwnerApp(context.packageName)) {
            val ok = runCatching { dpm.reboot(admin); true }.getOrDefault(false)
            if (ok) return "Rebooting device now..."
        }
        // 2. Try PowerManager.reboot (works if system/REBOOT permission granted)
        val pm = context.getSystemService(PowerManager::class.java)
        val pmOk = pm != null &&
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.REBOOT) == PackageManager.PERMISSION_GRANTED &&
            rebootWithPowerManager(pm)
        if (pmOk) return "Rebooting device now..."

        // 3. Try root su shell
        val rootOk = runCatching {
            val proc = Runtime.getRuntime().exec(arrayOf("su", "-c", "svc power reboot"))
            proc.waitFor() == 0
        }.getOrDefault(false)
        if (rootOk) return "Rebooting device via root..."

        return "Cannot reboot silently: Android restricts rebooting to Device Owner or rooted apps. Use action='lock' to lock the screen instead."
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun rebootWithPowerManager(pm: PowerManager): Boolean =
        runCatching { pm.reboot(null); true }.getOrDefault(false)

    // --------------------------------------------------------------------------------------------
    // 8. Brightness (Bidirectional: 0-100%, up, down, max, min, auto, manual, status)
    // --------------------------------------------------------------------------------------------

    private fun controlBrightness(context: Context, arg: String): String {
        val resolver = context.contentResolver
        val curRaw = runCatching {
            Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        }.getOrDefault(128).coerceIn(0, 255)
        val curPct = ((curRaw * 100.0) / 255.0).roundToInt().coerceIn(0, 100)
        val curMode = runCatching {
            Settings.System.getInt(
                resolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
        }.getOrDefault(Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        val modeLabel = if (curMode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) "Auto (Adaptive)" else "Manual"

        val lower = arg.lowercase().trim()
        if (lower in setOf("", "status", "check", "current")) {
            return "Screen brightness: $curPct% ($curRaw/255) | Mode: $modeLabel"
        }

        if (!Settings.System.canWrite(context)) {
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
            return "Modify system settings (WRITE_SETTINGS) permission is required to change brightness. Opened the permission toggle on the phone."
        }

        return try {
            when {
                lower in setOf("auto", "adaptive", "automatic") -> {
                    Settings.System.putInt(
                        resolver,
                        Settings.System.SCREEN_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                    )
                    "Screen brightness mode set to Auto (Adaptive)."
                }
                lower == "manual" -> {
                    Settings.System.putInt(
                        resolver,
                        Settings.System.SCREEN_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                    )
                    "Screen brightness mode set to Manual ($curPct%)."
                }
                lower == "toggle" -> {
                    val newMode = if (curMode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) {
                        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                    } else {
                        Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                    }
                    Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, newMode)
                    "Screen brightness mode switched to ${if (newMode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) "Auto" else "Manual"}."
                }
                else -> {
                    val targetPct = when {
                        lower in setOf("max", "full", "high", "on") -> 100
                        lower in setOf("min", "low", "dim", "off") -> 5
                        lower in setOf("half", "medium", "mid") -> 50
                        lower.startsWith("up") || lower.startsWith("increase") || lower.startsWith("+") -> {
                            val delta = lower.filter { it.isDigit() }.toIntOrNull() ?: 20
                            (curPct + delta).coerceIn(0, 100)
                        }
                        lower.startsWith("down") || lower.startsWith("decrease") || lower.startsWith("-") -> {
                            val delta = lower.filter { it.isDigit() }.toIntOrNull() ?: 20
                            (curPct - delta).coerceIn(0, 100)
                        }
                        else -> lower.filter { it.isDigit() }.toIntOrNull()?.coerceIn(0, 100)
                            ?: return "Invalid brightness argument '$arg'. Use 0-100%, up, down, max, min, auto, manual, or status."
                    }
                    val rawVal = ((targetPct * 255.0) / 100.0).roundToInt().coerceIn(0, 255)
                    Settings.System.putInt(
                        resolver,
                        Settings.System.SCREEN_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                    )
                    Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, rawVal)
                    "Screen brightness set to $targetPct%."
                }
            }
        } catch (t: Throwable) {
            "Brightness error: ${t.message ?: t.javaClass.simpleName}"
        }
    }

    // --------------------------------------------------------------------------------------------
    // 9. Media Playback & Track Info (Bidirectional: play, pause, toggle, next, prev, stop, status)
    // --------------------------------------------------------------------------------------------

    private suspend fun controlMedia(context: Context, arg: String): String {
        val am = context.getSystemService(AudioManager::class.java) ?: return "Audio service unavailable."
        val lower = arg.lowercase().trim()

        if (lower in setOf("", "status", "info", "check", "now_playing", "track")) {
            val sessionDesc = WorkerNotificationListenerService.describeMediaSession(context)
            val musicActive = am.isMusicActive
            return if (sessionDesc != null) {
                "Media: $sessionDesc"
            } else {
                "Media state: ${if (musicActive) "Playing audio" else "Idle (no active track)"}"
            }
        }

        val controllers = WorkerNotificationListenerService.getActiveMediaControllers(context)
        val activeController = controllers.firstOrNull {
            val st = it.playbackState?.state
            st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_PAUSED
        } ?: controllers.firstOrNull()

        val keyCode: Int
        val actionLabel: String
        when (lower) {
            "play", "resume", "start", "on" -> {
                activeController?.transportControls?.play()
                keyCode = KeyEvent.KEYCODE_MEDIA_PLAY
                actionLabel = "Play"
            }
            "pause", "off" -> {
                activeController?.transportControls?.pause()
                keyCode = KeyEvent.KEYCODE_MEDIA_PAUSE
                actionLabel = "Pause"
            }
            "toggle", "play_pause", "play/pause" -> {
                if (activeController != null) {
                    if (activeController.playbackState?.state == PlaybackState.STATE_PLAYING) {
                        activeController.transportControls.pause()
                    } else {
                        activeController.transportControls.play()
                    }
                }
                keyCode = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                actionLabel = "Play/Pause"
            }
            "next", "skip", "forward" -> {
                activeController?.transportControls?.skipToNext()
                keyCode = KeyEvent.KEYCODE_MEDIA_NEXT
                actionLabel = "Next track"
            }
            "prev", "previous", "back", "rewind" -> {
                activeController?.transportControls?.skipToPrevious()
                keyCode = KeyEvent.KEYCODE_MEDIA_PREVIOUS
                actionLabel = "Previous track"
            }
            "stop" -> {
                activeController?.transportControls?.stop()
                keyCode = KeyEvent.KEYCODE_MEDIA_STOP
                actionLabel = "Stop"
            }
            else -> return "Unknown media command '$arg'. Use: play, pause, toggle, next, prev, stop, or status."
        }

        // Also dispatch system media key event if no active MediaController handled it
        if (activeController == null) {
            val now = SystemClock.uptimeMillis()
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
        }

        delay(250)
        val trackAfter = WorkerNotificationListenerService.describeMediaSession(context)
        return if (trackAfter != null) {
            "Media $actionLabel -> $trackAfter"
        } else {
            "Sent media command: $actionLabel."
        }
    }

    // --------------------------------------------------------------------------------------------
    // 10. Wi-Fi, Bluetooth, Airplane Mode, Hotspot (Bidirectional: on, off, toggle, status + timed)
    // --------------------------------------------------------------------------------------------

    @Suppress("DEPRECATION")
    private fun controlWifi(context: Context, arg: String): String {
        val wm = context.applicationContext.getSystemService(WifiManager::class.java) ?: return "Wi-Fi service unavailable."
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val isEnabled = wm.isWifiEnabled
        val (baseCmd, holdMs) = extractForDuration(arg.lowercase().trim())

        if (baseCmd in setOf("", "status", "check")) {
            val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
            val connectedWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            val ssid = runCatching { wm.connectionInfo?.ssid?.trim('"')?.takeIf { it != "<unknown ssid>" } }.getOrNull()
            return "Wi-Fi: ${if (isEnabled) "ON" else "OFF"} | Connection: ${if (connectedWifi) "Connected${if (ssid != null) " ($ssid)" else ""}" else "Not connected"}"
        }

        val desired = when (baseCmd) {
            "on", "enable", "true", "1" -> true
            "off", "disable", "false", "0" -> false
            "toggle", "switch" -> !isEnabled
            else -> return "Invalid wifi argument '$arg'. Use on, off, toggle, or status."
        }

        if (desired == isEnabled && holdMs == null) {
            return "Wi-Fi is already ${if (desired) "ON" else "OFF"}."
        }

        // 1. Try WifiManager.setWifiEnabled (uses CHANGE_WIFI_STATE / Wi-Fi control special access)
        val directOk = runCatching { wm.setWifiEnabled(desired) }.getOrDefault(false)
        // 2. Try Settings.Global (works if WRITE_SECURE_SETTINGS granted)
        val globalOk = if (!directOk) {
            runCatching {
                Settings.Global.putInt(context.contentResolver, Settings.Global.WIFI_ON, if (desired) 1 else 0)
            }.getOrDefault(false)
        } else false

        if (directOk || globalOk || wm.isWifiEnabled == desired) {
            if (holdMs != null && holdMs > 0L) {
                bgScope.launch {
                    delay(holdMs.coerceIn(1_000L, 3_600_000L))
                    runCatching {
                        if (!wm.setWifiEnabled(!desired)) {
                            Settings.Global.putInt(context.contentResolver, Settings.Global.WIFI_ON, if (!desired) 1 else 0)
                        }
                    }
                }
                return "Wi-Fi turned ${if (desired) "ON" else "OFF"} for ${holdMs / 1000}s."
            }
            return "Wi-Fi turned ${if (desired) "ON" else "OFF"}."
        }

        // 3. Fallback: Launch Android's floating Wi-Fi quick toggle panel
        val panelIntent = Intent(Settings.Panel.ACTION_WIFI).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(panelIntent) }.onFailure {
            runCatching { context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        return "Opened the Wi-Fi quick-toggle panel on the phone (Android 10+ requires user tap on the panel unless WRITE_SECURE_SETTINGS is granted)."
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun controlBluetooth(context: Context, arg: String): String {
        val bm = context.getSystemService(BluetoothManager::class.java)
        val adapter = bm?.adapter ?: return "Bluetooth is not supported on this device."
        val isEnabled = adapter.isEnabled
        val (baseCmd, holdMs) = extractForDuration(arg.lowercase().trim())

        val hasBtPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else true

        if (baseCmd in setOf("", "status", "check")) {
            val connectedNames = if (isEnabled && hasBtPerm) {
                runCatching {
                    val a2dp = bm.getConnectedDevices(BluetoothProfile.HEADSET) + bm.getConnectedDevices(BluetoothProfile.GATT)
                    a2dp.mapNotNull { it.name }.distinct()
                }.getOrDefault(emptyList())
            } else emptyList()
            val devSummary = if (connectedNames.isNotEmpty()) " | Connected: ${connectedNames.joinToString(", ")}" else ""
            return "Bluetooth: ${if (isEnabled) "ON" else "OFF"}$devSummary"
        }

        val desired = when (baseCmd) {
            "on", "enable", "true", "1" -> true
            "off", "disable", "false", "0" -> false
            "toggle", "switch" -> !isEnabled
            else -> return "Invalid bluetooth argument '$arg'. Use on, off, toggle, or status."
        }

        if (desired == isEnabled && holdMs == null) {
            return "Bluetooth is already ${if (desired) "ON" else "OFF"}."
        }

        val directOk = if (hasBtPerm) {
            runCatching { if (desired) adapter.enable() else adapter.disable() }.getOrDefault(false)
        } else false

        val globalOk = if (!directOk) {
            runCatching {
                Settings.Global.putInt(context.contentResolver, Settings.Global.BLUETOOTH_ON, if (desired) 1 else 0)
            }.getOrDefault(false)
        } else false

        if (directOk || globalOk || adapter.isEnabled == desired) {
            if (holdMs != null && holdMs > 0L) {
                bgScope.launch {
                    delay(holdMs.coerceIn(1_000L, 3_600_000L))
                    runCatching { if (!desired) adapter.enable() else adapter.disable() }
                }
                return "Bluetooth turned ${if (desired) "ON" else "OFF"} for ${holdMs / 1000}s."
            }
            return "Bluetooth turned ${if (desired) "ON" else "OFF"}."
        }

        val intent = if (desired && hasBtPerm) {
            Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
        return "Opened Bluetooth settings/prompt on the phone to turn Bluetooth ${if (desired) "ON" else "OFF"}."
    }

    private fun controlAirplane(context: Context, arg: String): String {
        val resolver = context.contentResolver
        val isOn = Settings.Global.getInt(resolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        val lower = arg.lowercase().trim()

        if (lower in setOf("", "status", "check")) {
            return "Airplane mode is currently ${if (isOn) "ON" else "OFF"}."
        }

        val desired = when (lower) {
            "on", "enable", "true", "1" -> true
            "off", "disable", "false", "0" -> false
            "toggle", "switch" -> !isOn
            else -> return "Invalid airplane argument '$arg'. Use on, off, toggle, or status."
        }

        if (desired == isOn) {
            return "Airplane mode is already ${if (desired) "ON" else "OFF"}."
        }

        val wrote = runCatching {
            Settings.Global.putInt(resolver, Settings.Global.AIRPLANE_MODE_ON, if (desired) 1 else 0)
        }.getOrDefault(false)

        if (wrote) {
            runCatching {
                context.sendBroadcast(Intent(Intent.ACTION_AIRPLANE_MODE_CHANGED).putExtra("state", desired))
            }
            return "Airplane mode turned ${if (desired) "ON" else "OFF"}."
        }

        val intent = Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
        return "Opened Airplane Mode settings on the phone."
    }

    private fun controlHotspot(context: Context, arg: String): String {
        val wm = context.applicationContext.getSystemService(WifiManager::class.java) ?: return "Wi-Fi service unavailable."
        val isApEnabled = runCatching {
            val method = wm.javaClass.getDeclaredMethod("isWifiApEnabled")
            method.isAccessible = true
            method.invoke(wm) as? Boolean ?: false
        }.getOrDefault(false)

        val lower = arg.lowercase().trim()
        if (lower in setOf("", "status", "check")) {
            return "Wi-Fi Hotspot is currently ${if (isApEnabled) "ON" else "OFF"}."
        }

        val desired = when (lower) {
            "on", "enable", "true", "1" -> true
            "off", "disable", "false", "0" -> false
            "toggle", "switch" -> !isApEnabled
            else -> return "Invalid hotspot argument '$arg'. Use on, off, toggle, or status."
        }

        if (desired == isApEnabled) {
            return "Wi-Fi Hotspot is already ${if (desired) "ON" else "OFF"}."
        }

        // Open Android Tethering / Hotspot settings screen directly
        val tetherIntent = Intent().apply {
            setClassName("com.android.settings", "com.android.settings.TetherSettings")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = runCatching { context.startActivity(tetherIntent); true }.getOrElse {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
        }
        return if (launched) {
            "Opened Mobile Hotspot & Tethering settings on the phone (current state: ${if (isApEnabled) "ON" else "OFF"})."
        } else {
            "Could not open Hotspot settings."
        }
    }

    // --------------------------------------------------------------------------------------------
    // 11. Do Not Disturb (Bidirectional: on/priority, total, alarms, off, toggle, status + timed)
    // --------------------------------------------------------------------------------------------

    private fun controlDnd(context: Context, arg: String): String {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return "NotificationManager unavailable."
        val curFilter = nm.currentInterruptionFilter
        val curName = when (curFilter) {
            NotificationManager.INTERRUPTION_FILTER_ALL -> "OFF (All notifications allowed)"
            NotificationManager.INTERRUPTION_FILTER_PRIORITY -> "ON (Priority only)"
            NotificationManager.INTERRUPTION_FILTER_NONE -> "ON (Total silence)"
            NotificationManager.INTERRUPTION_FILTER_ALARMS -> "ON (Alarms only)"
            else -> "Unknown"
        }
        val isCurrentlyDnd = curFilter != NotificationManager.INTERRUPTION_FILTER_ALL

        val (baseCmd, holdMs) = extractForDuration(arg.lowercase().trim())
        if (baseCmd in setOf("", "status", "check")) {
            return "Do Not Disturb: $curName"
        }

        if (!nm.isNotificationPolicyAccessGranted) {
            val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
            return "Do Not Disturb access is not granted yet. Opened DND permission settings on the phone."
        }

        dndTimerJob?.cancel()
        dndTimerJob = null

        val targetFilter = when (baseCmd) {
            "off", "disable", "false", "0", "all", "normal" -> NotificationManager.INTERRUPTION_FILTER_ALL
            "on", "enable", "true", "1", "priority" -> NotificationManager.INTERRUPTION_FILTER_PRIORITY
            "total", "silent", "none" -> NotificationManager.INTERRUPTION_FILTER_NONE
            "alarms", "alarm", "alarms_only" -> NotificationManager.INTERRUPTION_FILTER_ALARMS
            "toggle", "switch" -> if (isCurrentlyDnd) NotificationManager.INTERRUPTION_FILTER_ALL else NotificationManager.INTERRUPTION_FILTER_PRIORITY
            else -> return "Invalid dnd argument '$arg'. Use on, off, toggle, priority, alarms, total, or status."
        }

        return try {
            nm.setInterruptionFilter(targetFilter)
            val newLabel = when (targetFilter) {
                NotificationManager.INTERRUPTION_FILTER_ALL -> "OFF"
                NotificationManager.INTERRUPTION_FILTER_PRIORITY -> "ON (Priority only)"
                NotificationManager.INTERRUPTION_FILTER_NONE -> "ON (Total silence)"
                NotificationManager.INTERRUPTION_FILTER_ALARMS -> "ON (Alarms only)"
                else -> "Updated"
            }
            if (targetFilter != NotificationManager.INTERRUPTION_FILTER_ALL && holdMs != null && holdMs > 0L) {
                val clampedMs = holdMs.coerceIn(1_000L, 86_400_000L)
                dndTimerJob = bgScope.launch {
                    delay(clampedMs)
                    runCatching { nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL) }
                }
                "Do Not Disturb set to $newLabel for ${clampedMs / 1000}s (will turn OFF automatically)."
            } else {
                "Do Not Disturb set to $newLabel."
            }
        } catch (t: Throwable) {
            "DND error: ${t.message ?: t.javaClass.simpleName}"
        }
    }

    // --------------------------------------------------------------------------------------------
    // 12. ShallowFind Outgoing Notifications & Patterns (notify)
    // --------------------------------------------------------------------------------------------

    private fun triggerShallowFindNotification(context: Context, arg: String): String {
        val trimmed = arg.trim()
        if (trimmed.isEmpty()) return "Provide a notification message or pattern (e.g. 'Title | Message' or 'every 5s for 30s | Hello')."

        // Send explicit broadcast to ShallowFind inside Stuff so the notification is posted cleanly
        val intent = Intent("com.yilai.ai.ACTION_POST_NOTIFICATION").apply {
            setPackage(context.packageName)
            putExtra("spec", trimmed)
            addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
        }
        return runCatching {
            context.sendBroadcast(intent)
            when (trimmed.lowercase()) {
                "stop", "off", "cancel", "clear" -> "Stopped ShallowFind notification schedule and cleared notifications."
                else -> "Triggered ShallowFind notification: $trimmed"
            }
        }.getOrElse { "Notification trigger failed: ${it.message}" }
    }

    // --------------------------------------------------------------------------------------------
    // 13. Phone Call Answer / Reject (Bidirectional: call_answer vs call_reject)
    // --------------------------------------------------------------------------------------------

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun controlPhoneCall(context: Context, arg: String): String {
        val tm = context.getSystemService(TelecomManager::class.java) ?: return "Telecom service unavailable."
        val telephony = context.getSystemService(TelephonyManager::class.java)
        val lower = arg.lowercase().trim()

        val hasPhoneState = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        val hasAnswerPerm = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.ANSWER_PHONE_CALLS
        ) == PackageManager.PERMISSION_GRANTED

        val callState = if (hasPhoneState && telephony != null) {
            runCatching { telephony.callState }.getOrDefault(TelephonyManager.CALL_STATE_IDLE)
        } else -1
        val stateName = when (callState) {
            TelephonyManager.CALL_STATE_RINGING -> "Ringing (Incoming call)"
            TelephonyManager.CALL_STATE_OFFHOOK -> "In call (Active)"
            TelephonyManager.CALL_STATE_IDLE -> "Idle (No active call)"
            else -> "Unknown"
        }

        if (lower in setOf("status", "check", "")) {
            return "Phone call state: $stateName"
        }

        if (!hasAnswerPerm) {
            return "Permission ANSWER_PHONE_CALLS is not granted yet. Grant Phone permissions to ShallowFind in Android settings."
        }

        return try {
            when (lower) {
                "answer", "accept", "pickup", "on" -> {
                    tm.acceptRingingCall()
                    "Answered incoming phone call."
                }
                "reject", "decline", "end", "hangup", "off", "stop" -> {
                    val ended = tm.endCall()
                    if (ended) "Rejected / ended phone call." else "No active or ringing call to end (state: $stateName)."
                }
                else -> "Unknown call action '$arg'. Use answer, reject, end, or status."
            }
        } catch (t: Throwable) {
            "Call control error: ${t.message ?: t.javaClass.simpleName}"
        }
    }

    // --------------------------------------------------------------------------------------------
    // 14. Installed Apps List & Smart App Launch (apps_list & open_app)
    // --------------------------------------------------------------------------------------------

    private fun listInstalledApps(context: Context, arg: String): String {
        val lower = arg.lowercase().trim()
        val query = if (lower in setOf("", "user", "installed", "all", "system", "list")) "" else lower

        // The SuperApp's own mini-apps are the real "apps" here. Surface those instead of dumping every
        // system package, so the assistant works with Stuff's mini-apps.
        val miniApps = com.yilai.stuff.core.MiniAppRegistry.drawerApps()
            .filter { query.isEmpty() || it.name.lowercase().contains(query) || it.id.lowercase().contains(query) }
            .sortedBy { it.name.lowercase() }
        if (miniApps.isEmpty()) {
            return "No Stuff mini app matching '$arg'."
        }
        val listStr = miniApps.joinToString("\n") { "- ${it.name} (${it.id})" }
        return "Stuff mini apps (${miniApps.size}):\n$listStr"
    }

    private fun launchApp(context: Context, target: String): String {
        val t = target.trim()
        val lower = t.lowercase()
        if (lower.isEmpty()) return "Specify an app name, package name, or 'home'."

        // Opposite of opening an app: return to Home screen
        if (lower in setOf("home", "homescreen", "close", "exit", "desktop")) {
            val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return runCatching {
                context.startActivity(homeIntent)
                "Returned to Home screen."
            }.getOrElse { "Could not return to Home screen: ${it.message}" }
        }

        // System settings shortcuts
        val settingsIntent: Intent? = when (lower) {
            "settings" -> Intent(Settings.ACTION_SETTINGS)
            "wifi", "wi-fi" -> Intent(Settings.ACTION_WIFI_SETTINGS)
            "bluetooth" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            "battery", "power" -> Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
            "display", "brightness" -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
            "sound", "volume", "audio" -> Intent(Settings.ACTION_SOUND_SETTINGS)
            "dnd", "notifications" -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            "location", "gps" -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            "airplane" -> Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
            else -> null
        }
        if (settingsIntent != null) {
            settingsIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching {
                context.startActivity(settingsIntent)
                "Opened '$t' settings."
            }.getOrElse { "Could not open '$t' settings." }
        }

        // Stuff mini-apps first: open a mini-app by name or id before touching any system app.
        val openable = com.yilai.stuff.core.MiniAppRegistry.drawerApps()
        val miniSpec = openable.firstOrNull {
            it.name.equals(t, true) || it.id.equals(lower, true)
        } ?: openable.firstOrNull {
            it.name.lowercase().startsWith(lower) || it.id.lowercase().startsWith(lower)
        } ?: openable.firstOrNull {
            it.name.lowercase().contains(lower) || it.id.lowercase().contains(lower)
        }
        if (miniSpec != null) {
            val ok = runCatching {
                com.yilai.stuff.core.MiniAppWindowLauncher.launch(context, miniSpec.id)
            }.getOrDefault(false)
            return if (ok) "Opened mini app ${miniSpec.name}."
            else "Found mini app ${miniSpec.name} but could not open it here."
        }

        val pm = context.packageManager
        // 1. Direct package name match
        pm.getLaunchIntentForPackage(t)?.let { intent ->
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching {
                context.startActivity(intent)
                "Launched '$t'."
            }.getOrElse { "Could not launch '$t': ${it.message}" }
        }

        // 2. Search installed launcher apps by human label or partial package name
        val mainIntent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = pm.queryIntentActivities(mainIntent, 0)
        val candidates = activities.mapNotNull { ri ->
            val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
            val label = ri.loadLabel(pm).toString().trim()
            label to pkg
        }.distinctBy { it.second }

        val matched = candidates.firstOrNull { (label, pkg) ->
            label.equals(lower, ignoreCase = true) || pkg.equals(lower, ignoreCase = true)
        } ?: candidates.firstOrNull { (label, _) ->
            label.lowercase().startsWith(lower)
        } ?: candidates.firstOrNull { (label, pkg) ->
            label.lowercase().contains(lower) || pkg.lowercase().contains(lower)
        }

        if (matched != null) {
            val (label, pkg) = matched
            val launch = pm.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return runCatching {
                    context.startActivity(launch)
                    "Launched $label ($pkg)."
                }.getOrElse { "Could not launch $label: ${it.message}" }
            }
        }

        return "No application or setting matching '$target' found."
    }

    // --------------------------------------------------------------------------------------------
    // 15. Volume & Ringer Control (Bidirectional: 0-100%, up, down, mute/silent, unmute/normal, vibrate, status)
    // --------------------------------------------------------------------------------------------

    private fun controlVolume(context: Context, arg: String): String {
        val am = context.getSystemService(AudioManager::class.java) ?: return "Audio service unavailable."
        val lower = arg.lowercase().trim()
        val streams = linkedMapOf(
            "media" to AudioManager.STREAM_MUSIC,
            "ring" to AudioManager.STREAM_RING,
            "alarm" to AudioManager.STREAM_ALARM,
            "notification" to AudioManager.STREAM_NOTIFICATION,
            "call" to AudioManager.STREAM_VOICE_CALL,
        )
        return try {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val curPct = ((cur * 100.0) / max).roundToInt()

            val streamMatch = Regex("""^(media|music|ring|ringer|alarm|notification|notif|call|voice)\s*[:=\s]\s*(.+)$""").find(lower)
            if (streamMatch != null) {
                val streamKey = when (streamMatch.groupValues[1]) {
                    "music" -> "media"
                    "ringer" -> "ring"
                    "notif" -> "notification"
                    "voice" -> "call"
                    else -> streamMatch.groupValues[1]
                }
                val streamId = streams[streamKey] ?: AudioManager.STREAM_MUSIC
                val sMax = am.getStreamMaxVolume(streamId).coerceAtLeast(1)
                val sCur = am.getStreamVolume(streamId)
                val sPct = ((sCur * 100.0) / sMax).roundToInt()
                val valStr = streamMatch.groupValues[2].trim()
                val targetPct = when {
                    valStr in setOf("mute", "off", "0", "0%") -> 0
                    valStr in setOf("max", "full", "100", "100%") -> 100
                    valStr.startsWith("up") || valStr.startsWith("+") -> (sPct + (valStr.filter { it.isDigit() }.toIntOrNull() ?: 15)).coerceIn(0, 100)
                    valStr.startsWith("down") || valStr.startsWith("-") -> (sPct - (valStr.filter { it.isDigit() }.toIntOrNull() ?: 15)).coerceIn(0, 100)
                    else -> valStr.filter { it.isDigit() }.toIntOrNull()?.coerceIn(0, 100) ?: return "Invalid volume value '$valStr'."
                }
                val target = ((sMax * targetPct) / 100.0).roundToInt().coerceIn(0, sMax)
                am.setStreamVolume(streamId, target, 0)
                return "${streamKey.replaceFirstChar { it.uppercase() }} volume set to $targetPct% ($target/$sMax)."
            }

            when {
                lower in setOf("", "status", "check") -> {
                    val ringerMode = when (am.ringerMode) {
                        AudioManager.RINGER_MODE_SILENT -> "Silent"
                        AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
                        else -> "Normal"
                    }
                    val levels = streams.entries.joinToString(" | ") { (name, sId) ->
                        val m = am.getStreamMaxVolume(sId).coerceAtLeast(1)
                        val c = am.getStreamVolume(sId)
                        "$name=${((c * 100.0) / m).roundToInt()}%"
                    }
                    "Ringer: $ringerMode | $levels"
                }
                lower in setOf("silent", "mute", "off") -> {
                    runCatching { am.ringerMode = AudioManager.RINGER_MODE_SILENT }
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
                    "Audio muted and ringer set to SILENT."
                }
                lower in setOf("vibrate") -> {
                    am.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                    "Ringer set to VIBRATE."
                }
                lower in setOf("normal", "unmute", "on") -> {
                    am.ringerMode = AudioManager.RINGER_MODE_NORMAL
                    if (cur == 0) {
                        val half = (max * 50) / 100
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, half, 0)
                    }
                    "Ringer set to NORMAL (Media volume: ${((am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100.0) / max).roundToInt()}%)."
                }
                lower.startsWith("up") || lower.startsWith("increase") || lower.startsWith("+") -> {
                    val delta = lower.filter { it.isDigit() }.toIntOrNull() ?: 15
                    val targetPct = (curPct + delta).coerceIn(0, 100)
                    val target = ((max * targetPct) / 100.0).roundToInt().coerceIn(0, max)
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                    "Media volume increased to $targetPct% ($target/$max)."
                }
                lower.startsWith("down") || lower.startsWith("decrease") || lower.startsWith("-") -> {
                    val delta = lower.filter { it.isDigit() }.toIntOrNull() ?: 15
                    val targetPct = (curPct - delta).coerceIn(0, 100)
                    val target = ((max * targetPct) / 100.0).roundToInt().coerceIn(0, max)
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                    "Media volume decreased to $targetPct% ($target/$max)."
                }
                lower == "max" || lower == "full" -> {
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, max, 0)
                    "Media volume set to 100% ($max/$max)."
                }
                lower.contains("%") || lower.any { it.isDigit() } -> {
                    val pct = lower.filter { it.isDigit() }.toIntOrNull()?.coerceIn(0, 100) ?: 50
                    val target = ((max * pct) / 100.0).roundToInt().coerceIn(0, max)
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                    "Media volume set to $pct% ($target/$max)."
                }
                else -> "Invalid volume argument '$arg'. Use 0-100%, media:50%, ring:80%, alarm:100%, mute, vibrate, normal, or status."
            }
        } catch (t: Throwable) {
            "Volume error: ${t.message ?: t.javaClass.simpleName}"
        }
    }

    // --------------------------------------------------------------------------------------------
    // 16. Real-Time Location + Reverse Geocoding (Triggers Android Status Bar Location Indicator)
    // --------------------------------------------------------------------------------------------

    @SuppressLint("MissingPermission")
    private suspend fun getLocation(context: Context): String {
        val lm = context.getSystemService(LocationManager::class.java) ?: return "Location manager unavailable."
        val hasFine = ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) {
            return "Location permission not granted to ShallowFind."
        }

        return try {
            val providers = buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && lm.isProviderEnabled(LocationManager.FUSED_PROVIDER)) {
                    add(LocationManager.FUSED_PROVIDER)
                }
                if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    add(LocationManager.GPS_PROVIDER)
                }
                if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    add(LocationManager.NETWORK_PROVIDER)
                }
            }
            if (providers.isEmpty()) {
                return "Location services are turned off on this device."
            }

            // Actively request a real-time fix across all enabled providers in parallel so the status bar
            // location privacy indicator lights up immediately and indoor Fused/Network fixes return in ~1s.
            val signals = mutableListOf<CancellationSignal>()
            val liveFix: Location? = try {
                withTimeoutOrNull(4_000L) {
                    val winner = CompletableDeferred<Location>()
                    var remaining = providers.size
                    val lock = Any()
                    for (provider in providers) {
                        val signal = CancellationSignal()
                        signals.add(signal)
                        runCatching {
                            lm.getCurrentLocation(
                                provider,
                                signal,
                                context.mainExecutor,
                            ) { loc ->
                                if (loc != null) {
                                    winner.complete(loc)
                                } else {
                                    val allDone = synchronized(lock) {
                                        remaining -= 1
                                        remaining <= 0
                                    }
                                    if (allDone && !winner.isCompleted) {
                                        winner.cancel()
                                    }
                                }
                            }
                        }.onFailure {
                            val allDone = synchronized(lock) {
                                remaining -= 1
                                remaining <= 0
                            }
                            if (allDone && !winner.isCompleted) {
                                winner.cancel()
                            }
                        }
                    }
                    runCatching { winner.await() }.getOrNull()
                }
            } finally {
                signals.forEach { runCatching { it.cancel() } }
            }

            val fallbackProviders = (providers + listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER,
            )).distinct()
            val finalLoc = liveFix ?: fallbackProviders.mapNotNull { p ->
                runCatching { lm.getLastKnownLocation(p) }.getOrNull()
            }.maxByOrNull { it.time }

            if (finalLoc == null) {
                return "Location services are enabled, but no GPS/network fix is available yet."
            }

            val isLive = liveFix != null
            val ageSec = ((System.currentTimeMillis() - finalLoc.time) / 1000).coerceAtLeast(0)
            val freshness = if (isLive || ageSec <= 5) "real-time fix" else "cached ${ageSec}s ago"
            val coordsStr = "%.5f, %.5f (±%.0fm, %s, %s)".format(
                Locale.US,
                finalLoc.latitude,
                finalLoc.longitude,
                finalLoc.accuracy,
                finalLoc.provider ?: "fused",
                freshness
            )

            val placeStr = withTimeoutOrNull(2_500L) {
                withContext(Dispatchers.IO) {
                    reverseGeocode(context, finalLoc.latitude, finalLoc.longitude)
                }
            }
            if (!placeStr.isNullOrBlank()) {
                "Location: $coordsStr | Address: $placeStr"
            } else {
                "Location: $coordsStr"
            }
        } catch (_: SecurityException) {
            "Location permission not granted to worker app (grant 'Allow all the time' for background location)."
        } catch (t: Throwable) {
            "Location error: ${t.message ?: t.javaClass.simpleName}"
        }
    }

    @Suppress("DEPRECATION")
    fun reverseGeocode(context: Context, lat: Double, lon: Double): String? {
        if (!Geocoder.isPresent()) return null
        return runCatching {
            val geocoder = Geocoder(context, Locale.UK)
            val addresses: List<Address>? = geocoder.getFromLocation(lat, lon, 1)
            val addr = addresses?.firstOrNull() ?: return null
            val line0 = addr.getAddressLine(0)?.trim()
            if (!line0.isNullOrEmpty()) {
                line0
            } else {
                listOfNotNull(
                    addr.featureName,
                    addr.thoroughfare,
                    addr.subLocality,
                    addr.locality,
                    addr.adminArea,
                    addr.countryName
                ).distinct().joinToString(", ")
            }
        }.getOrNull()
    }

    // --------------------------------------------------------------------------------------------
    // 17. Text-To-Speech (Bidirectional: speak text vs stop/off)
    // --------------------------------------------------------------------------------------------

    private suspend fun speakText(context: Context, text: String): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return "TTS requires text to speak (or 'stop' to silence)."
        init(context)
        val lower = trimmed.lowercase()
        if (lower in setOf("stop", "off", "silence", "cancel", "quiet")) {
            ttsInstance?.stop()
            return "Stopped TTS speech."
        }
        var waited = 0
        while (!ttsReady.get() && waited < 3_000) {
            delay(100)
            waited += 100
        }
        val tts = ttsInstance
        return if (tts != null && ttsReady.get()) {
            tts.speak(trimmed, TextToSpeech.QUEUE_FLUSH, null, "worker_tts_${System.currentTimeMillis()}")
            "Spoke: \"$trimmed\""
        } else {
            "TextToSpeech engine is unavailable or still initializing."
        }
    }

    // --------------------------------------------------------------------------------------------
    // 18. System Stats
    // --------------------------------------------------------------------------------------------

    private fun getSystemStats(context: Context): String {
        return try {
            val stat = StatFs(Environment.getDataDirectory().path)
            val freeBytes = stat.availableBlocksLong * stat.blockSizeLong
            val totalBytes = stat.blockCountLong * stat.blockSizeLong
            val freeGb = freeBytes / (1024.0 * 1024 * 1024)
            val totalGb = totalBytes / (1024.0 * 1024 * 1024)

            val am = context.getSystemService(ActivityManager::class.java)
            val memInfo = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)
            val freeRamGb = memInfo.availMem / (1024.0 * 1024 * 1024)
            val totalRamGb = memInfo.totalMem / (1024.0 * 1024 * 1024)

            val uptimeHours = SystemClock.elapsedRealtime() / (1000 * 3600)
            val uptimeMin = (SystemClock.elapsedRealtime() / (1000 * 60)) % 60

            val pm = context.getSystemService(PowerManager::class.java)
            val powerSave = if (pm?.isPowerSaveMode == true) "ON" else "OFF"
            val interactive = if (pm?.isInteractive == true) "Awake" else "Sleeping"

            "RAM: %.1f GB free / %.1f GB total | Storage: %.1f GB free / %.1f GB total | Uptime: %dh %dm | Screen: %s | Power Saving: %s".format(
                Locale.US, freeRamGb, totalRamGb, freeGb, totalGb, uptimeHours, uptimeMin, interactive, powerSave
            )
        } catch (t: Throwable) {
            "Stats error: ${t.message ?: t.javaClass.simpleName}"
        }
    }

    // --------------------------------------------------------------------------------------------
    // 19. Personal Data Queries (SMS, Call Log, Contacts, Calendar) for Background & Remote Devices
    // --------------------------------------------------------------------------------------------

    private fun readSms(context: Context, query: String): String {
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            return "SMS permission (READ_SMS) is not granted to ShallowFind on this device. Open ShallowFind and tap 'Personal Data (SMS, Calls, Contacts, Calendar)'."
        }
        val q = query.trim().lowercase()
        val unreadOnly = q == "unread"
        val filter = if (q in setOf("", "recent", "all", "unread", "inbox")) "" else q
        val fmt = SimpleDateFormat("d MMM HH:mm", Locale.UK)
        val rows = mutableListOf<String>()
        val selection = if (unreadOnly) "${Telephony.Sms.READ} = 0" else null

        runCatching {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(
                    Telephony.Sms.ADDRESS,
                    Telephony.Sms.BODY,
                    Telephony.Sms.DATE,
                    Telephony.Sms.TYPE,
                    Telephony.Sms.READ,
                ),
                selection,
                null,
                "${Telephony.Sms.DATE} DESC",
            )?.use { c ->
                val aIdx = c.getColumnIndex(Telephony.Sms.ADDRESS)
                val bIdx = c.getColumnIndex(Telephony.Sms.BODY)
                val dIdx = c.getColumnIndex(Telephony.Sms.DATE)
                val tIdx = c.getColumnIndex(Telephony.Sms.TYPE)
                val rIdx = c.getColumnIndex(Telephony.Sms.READ)
                while (c.moveToNext() && rows.size < 25) {
                    val addr = (if (aIdx >= 0) c.getString(aIdx) else "") ?: ""
                    val body = (if (bIdx >= 0) c.getString(bIdx) else "") ?: ""
                    if (filter.isNotEmpty() && !addr.lowercase().contains(filter) && !body.lowercase().contains(filter)) continue
                    val whenStr = if (dIdx >= 0) fmt.format(Date(c.getLong(dIdx))) else ""
                    val dir = if (tIdx >= 0 && c.getInt(tIdx) == Telephony.Sms.MESSAGE_TYPE_SENT) "to" else "from"
                    val unreadTag = if (rIdx >= 0 && c.getInt(rIdx) == 0) " [UNREAD]" else ""
                    rows.add("- [$whenStr]$unreadTag $dir $addr: ${body.replace('\n', ' ').take(240)}")
                }
            }
        }
        return if (rows.isEmpty()) {
            if (unreadOnly) "(no unread SMS messages)" else "(no matching SMS messages)"
        } else {
            rows.joinToString("\n")
        }
    }

    private fun readCallLog(context: Context, query: String): String {
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) {
            return "Call log permission (READ_CALL_LOG) is not granted to ShallowFind on this device."
        }
        val fmt = SimpleDateFormat("d MMM HH:mm", Locale.UK)
        val rows = mutableListOf<String>()
        runCatching {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(
                    CallLog.Calls.NUMBER,
                    CallLog.Calls.CACHED_NAME,
                    CallLog.Calls.TYPE,
                    CallLog.Calls.DATE,
                    CallLog.Calls.DURATION,
                ),
                null,
                null,
                "${CallLog.Calls.DATE} DESC",
            )?.use { c ->
                val numIdx = c.getColumnIndex(CallLog.Calls.NUMBER)
                val nameIdx = c.getColumnIndex(CallLog.Calls.CACHED_NAME)
                val typeIdx = c.getColumnIndex(CallLog.Calls.TYPE)
                val dateIdx = c.getColumnIndex(CallLog.Calls.DATE)
                val durIdx = c.getColumnIndex(CallLog.Calls.DURATION)
                while (c.moveToNext() && rows.size < 25) {
                    val number = if (numIdx >= 0) c.getString(numIdx).orEmpty() else ""
                    val name = if (nameIdx >= 0) c.getString(nameIdx).orEmpty() else ""
                    val who = if (name.isNotBlank()) "$name ($number)" else number.ifBlank { "Unknown" }
                    val kind = when (if (typeIdx >= 0) c.getInt(typeIdx) else 0) {
                        CallLog.Calls.INCOMING_TYPE -> "incoming"
                        CallLog.Calls.OUTGOING_TYPE -> "outgoing"
                        CallLog.Calls.MISSED_TYPE -> "missed"
                        else -> "call"
                    }
                    val whenStr = if (dateIdx >= 0) fmt.format(Date(c.getLong(dateIdx))) else ""
                    val dur = if (durIdx >= 0) c.getLong(durIdx) else 0L
                    rows.add("- [$whenStr] $kind: $who (${dur}s)")
                }
            }
        }
        return if (rows.isEmpty()) "(call log is empty)" else rows.joinToString("\n")
    }

    private fun readContacts(context: Context, query: String): String {
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return "Contacts permission (READ_CONTACTS) is not granted to ShallowFind on this device."
        }
        val q = query.trim().lowercase()
        val filter = if (q in setOf("", "all", "list")) "" else q
        val rows = mutableListOf<String>()
        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                ),
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC",
            )?.use { c ->
                val nameIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (c.moveToNext() && rows.size < 40) {
                    val name = (if (nameIdx >= 0) c.getString(nameIdx) else "") ?: ""
                    val num = (if (numIdx >= 0) c.getString(numIdx) else "") ?: ""
                    if (filter.isNotEmpty() && !name.lowercase().contains(filter) && !num.lowercase().contains(filter)) continue
                    rows.add("- $name: $num")
                }
            }
        }
        return if (rows.isEmpty()) "(no matching contacts)" else rows.distinct().joinToString("\n")
    }

    private fun readCalendar(context: Context, query: String): String {
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            return "Calendar permission (READ_CALENDAR) is not granted to ShallowFind on this device."
        }
        val now = System.currentTimeMillis()
        val horizon = now + 7L * 24 * 3600 * 1000
        val fmt = SimpleDateFormat("EEE d MMM HH:mm", Locale.UK)
        val rows = mutableListOf<String>()
        runCatching {
            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                arrayOf(
                    CalendarContract.Events.TITLE,
                    CalendarContract.Events.DTSTART,
                    CalendarContract.Events.EVENT_LOCATION,
                ),
                "${CalendarContract.Events.DTSTART} >= ? AND ${CalendarContract.Events.DTSTART} <= ?",
                arrayOf(now.toString(), horizon.toString()),
                "${CalendarContract.Events.DTSTART} ASC",
            )?.use { c ->
                val tIdx = c.getColumnIndex(CalendarContract.Events.TITLE)
                val sIdx = c.getColumnIndex(CalendarContract.Events.DTSTART)
                val lIdx = c.getColumnIndex(CalendarContract.Events.EVENT_LOCATION)
                while (c.moveToNext() && rows.size < 25) {
                    val title = (if (tIdx >= 0) c.getString(tIdx) else "Untitled") ?: "Untitled"
                    val start = if (sIdx >= 0) fmt.format(Date(c.getLong(sIdx))) else ""
                    val loc = (if (lIdx >= 0) c.getString(lIdx) else "")?.takeIf { it.isNotBlank() }
                    rows.add("- [$start] $title" + (if (loc != null) " @ $loc" else ""))
                }
            }
        }
        return if (rows.isEmpty()) "(no upcoming calendar events)" else rows.joinToString("\n")
    }

    // --------------------------------------------------------------------------------------------
    // 20. Extended Hardware, Overlay, Accessibility, Camera2 Photo, Vision Upload & App Actions
    // --------------------------------------------------------------------------------------------

    private fun accessibilityMissingMsg(): String =
        "Accessibility Service is not enabled for ShallowFind. Open ShallowFind -> Enable 'Accessibility Control & Screen Reading' to use screen inspection, tapping, typing, and background screenshots."

    private fun pingDevice(context: Context): String {
        val uptimeMin = SystemClock.elapsedRealtime() / 60_000L
        val pm = context.getSystemService(PowerManager::class.java)
        val screenState = if (pm?.isInteractive == true) "screen ON" else "screen OFF"
        val accState = if (WorkerAccessibilityService.isEnabled(context)) "accessibility=ON" else "accessibility=OFF"
        val overlayState = if (Settings.canDrawOverlays(context)) "overlay=ON" else "overlay=OFF"
        return "ShallowFind online (${Build.MODEL}, Android ${Build.VERSION.RELEASE}) | $screenState | uptime ${uptimeMin}m | $accState, $overlayState"
    }

    data class PermissionAudit(
        val granted: List<String>,
        val missing: List<String>,
    )

    fun auditPermissions(context: Context): PermissionAudit {
        val pm = context.getSystemService(PowerManager::class.java)
        val nm = context.getSystemService(NotificationManager::class.java)
        val dpm = context.getSystemService(DevicePolicyManager::class.java)

        fun hasPerm(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED

        val checks = linkedMapOf(
            "location" to (hasPerm(android.Manifest.permission.ACCESS_FINE_LOCATION) || hasPerm(android.Manifest.permission.ACCESS_COARSE_LOCATION)),
            "location_bg" to hasPerm(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION),
            "camera" to hasPerm(android.Manifest.permission.CAMERA),
            "call_answer" to hasPerm(android.Manifest.permission.ANSWER_PHONE_CALLS),
            "call_place" to hasPerm(android.Manifest.permission.CALL_PHONE),
            "sms_read" to hasPerm(android.Manifest.permission.READ_SMS),
            "sms_send" to hasPerm(android.Manifest.permission.SEND_SMS),
            "call_log" to hasPerm(android.Manifest.permission.READ_CALL_LOG),
            "contacts" to hasPerm(android.Manifest.permission.READ_CONTACTS),
            "calendar_read" to hasPerm(android.Manifest.permission.READ_CALENDAR),
            "calendar_write" to hasPerm(android.Manifest.permission.WRITE_CALENDAR),
            "media_images" to hasPerm(android.Manifest.permission.READ_MEDIA_IMAGES),
            "bluetooth" to hasPerm(android.Manifest.permission.BLUETOOTH_CONNECT),
            "write_settings" to Settings.System.canWrite(context),
            "overlay_bal" to Settings.canDrawOverlays(context),
            "notification_listener" to WorkerNotificationListenerService.isEnabled(context),
            "dnd_policy" to (nm?.isNotificationPolicyAccessGranted == true),
            "accessibility" to WorkerAccessibilityService.isEnabled(context),
            "device_admin" to (dpm?.isAdminActive(WorkerDeviceAdminReceiver.componentName(context)) == true),
            "unrestricted_battery" to (pm?.isIgnoringBatteryOptimizations(context.packageName) == true),
            "request_install" to (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()),
        )
        val granted = checks.filterValues { it }.keys.toList()
        val missing = checks.filterValues { !it }.keys.toList()
        return PermissionAudit(granted = granted, missing = missing)
    }

    private fun formatPermissionsReport(context: Context): String {
        val audit = auditPermissions(context)
        return "Permissions on ${Build.MODEL}:\nGranted (${audit.granted.size}): ${audit.granted.joinToString(", ")}\nMissing (${audit.missing.size}): ${audit.missing.joinToString(", ")}"
    }

    private fun getNetworkDetails(context: Context): String {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return "ConnectivityManager unavailable."
        val net = cm.activeNetwork
        val caps = net?.let { cm.getNetworkCapabilities(it) }
        val links = net?.let { cm.getLinkProperties(it) }
        val transports = buildList {
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) add("Wi-Fi")
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true) add("Cellular")
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true) add("Ethernet")
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) add("VPN")
        }.ifEmpty { listOf("Offline") }

        val ips = links?.linkAddresses?.mapNotNull { it.address?.hostAddress }?.joinToString(", ").orEmpty()
        val dns = links?.dnsServers?.mapNotNull { it.hostAddress }?.joinToString(", ").orEmpty()
        @Suppress("DEPRECATION")
        val wifiInfo = (caps?.transportInfo as? WifiInfo)
            ?: runCatching { context.getSystemService(WifiManager::class.java)?.connectionInfo }.getOrNull()
        val ssid = wifiInfo?.ssid?.trim('"')?.takeIf { it.isNotEmpty() && it != "<unknown ssid>" }
        val linkMbps = wifiInfo?.linkSpeed?.takeIf { it > 0 }
        val rssi = wifiInfo?.rssi?.takeIf { it > -120 && it < 0 }
        val valid = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

        return buildString {
            append("Transports: ${transports.joinToString(", ")} | Internet Validated: $valid")
            if (ssid != null || linkMbps != null || rssi != null) {
                append("\nWi-Fi: ${ssid ?: "connected"} (${linkMbps ?: "?"} Mbps, ${rssi ?: "?"} dBm)")
            }
            if (ips.isNotEmpty()) append("\nIPs: $ips")
            if (dns.isNotEmpty()) append("\nDNS: $dns")
        }
    }

    private suspend fun readSensors(context: Context, filterArg: String): String {
        val sm = context.getSystemService(SensorManager::class.java) ?: return "SensorManager unavailable."
        val types = listOf(
            Sensor.TYPE_LIGHT to "Light (lux)",
            Sensor.TYPE_PRESSURE to "Barometer (hPa)",
            Sensor.TYPE_AMBIENT_TEMPERATURE to "Ambient Temp (C)",
            Sensor.TYPE_RELATIVE_HUMIDITY to "Humidity (%)",
            Sensor.TYPE_PROXIMITY to "Proximity (cm)",
            Sensor.TYPE_STEP_COUNTER to "Step Counter",
        )
        val filter = filterArg.trim().lowercase()
        val targets = types.filter { (_, label) ->
            filter.isEmpty() || filter == "all" || label.lowercase().contains(filter)
        }
        val readings = LinkedHashMap<String, String>()
        for ((type, label) in targets) {
            val sensor = sm.getDefaultSensor(type) ?: continue
            val valStr = withTimeoutOrNull(700L) {
                suspendCancellableCoroutine<String?> { cont ->
                    var listener: SensorEventListener? = null
                    listener = object : SensorEventListener {
                        override fun onSensorChanged(event: SensorEvent?) {
                            val v = event?.values?.firstOrNull()
                            listener?.let { sm.unregisterListener(it) }
                            if (cont.isActive) {
                                cont.resume(v?.let { String.format(Locale.US, "%.2f", it) })
                            }
                        }

                        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
                    }
                    val registeredListener = listener
                    if (!sm.registerListener(registeredListener, sensor, SensorManager.SENSOR_DELAY_NORMAL)) {
                        cont.resume(null)
                    } else {
                        cont.invokeOnCancellation { sm.unregisterListener(registeredListener) }
                    }
                }
            }
            if (valStr != null) {
                readings[label] = valStr
            }
        }
        return if (readings.isEmpty()) {
            "No environmental sensor readings returned right now."
        } else {
            "Sensors:\n" + readings.entries.joinToString("\n") { "- ${it.key}: ${it.value}" }
        }
    }

    private fun controlScreenTimeout(context: Context, arg: String): String {
        val lower = arg.lowercase().trim()
        val curMs = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, 30_000)
        if (lower in setOf("", "status", "check")) {
            return "Screen sleep timeout is currently ${curMs / 1000}s."
        }
        if (!Settings.System.canWrite(context)) {
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
            return "Screen timeout needs WRITE_SETTINGS permission. Current timeout: ${curMs / 1000}s."
        }
        val ms = parseDurationMs(lower, defaultUnitSeconds = true)?.toInt()?.coerceIn(15_000, 1_800_000)
            ?: return "Specify duration like 15s, 30s, 1m, 5m, or 10m."
        val ok = Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, ms)
        return if (ok) "Screen timeout set to ${ms / 1000}s." else "Failed to set screen timeout."
    }

    private fun controlAutoRotate(context: Context, arg: String): String {
        val lower = arg.lowercase().trim()
        val cur = Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
        if (lower in setOf("status", "check")) {
            return "Auto-rotate is currently ${if (cur) "ON" else "OFF"}."
        }
        if (!Settings.System.canWrite(context)) {
            return "Auto-rotate requires WRITE_SETTINGS permission (currently ${if (cur) "ON" else "OFF"})."
        }
        val desired = when (lower) {
            "on", "true", "enable", "1" -> true
            "off", "false", "disable", "0" -> false
            else -> !cur
        }
        Settings.System.putInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (desired) 1 else 0)
        return "Auto-rotate turned ${if (desired) "ON" else "OFF"}."
    }

    private fun controlTone(arg: String): String {
        val lower = arg.lowercase().trim()
        if (lower in setOf("stop", "off", "silence", "cancel")) {
            toneJob?.cancel()
            toneJob = null
            runCatching {
                activeToneTrack?.stop()
                activeToneTrack?.release()
            }
            activeToneTrack = null
            return "Stopped tone/melody."
        }

        val noteFreqs = mapOf(
            "c4" to 261.63, "d4" to 293.66, "e4" to 329.63, "f4" to 349.23, "g4" to 392.00, "a4" to 440.00, "b4" to 493.88,
            "c5" to 523.25, "d5" to 587.33, "e5" to 659.25, "f5" to 698.46, "g5" to 783.99, "a5" to 880.00, "b5" to 987.77,
            "c6" to 1046.50
        )
        val sequence: List<Pair<Double, Long>> = when {
            lower == "chime" -> listOf(523.25 to 140L, 659.25 to 140L, 783.99 to 260L)
            lower == "alarm" -> listOf(880.0 to 180L, 0.0 to 80L, 880.0 to 180L, 0.0 to 80L, 1046.5 to 260L)
            lower == "sos" -> listOf(
                800.0 to 120L, 0.0 to 80L, 800.0 to 120L, 0.0 to 80L, 800.0 to 120L, 0.0 to 180L,
                800.0 to 320L, 0.0 to 80L, 800.0 to 320L, 0.0 to 80L, 800.0 to 320L, 0.0 to 180L,
                800.0 to 120L, 0.0 to 80L, 800.0 to 120L, 0.0 to 80L, 800.0 to 120L
            )
            lower.startsWith("melody:") -> {
                lower.removePrefix("melody:").split(",").mapNotNull { seg ->
                    val p = seg.trim().split(":")
                    val noteOrFreq = p[0].trim()
                    val freq = noteFreqs[noteOrFreq] ?: noteOrFreq.removeSuffix("hz").toDoubleOrNull() ?: return@mapNotNull null
                    val ms = p.getOrNull(1)?.let { parseDurationMs(it, defaultUnitSeconds = false) } ?: 220L
                    freq.coerceIn(0.0, 6000.0) to ms.coerceIn(40L, 4000L)
                }.ifEmpty { listOf(440.0 to 400L) }
            }
            else -> {
                val freq = Regex("""(\d+(?:\.\d+)?)\s*hz""").find(lower)?.groupValues?.get(1)?.toDoubleOrNull()
                    ?: lower.toDoubleOrNull() ?: 660.0
                val dur = extractForDuration(lower).second ?: 500L
                listOf(freq.coerceIn(80.0, 6000.0) to dur.coerceIn(60L, 5000L))
            }
        }

        toneJob?.cancel()
        runCatching {
            activeToneTrack?.stop()
            activeToneTrack?.release()
        }
        toneJob = bgScope.launch {
            val sr = 22050
            val totalSamples = sequence.sumOf { ((it.second * sr) / 1000L).toInt() }.coerceAtMost(sr * 15)
            val pcm = ShortArray(totalSamples)
            var cursor = 0
            for ((freq, durMs) in sequence) {
                val n = ((durMs * sr) / 1000L).toInt().coerceAtMost(totalSamples - cursor)
                for (i in 0 until n) {
                    val env = minOf(1.0, i / 150.0, (n - 1 - i) / 150.0).coerceAtLeast(0.0)
                    val sample = if (freq > 0.0) sin(2.0 * PI * freq * i / sr) * 0.65 * env else 0.0
                    pcm[cursor + i] = (sample * Short.MAX_VALUE).toInt().toShort()
                }
                cursor += n
            }
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sr)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            activeToneTrack = track
            track.write(pcm, 0, pcm.size)
            track.play()
            val waitMs = sequence.sumOf { it.second }.coerceAtMost(15_000L)
            delay(waitMs + 150L)
            if (activeToneTrack === track) {
                runCatching { track.stop(); track.release() }
                activeToneTrack = null
            }
        }
        return "Playing tone (${sequence.size} note(s), ${(sequence.sumOf { it.second } / 1000.0)}s)."
    }

    private fun stopAllAlerts(context: Context): String {
        ringAutoStopJob?.cancel(); ringAutoStopJob = null
        runCatching { activeRingtone?.stop() }; activeRingtone = null
        torchPatternJob?.cancel(); torchPatternJob = null
        runCatching {
            val cm = context.getSystemService(CameraManager::class.java)
            cm?.cameraIdList?.forEach { id ->
                if (cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true) {
                    cm.setTorchMode(id, false)
                }
            }
            isTorchCurrentlyOn = false
        }
        vibrateStopJob?.cancel(); vibrateStopJob = null
        runCatching { getVibrator(context)?.cancel() }
        toneJob?.cancel(); toneJob = null
        runCatching { activeToneTrack?.stop(); activeToneTrack?.release() }; activeToneTrack = null
        runCatching { ttsInstance?.stop() }
        triggerShallowFindNotification(context, "stop")
        return "Stopped all active sound, vibration, flashlight, TTS, and notification alerts."
    }

    private fun uploadImageForOcr(context: Context, bytes: ByteArray, filename: String, mime: String): String {
        val ws = WorkerSettings(context)
        val token = ws.accountToken ?: return "Image captured (${bytes.size / 1024} KB), but Worker has no account token to upload for OCR."
        val base = ws.serverUrl.trimEnd('/')
        return runCatching {
            val payload = JSONObject().apply {
                put("dataBase64", Base64.encodeToString(bytes, Base64.NO_WRAP))
                put("filename", filename)
                put("mime", mime)
                put("ocr", true)
            }
            val conn = (URL("$base/ai/uploads").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("X-Device-Id", ws.deviceId)
                setRequestProperty("X-Device-Name", ws.deviceAlias)
            }
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code in 200..299) {
                val resp = JSONObject(BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() })
                val upId = resp.optString("id", filename)
                val ocr = resp.optString("ocrText", "").trim()
                if (ocr.isNotEmpty()) {
                    "Captured ($upId, ${bytes.size / 1024} KB).\nReadable text on image (OCR):\n$ocr"
                } else {
                    "Captured ($upId, ${bytes.size / 1024} KB). No readable text detected by OCR."
                }
            } else {
                "Captured (${bytes.size / 1024} KB), upload returned HTTP $code."
            }
        }.getOrElse { "Captured (${bytes.size / 1024} KB), upload failed: ${it.message}" }
    }

    private suspend fun takeAccessibilityScreenshot(context: Context): String {
        val acc = WorkerAccessibilityService.instance ?: return accessibilityMissingMsg()
        val bytes = acc.captureJpegBytes()
            ?: return "Screenshot failed (ensure Accessibility 'canTakeScreenshot' is granted and display is unlocked)."
        return uploadImageForOcr(context, bytes, "screen-${Build.MODEL.replace(" ", "_")}.jpg", "image/jpeg")
    }

    @SuppressLint("MissingPermission")
    private suspend fun capturePhoto(context: Context, arg: String): String {
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            return "Camera permission (CAMERA) is not granted to ShallowFind."
        }
        val cm = context.getSystemService(CameraManager::class.java) ?: return "CameraManager unavailable."
        val wantFront = arg.trim().lowercase().let { it.contains("front") || it.contains("selfie") }
        val targetFacing = if (wantFront) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
        val cameraId = runCatching {
            cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == targetFacing
            } ?: cm.cameraIdList.firstOrNull()
        }.getOrNull() ?: return "No camera found on this device."

        val ht = HandlerThread("WorkerCam").apply { start() }
        val handler = Handler(ht.looper)
        val executor = Executors.newSingleThreadExecutor()
        var reader: ImageReader? = null
        var camera: CameraDevice? = null
        return try {
            val jpegDeferred = CompletableDeferred<ByteArray?>()
            reader = ImageReader.newInstance(1280, 960, ImageFormat.JPEG, 1).apply {
                setOnImageAvailableListener({ r ->
                    val img = r.acquireLatestImage()
                    if (img != null) {
                        val buf = img.planes[0].buffer
                        val bytes = ByteArray(buf.remaining())
                        buf.get(bytes)
                        img.close()
                        jpegDeferred.complete(bytes)
                    }
                }, handler)
            }

            val opened = withTimeoutOrNull(4_000L) {
                suspendCancellableCoroutine<CameraDevice?> { cont ->
                    cm.openCamera(
                        cameraId,
                        executor,
                        object : CameraDevice.StateCallback() {
                            override fun onOpened(cam: CameraDevice) {
                                camera = cam
                                if (cont.isActive) cont.resume(cam) else cam.close()
                            }

                            override fun onDisconnected(cam: CameraDevice) {
                                cam.close()
                                if (cont.isActive) cont.resume(null)
                            }

                            override fun onError(cam: CameraDevice, error: Int) {
                                cam.close()
                                if (cont.isActive) cont.resume(null)
                            }
                        }
                    )
                }
            } ?: return "Could not open ${if (wantFront) "front" else "back"} camera (in use or Android background camera restriction; try with screen unlocked or grant Overlay)."

            val surf = reader.surface
            val session = withTimeoutOrNull(4_000L) {
                suspendCancellableCoroutine<CameraCaptureSession?> { cont ->
                    val cfg = SessionConfiguration(
                        SessionConfiguration.SESSION_REGULAR,
                        listOf(OutputConfiguration(surf)),
                        executor,
                        object : CameraCaptureSession.StateCallback() {
                            override fun onConfigured(s: CameraCaptureSession) {
                                if (cont.isActive) cont.resume(s) else s.close()
                            }

                            override fun onConfigureFailed(s: CameraCaptureSession) {
                                if (cont.isActive) cont.resume(null)
                            }
                        }
                    )
                    opened.createCaptureSession(cfg)
                }
            } ?: return "Camera session configuration failed."

            val req = opened.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                addTarget(surf)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            }.build()
            session.capture(req, null, handler)
            val bytes = withTimeoutOrNull(5_000L) { jpegDeferred.await() }
            runCatching { session.close() }
            if (bytes == null) {
                "Timed out waiting for camera frame."
            } else {
                val facingLabel = if (wantFront) "front" else "back"
                val galleryName = "ShallowFind_${facingLabel}_${System.currentTimeMillis()}.jpg"
                val savedToGallery = saveJpegToGallery(context, bytes, galleryName)
                val uploadRes = uploadImageForOcr(context, bytes, "photo-$facingLabel.jpg", "image/jpeg")
                if (savedToGallery != null) {
                    "Saved photo to Gallery ($savedToGallery, ${bytes.size / 1024} KB). $uploadRes"
                } else {
                    uploadRes
                }
            }
        } catch (t: Throwable) {
            "Camera capture failed: ${t.message ?: t.javaClass.simpleName}"
        } finally {
            runCatching { camera?.close() }
            runCatching { reader?.close() }
            ht.quitSafely()
            executor.shutdownNow()
        }
    }

    private fun resolveNumberFromContactsOrRaw(context: Context, query: String): String {
        val raw = query.trim()
        if (raw.any { it.isDigit() } && raw.count { it.isLetter() } == 0) return raw
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return raw
        }
        val lower = raw.lowercase()
        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                null,
                null,
                null
            )?.use { c ->
                val nIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val pIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (c.moveToNext()) {
                    val name = (if (nIdx >= 0) c.getString(nIdx) else "").orEmpty()
                    val num = (if (pIdx >= 0) c.getString(pIdx) else "").orEmpty()
                    if (name.lowercase().contains(lower) && num.isNotBlank()) return num
                }
            }
        }
        return raw
    }

    @SuppressLint("MissingPermission")
    private fun placeOrDialCall(context: Context, arg: String, directCall: Boolean): String {
        val target = resolveNumberFromContactsOrRaw(context, arg)
        if (target.isEmpty()) return "Provide a phone number or contact name."
        val uri = Uri.parse("tel:${Uri.encode(target)}")
        return if (directCall) {
            if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
                return "CALL_PHONE permission not granted. Opening dialer instead or grant CALL_PHONE in ShallowFind."
            }
            val intent = Intent(Intent.ACTION_CALL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            "Placing call to $target..."
        } else {
            val intent = Intent(Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            "Opened dialer for $target."
        }
    }

    @Suppress("DEPRECATION")
    private fun sendSmsMessage(context: Context, arg: String): String {
        val parts = arg.split("|", limit = 2).map { it.trim() }
        if (parts.size < 2 || parts[0].isEmpty() || parts[1].isEmpty()) {
            return "Use format: '<recipient_name_or_number> | <message text>'."
        }
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            return "SEND_SMS permission is not granted to ShallowFind."
        }
        val dest = resolveNumberFromContactsOrRaw(context, parts[0])
        return runCatching {
            val smsManager = context.getSystemService(SmsManager::class.java) ?: return "SmsManager unavailable."
            val divided = smsManager.divideMessage(parts[1])
            if (divided.size > 1) {
                smsManager.sendMultipartTextMessage(dest, null, divided, null, null)
            } else {
                smsManager.sendTextMessage(dest, null, parts[1], null, null)
            }
            "Sent SMS to $dest: \"${parts[1]}\""
        }.getOrElse { "SMS send failed: ${it.message}" }
    }

    private fun setDeviceTimer(context: Context, arg: String): String {
        val parts = arg.split("|", limit = 2).map { it.trim() }
        val durSec = ((parseDurationMs(parts[0], defaultUnitSeconds = true) ?: 60_000L) / 1000L).toInt().coerceAtLeast(1)
        val label = parts.getOrElse(1) { "" }.ifEmpty { "ShallowFind Timer" }
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, durSec)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            "Set timer for ${durSec}s ($label)."
        }.getOrElse { "Could not set timer: ${it.message}" }
    }

    private fun setDeviceAlarm(context: Context, arg: String): String {
        val parts = arg.split("|", limit = 2).map { it.trim() }
        val m = Regex("""(\d{1,2}):(\d{2})""").find(parts[0]) ?: return "Specify time as HH:MM (e.g. '07:30 | Wake up')."
        val hour = m.groupValues[1].toInt().coerceIn(0, 23)
        val min = m.groupValues[2].toInt().coerceIn(0, 59)
        val label = parts.getOrElse(1) { "" }.ifEmpty { "ShallowFind Alarm" }
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, min)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            String.format(Locale.US, "Set alarm for %02d:%02d (%s).", hour, min, label)
        }.getOrElse { "Could not set alarm: ${it.message}" }
    }

    private fun openMapsNavigation(context: Context, arg: String): String {
        val q = arg.trim()
        if (q.isEmpty()) return "Provide a place or address for Maps."
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(q)}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            "Opened Maps for '$q'."
        }.getOrElse { "Could not open Maps: ${it.message}" }
    }

    private fun openWebSearch(context: Context, arg: String): String {
        val q = arg.trim()
        if (q.isEmpty()) return "Provide a URL or search query."
        val url = if (q.startsWith("http://") || q.startsWith("https://")) q
        else "https://www.google.com/search?q=${URLEncoder.encode(q, "UTF-8")}"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            "Opened browser for '$q'."
        }.getOrElse { "Could not open browser: ${it.message}" }
    }

    private fun addCalendarEvent(context: Context, arg: String): String {
        val parts = arg.split("|").map { it.trim() }
        if (parts.size < 3) return "Use format: 'YYYY-MM-DD HH:MM | duration_min | Title'."
        val dt = runCatching { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).parse(parts[0])?.time }.getOrNull()
            ?: return "Invalid date/time '${parts[0]}'. Use 'YYYY-MM-DD HH:MM'."
        val durMin = parts[1].filter { it.isDigit() }.toLongOrNull()?.coerceIn(5L, 1440L) ?: 60L
        val title = parts[2].ifEmpty { "Event" }
        val endMs = dt + durMin * 60_000L

        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED) {
            var calId: Long? = null
            runCatching {
                context.contentResolver.query(
                    CalendarContract.Calendars.CONTENT_URI,
                    arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.IS_PRIMARY),
                    null, null, null
                )?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getLong(0)
                        if (calId == null || c.getInt(1) == 1) calId = id
                    }
                }
            }
            if (calId != null) {
                val values = ContentValues().apply {
                    put(CalendarContract.Events.CALENDAR_ID, calId)
                    put(CalendarContract.Events.TITLE, title)
                    put(CalendarContract.Events.DTSTART, dt)
                    put(CalendarContract.Events.DTEND, endMs)
                    put(CalendarContract.Events.EVENT_TIMEZONE, Calendar.getInstance().timeZone.id)
                }
                val uri = runCatching { context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values) }.getOrNull()
                if (uri != null) return "Added calendar event '$title' (${parts[0]}, ${durMin}m)."
            }
        }
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, dt)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
            putExtra(CalendarContract.Events.TITLE, title)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            "Opened calendar editor for '$title'."
        }.getOrElse { "Could not create calendar event: ${it.message}" }
    }

    private fun queryPhotos(context: Context, arg: String): String {
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED) {
            return "Photo library permission (READ_MEDIA_IMAGES) is not granted to ShallowFind."
        }
        val filter = arg.trim().lowercase().let { if (it in setOf("", "recent", "all")) "" else it }
        val fmt = SimpleDateFormat("d MMM HH:mm", Locale.UK)
        val rows = mutableListOf<String>()
        runCatching {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(
                    MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
                    MediaStore.Images.Media.DATE_TAKEN,
                    MediaStore.Images.Media.SIZE,
                ),
                null,
                null,
                "${MediaStore.Images.Media.DATE_TAKEN} DESC"
            )?.use { c ->
                val nIdx = c.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
                val bIdx = c.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                val dIdx = c.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
                val sIdx = c.getColumnIndex(MediaStore.Images.Media.SIZE)
                while (c.moveToNext() && rows.size < 20) {
                    val name = if (nIdx >= 0) c.getString(nIdx).orEmpty() else ""
                    val bucket = if (bIdx >= 0) c.getString(bIdx).orEmpty() else ""
                    if (filter.isNotEmpty() && !name.lowercase().contains(filter) && !bucket.lowercase().contains(filter)) continue
                    val dt = if (dIdx >= 0) fmt.format(Date(c.getLong(dIdx))) else ""
                    val kb = if (sIdx >= 0) c.getLong(sIdx) / 1024 else 0L
                    rows.add("- [$dt] $bucket/$name (${kb} KB)")
                }
            }
        }
        return if (rows.isEmpty()) "(no matching photos)" else "Recent Photos:\n" + rows.joinToString("\n")
    }

    private fun queryDownloads(context: Context, arg: String): String {
        val filter = arg.trim().lowercase().let { if (it in setOf("", "list", "recent", "all")) "" else it.removePrefix("search").trim() }
        val fmt = SimpleDateFormat("d MMM HH:mm", Locale.UK)
        val rows = mutableListOf<String>()
        runCatching {
            context.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(
                    MediaStore.Downloads.DISPLAY_NAME,
                    MediaStore.Downloads.MIME_TYPE,
                    MediaStore.Downloads.SIZE,
                    MediaStore.Downloads.DATE_MODIFIED,
                ),
                null,
                null,
                "${MediaStore.Downloads.DATE_MODIFIED} DESC"
            )?.use { c ->
                val nIdx = c.getColumnIndex(MediaStore.Downloads.DISPLAY_NAME)
                val mIdx = c.getColumnIndex(MediaStore.Downloads.MIME_TYPE)
                val sIdx = c.getColumnIndex(MediaStore.Downloads.SIZE)
                val dIdx = c.getColumnIndex(MediaStore.Downloads.DATE_MODIFIED)
                while (c.moveToNext() && rows.size < 25) {
                    val name = if (nIdx >= 0) c.getString(nIdx).orEmpty() else ""
                    if (filter.isNotEmpty() && !name.lowercase().contains(filter)) continue
                    val mime = if (mIdx >= 0) c.getString(mIdx).orEmpty() else ""
                    val kb = if (sIdx >= 0) c.getLong(sIdx) / 1024 else 0L
                    val dt = if (dIdx >= 0) fmt.format(Date(c.getLong(dIdx) * 1000L)) else ""
                    rows.add("- [$dt] $name (${kb} KB, $mime)")
                }
            }
        }
        return if (rows.isEmpty()) "(no matching files in Downloads)" else "Downloads:\n" + rows.joinToString("\n")
    }

    private fun saveJpegToGallery(context: Context, bytes: ByteArray, displayName: String): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return runCatching {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/ShallowFind")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            try {
                resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return null
                val clearPending = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                resolver.update(uri, clearPending, null, null)
                "${Environment.DIRECTORY_PICTURES}/ShallowFind/$displayName"
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
        }.getOrNull()
    }

    private suspend fun executeApiRelay(context: Context, rawArg: String): String {
        val reqObj = runCatching { JSONObject(rawArg) }.getOrNull()
            ?: return JSONObject().put("ok", false).put("error", "Invalid api_relay payload.").toString()
        val req = ChatRequest.parse(rawArg)
            ?: return JSONObject().put("ok", false).put("error", "Missing messages in api_relay payload.").toString()
        val settings = WorkerSettings(context)
        val key = reqObj.optString("api_key", "").trim().ifEmpty { settings.apiKey.orEmpty().trim() }
        if (key.isEmpty()) {
            return JSONObject().put("ok", false).put("error", "No DeepSeek API key configured on this worker.").toString()
        }
        val job = ChatJobs.start(req, key)
            ?: return JSONObject().put("ok", false).put("error", "Worker is busy with too many active requests.").toString()
        val fullText = StringBuilder()
        val fullReasoning = StringBuilder()
        var textCursor = 0
        var reasoningCursor = 0
        val deadline = System.currentTimeMillis() + 140_000L
        while (System.currentTimeMillis() < deadline) {
            val snap = job.snapshot(textCursor, reasoningCursor)
            if (snap.reasoning.isNotEmpty()) fullReasoning.append(snap.reasoning)
            if (snap.text.isNotEmpty()) fullText.append(snap.text)
            textCursor = snap.textLength
            reasoningCursor = snap.reasoningLength
            if (snap.done) {
                return JSONObject().apply {
                    put("ok", snap.error == null)
                    put("text", fullText.toString())
                    if (fullReasoning.isNotEmpty()) put("reasoning", fullReasoning.toString())
                    snap.error?.let { put("error", it) }
                    snap.httpStatus?.let { put("http_status", it) }
                    snap.finishReason?.let { put("finish_reason", it) }
                    put("billable_tokens", snap.billableTokens)
                }.toString()
            }
            delay(50L)
        }
        job.cancel()
        return JSONObject().put("ok", false).put("error", "API relay timed out on worker.").toString()
    }
}
