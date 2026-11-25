package com.yilai.ai.data

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.NotificationManager
import android.app.SearchManager
import android.bluetooth.BluetoothManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.location.LocationRequest
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.yilai.ai.bluetooth.BleProtocol
import com.yilai.ai.bluetooth.HttpAiClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/**
 * Just-in-time phone data and assistant intents.
 *
 * Each capability names any runtime permission it requires, executes on the appropriate dispatcher
 * without blocking the main thread, and reports a human-readable label for the in-app privacy banner.
 */
object DeviceTools {

    data class Result(val text: String, val permissionLabel: String?)

    /** Phone-side tools executed directly by [DeviceTools.run] (Play-safe base set + Worker-backed directives). */
    val DIRECT_TAGS = listOf(
        "calendar",
        "calendar_add",
        "location",
        "contacts",
        "sms",
        "sms_send",
        "email_send",
        "calls",
        "dial",
        "call_answer",
        "call_reject",
        "photos",
        "app_open",
        "timer",
        "alarm",
        "clipboard_copy",
        "clipboard",
        "maps",
        "web_search",
        "flashlight",
        "vibrate",
        "notify",
        "device_cmd",
        "update_check",
        "update_start",
        "install_worker",
        "open_appstore",
        "download_appstore",
        "open_files",
        "health",
    )

    private val WORKER_ONLY_DIRECT_TAGS = setOf(
        "sms",
        "calls",
        "photos",
        "call_answer",
        "call_reject",
        "update_start",
    )

    /** Base capabilities advertised when AI Worker is absent. */
    val BASE_CLIENT_CAPABILITY_TAGS = DIRECT_TAGS
        .filter { it != "clipboard" && it !in WORKER_ONLY_DIRECT_TAGS } + listOf(
        "camera",
        "screen",
        "worker",
    )

    /** Full client capability list used by tool prompt templates and Worker-enabled sessions. */
    val CLIENT_CAPABILITY_TAGS = DIRECT_TAGS.filter { it != "clipboard" } + listOf(
        "camera",
        "screen",
        "worker",
    )

    @Volatile
    private var torchEnabledState = false

    @Volatile
    var onOfferWorkerSetup: ((featureLabel: String, stores: AppUpdater.StoreAvailability) -> Unit)? = null

    @Volatile
    var onStartAppStoreDownload: ((packageName: String) -> Unit)? = null

    fun requiredPermission(context: Context, tag: String): String? = when (tag.lowercase()) {
        "calendar" -> Manifest.permission.READ_CALENDAR
        "calendar_add" -> Manifest.permission.WRITE_CALENDAR
        "location" -> Manifest.permission.ACCESS_FINE_LOCATION
        "contacts" -> Manifest.permission.READ_CONTACTS
        "notify" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.POST_NOTIFICATIONS else null
        "health" -> HealthTools.requiredPermission(context)
        "camera" -> Manifest.permission.CAMERA
        else -> null
    }

    /**
     * Resolves any runtime permission needed locally by ShallowSeek before running a tool request.
     * Restricted permissions (SMS, Call Log, Call Control, Photos gallery) live in AI Worker.
     */
    fun requiredPermissionForRequest(context: Context, tag: String, argument: String): String? {
        if (!tag.equals("device_cmd", ignoreCase = true)) {
            return requiredPermission(context, tag)
        }
        val parts = argument.split("|").map { it.trim() }
        val (targetDev, rawAction) = when {
            parts.size >= 3 -> parts[0] to parts[1].lowercase()
            parts.size == 2 -> "" to (if (parts[0].isEmpty()) "" else parts[0].lowercase())
            else -> "" to parts.firstOrNull().orEmpty().lowercase()
        }
        if (targetDev.isNotBlank() && !targetDev.equals(Build.MODEL, ignoreCase = true)) {
            return null
        }
        return when (rawAction) {
            "location", "gps", "where" -> Manifest.permission.ACCESS_FINE_LOCATION
            "contacts", "contact" -> Manifest.permission.READ_CONTACTS
            "calendar", "events", "schedule" -> Manifest.permission.READ_CALENDAR
            "calendar_add", "add_event" -> Manifest.permission.WRITE_CALENDAR
            "photo", "camera", "snap" -> Manifest.permission.CAMERA
            "notify", "post_notification", "notification_send" ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.POST_NOTIFICATIONS else null
            else -> null
        }
    }

    fun summarizePermissions(context: Context): BleProtocol.DevicePermissionsPayload {
        val stores = AppUpdater.detectStores(context)
        val checks = linkedMapOf(
            "location" to (isGranted(context, Manifest.permission.ACCESS_FINE_LOCATION) || isGranted(context, Manifest.permission.ACCESS_COARSE_LOCATION)),
            "camera" to isGranted(context, Manifest.permission.CAMERA),
            "calendar_read" to isGranted(context, Manifest.permission.READ_CALENDAR),
            "calendar_write" to isGranted(context, Manifest.permission.WRITE_CALENDAR),
            "contacts" to isGranted(context, Manifest.permission.READ_CONTACTS),
            "notifications" to (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || isGranted(context, Manifest.permission.POST_NOTIFICATIONS)),
            "bluetooth" to isGranted(context, Manifest.permission.BLUETOOTH_CONNECT),
            "activity" to isGranted(context, Manifest.permission.ACTIVITY_RECOGNITION),
        )
        val granted = checks.filterValues { it }.keys.toMutableList()
        if (stores.hasWorker) granted.add("worker_installed")
        return BleProtocol.DevicePermissionsPayload(
            granted = granted,
            missing = checks.filterValues { !it }.keys.toList(),
        )
    }

    fun localCapabilities(context: Context): List<String> {
        val stores = AppUpdater.detectStores(context)
        val base = BASE_CLIENT_CAPABILITY_TAGS.toMutableSet()
        if (stores.hasAppStore) base.add("store_appstore")
        if (stores.hasAppStoreLite) base.add("store_appstore_lite")
        if (stores.hasPlayStore) base.add("store_playstore")
        if (stores.hasWorker) {
            base.add("worker_installed")
            base.addAll(CLIENT_CAPABILITY_TAGS)
            base.addAll(
                listOf(
                    "ping", "permissions", "stats", "network", "sensors",
                    "apps_list", "call_place", "brightness", "screen_timeout", "auto_rotate",
                    "clipboard_get", "clipboard_set", "tone", "stop_all",
                    "photo", "screenshot", "ui_tree", "ui_tap", "ui_type", "ui_scroll",
                    "ui_action", "notification_reply", "notification_action",
                ),
            )
        }
        return base.sorted()
    }

    fun labelFor(tag: String): String = when (tag.lowercase()) {
        "calendar", "calendar_add" -> "Calendar"
        "location" -> "Precise location"
        "contacts" -> "Contacts"
        "sms", "sms_send" -> "Messages"
        "email_send" -> "Email"
        "calls" -> "Call log"
        "dial" -> "Phone dialer"
        "call_answer", "call_reject" -> "Phone calls"
        "photos" -> "Photos"
        "app_open" -> "App control"
        "timer" -> "Timer"
        "alarm" -> "Alarm"
        "clipboard_copy", "clipboard" -> "Phone clipboard"
        "maps" -> "Maps"
        "web_search" -> "Web search"
        "flashlight" -> "Flashlight"
        "vibrate" -> "Vibration"
        "notify" -> "Notifications"
        "device_cmd" -> "Device control"
        "update_check", "update_start" -> "App update"
        "health" -> "Health data"
        "camera" -> "Camera"
        "screen" -> "Screen capture"
        else -> tag.replaceFirstChar { it.uppercase() }
    }

    fun isGranted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    suspend fun run(context: Context, tag: String, argument: String): Result = when (tag.lowercase()) {
        "calendar" -> withContext(Dispatchers.IO) { queryCalendar(context, argument) }
        "calendar_add" -> addCalendarEvent(context, argument)
        "location" -> location(context)
        "contacts" -> withContext(Dispatchers.IO) { contacts(context, argument) }
        "sms" -> withContext(Dispatchers.IO) { recentMessages(context, argument) }
        "sms_send" -> composeSms(context, argument)
        "email_send" -> composeEmail(context, argument)
        "calls" -> withContext(Dispatchers.IO) { recentCalls(context, argument) }
        "dial" -> dialNumber(context, argument)
        "call_answer" -> withContext(Dispatchers.IO) { callControl(context, answer = true) }
        "call_reject" -> withContext(Dispatchers.IO) { callControl(context, answer = false) }
        "photos" -> withContext(Dispatchers.IO) { recentPhotos(context) }
        "app_open" -> withContext(Dispatchers.IO) { openApp(context, argument) }
        "timer" -> setTimer(context, argument)
        "alarm" -> setAlarm(context, argument)
        "clipboard_copy", "clipboard" -> copyToClipboard(context, argument)
        "maps" -> openMaps(context, argument)
        "web_search" -> webSearch(context, argument)
        "flashlight" -> withContext(Dispatchers.IO) { setFlashlight(context, argument) }
        "vibrate" -> withContext(Dispatchers.IO) { vibrate(context, argument) }
        "notify" -> withContext(Dispatchers.IO) {
            Result(NotificationScheduler.execute(context, argument), "Notifications")
        }
        "device_cmd" -> withContext(Dispatchers.IO) { deviceCmd(context, argument) }
        "update_check" -> withContext(Dispatchers.IO) { updateCheck(context, install = false) }
        "update_start" -> withContext(Dispatchers.IO) { updateCheck(context, install = true) }
        "install_worker" -> withContext(Dispatchers.IO) { promptWorkerInstall(context, argument.ifBlank { "AI Worker permissions & tools" }) }
        "open_appstore" -> openStoreAction(context, argument)
        "download_appstore" -> downloadAppStoreAction(context, argument)
        "open_files" -> openFilesAction(context)
        "health" -> Result(HealthTools.stepsToday(context), "Health data")
        else -> Result("(${labelFor(tag)} is not supported on this device)", null)
    }

    // Calendar reading & event creation

    private fun queryCalendar(context: Context, argument: String): Result {
        if (!isGranted(context, Manifest.permission.READ_CALENDAR)) {
            return Result("(calendar permission not granted)", null)
        }
        val arg = argument.trim().lowercase()
        val dayMs = 24 * 60 * 60 * 1000L
        val (start, end, heading) = when {
            arg.contains("tomorrow") -> {
                val s = todayStart() + dayMs
                Triple(s, s + dayMs, "Tomorrow's calendar events")
            }
            arg.contains("week") || arg.contains("upcoming") -> {
                val s = todayStart()
                Triple(s, s + 7 * dayMs, "Upcoming calendar events (next 7 days)")
            }
            else -> {
                val s = todayStart()
                Triple(s, s + dayMs, "Today's calendar events")
            }
        }

        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(start.toString())
            .appendPath(end.toString())
            .build()
        val items = mutableListOf<String>()
        val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val dayFmt = SimpleDateFormat("EEE MMM d", Locale.getDefault())
        val multiDay = end - start > dayMs
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(
                    CalendarContract.Instances.TITLE,
                    CalendarContract.Instances.BEGIN,
                    CalendarContract.Instances.END,
                    CalendarContract.Instances.ALL_DAY
                ),
                null, null, "${CalendarContract.Instances.BEGIN} ASC"
            )?.use { c ->
                while (c.moveToNext() && items.size < 15) {
                    val title = c.getString(0) ?: "(no title)"
                    val begin = c.getLong(1)
                    val finish = c.getLong(2)
                    val allDay = c.getInt(3) == 1
                    val dayPrefix = if (multiDay) "${dayFmt.format(Date(begin))} " else ""
                    val whenStr = if (allDay) "${dayPrefix}all day"
                    else "$dayPrefix${timeFmt.format(Date(begin))}-${timeFmt.format(Date(finish))}"
                    items.add("- $whenStr: $title")
                }
            }
        }
        return if (items.isEmpty()) Result("(no calendar events found for requested range)", "Calendar")
        else Result("$heading:\n" + items.joinToString("\n"), "Calendar")
    }

    /**
     * Format: `YYYY-MM-DD HH:MM | duration_min | title | optional location`
     * Also accepts `title | YYYY-MM-DD HH:MM` or plain `title`.
     */
    private fun addCalendarEvent(context: Context, argument: String): Result {
        val parts = argument.split("|").map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) {
            return Result("(calendar_add needs at least an event title, e.g. 2026-11-05 14:00 | 60 | Dentist)", null)
        }
        val dateFormats = listOf(
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US),
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US),
            SimpleDateFormat("HH:mm", Locale.US),
        )
        fun parseStart(raw: String): Long? {
            for (fmt in dateFormats) {
                fmt.isLenient = false
                val parsed = runCatching { fmt.parse(raw) }.getOrNull() ?: continue
                if (fmt.toPattern() == "HH:mm") {
                    val parsedCal = Calendar.getInstance().apply { time = parsed }
                    val now = Calendar.getInstance()
                    now.set(Calendar.HOUR_OF_DAY, parsedCal.get(Calendar.HOUR_OF_DAY))
                    now.set(Calendar.MINUTE, parsedCal.get(Calendar.MINUTE))
                    now.set(Calendar.SECOND, 0)
                    now.set(Calendar.MILLISECOND, 0)
                    return now.timeInMillis
                }
                return parsed.time
            }
            return null
        }

        val firstAsTime = parseStart(parts[0])
        val startMillis: Long
        val durationMin: Long
        val title: String
        val locationText: String?

        if (firstAsTime != null) {
            startMillis = firstAsTime
            val maybeDur = parts.getOrNull(1)?.filter { it.isDigit() }?.toLongOrNull()
            if (maybeDur != null && parts.size >= 3) {
                durationMin = maybeDur.coerceIn(5, 24 * 60)
                title = parts[2]
                locationText = parts.getOrNull(3)
            } else {
                durationMin = 60L
                title = parts.getOrNull(1) ?: "New Event"
                locationText = parts.getOrNull(2)
            }
        } else {
            title = parts[0]
            startMillis = parts.getOrNull(1)?.let { parseStart(it) }
                ?: (System.currentTimeMillis() + 60 * 60 * 1000L)
            durationMin = parts.getOrNull(2)?.filter { it.isDigit() }?.toLongOrNull()?.coerceIn(5, 24 * 60) ?: 60L
            locationText = parts.getOrNull(3)
        }

        val endMillis = startMillis + durationMin * 60_000L
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
            if (!locationText.isNullOrBlank()) {
                putExtra(CalendarContract.Events.EVENT_LOCATION, locationText)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            Result("Opened calendar event sheet for '$title' ($durationMin min).", "Calendar")
        }.getOrElse {
            Result("(could not open calendar app on this device)", null)
        }
    }

    // Non-blocking real-time location lookup + reverse geocoding

    @SuppressLint("MissingPermission")
    private suspend fun location(context: Context): Result = withContext(Dispatchers.IO) {
        if (!isGranted(context, Manifest.permission.ACCESS_FINE_LOCATION) &&
            !isGranted(context, Manifest.permission.ACCESS_COARSE_LOCATION)
        ) {
            // If ShallowSeek doesn't have permission yet, try AI-worker if installed
            val worker = WorkerBridge(context)
            if (worker.isInstalled()) {
                val res = worker.runCommand("location", "")
                if (res.ok && res.text.isNotBlank()) return@withContext Result(res.text, "Precise location")
            }
            return@withContext Result("(precise location permission not granted)", null)
        }
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return@withContext Result("(location unavailable)", null)

        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                runCatching { lm.isProviderEnabled(LocationManager.FUSED_PROVIDER) }.getOrDefault(false)
            ) {
                add(LocationManager.FUSED_PROVIDER)
            }
            if (runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)) {
                add(LocationManager.GPS_PROVIDER)
            }
            if (runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)) {
                add(LocationManager.NETWORK_PROVIDER)
            }
        }
        if (candidates.isEmpty()) {
            return@withContext Result("(location services are off on this device)", "Precise location")
        }

        // Query all enabled providers in parallel so indoor Fused/Network fixes return in ~1s
        // without waiting 10s for outdoor satellite GPS to time out first, while still triggering
        // Android's status-bar Location Privacy Indicator immediately.
        val signals = mutableListOf<CancellationSignal>()
        val liveFix: Location? = try {
            withTimeoutOrNull(4_000L) {
                val winner = CompletableDeferred<Location>()
                var remaining = candidates.size
                val lock = Any()
                for (provider in candidates) {
                    val signal = CancellationSignal()
                    signals.add(signal)
                    try {
                        val callback = java.util.function.Consumer<Location?> { loc ->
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
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            val quality = if (provider == LocationManager.GPS_PROVIDER) {
                                LocationRequest.QUALITY_HIGH_ACCURACY
                            } else {
                                LocationRequest.QUALITY_BALANCED_POWER_ACCURACY
                            }
                            val req = LocationRequest.Builder(0L)
                                .setQuality(quality)
                                .setMaxUpdates(1)
                                .setDurationMillis(3_800L)
                                .build()
                            lm.getCurrentLocation(provider, req, signal, context.mainExecutor, callback)
                        } else {
                            lm.getCurrentLocation(provider, signal, context.mainExecutor, callback)
                        }
                    } catch (_: Throwable) {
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

        val fresh = liveFix != null
        val fallbackProviders = (candidates + listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        )).distinct()
        val loc = liveFix ?: fallbackProviders.mapNotNull { p ->
            runCatching { lm.getLastKnownLocation(p) }.getOrNull()
        }.maxByOrNull { it.time }

        if (loc == null) {
            val worker = WorkerBridge(context)
            if (worker.isInstalled()) {
                val res = worker.runCommand("location", "")
                if (res.ok && res.text.isNotBlank()) return@withContext Result(res.text, "Precise location")
            }
            return@withContext Result("(no location fix available - location may be disabled)", "Precise location")
        }

        val ageSeconds = ((System.currentTimeMillis() - loc.time) / 1000).coerceAtLeast(0)
        val age = when {
            ageSeconds < 5 -> "live fix just now"
            ageSeconds < 60 -> "${ageSeconds}s old"
            ageSeconds < 3600 -> "${ageSeconds / 60} min old"
            else -> "${ageSeconds / 3600} h old"
        }
        val addressLine = withTimeoutOrNull(2_500L) {
            withContext(Dispatchers.IO) {
                reverseGeocode(context, loc.latitude, loc.longitude)
            }
        }
        val baseText = "Current location: %.6f, %.6f (accuracy %.0fm, %s, provider=%s%s)".format(
            Locale.US,
            loc.latitude,
            loc.longitude,
            loc.accuracy,
            age,
            loc.provider ?: "unknown",
            if (fresh) "" else " - cached",
        )
        Result(
            if (addressLine != null) "$baseText\nAddress: $addressLine" else baseText,
            "Precise location",
        )
    }

    @Suppress("DEPRECATION")
    private fun reverseGeocode(context: Context, lat: Double, lon: Double): String? {
        if (!Geocoder.isPresent()) return null
        return runCatching {
            val geocoder = Geocoder(context, Locale.UK)
            val list = geocoder.getFromLocation(lat, lon, 1)
            val addr = list?.firstOrNull() ?: return@runCatching null
            val fullLine = (0..addr.maxAddressLineIndex)
                .mapNotNull { idx -> addr.getAddressLine(idx)?.takeIf { it.isNotBlank() } }
                .joinToString(", ")
            if (fullLine.isNotBlank()) {
                fullLine
            } else {
                listOfNotNull(
                    addr.featureName,
                    addr.thoroughfare,
                    addr.subLocality,
                    addr.locality,
                    addr.adminArea,
                    addr.countryName,
                ).distinct().joinToString(", ").takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    // Contacts, SMS, Email, Calls, Photos

    private fun contacts(context: Context, argument: String): Result {
        if (!isGranted(context, Manifest.permission.READ_CONTACTS)) {
            return Result("(contacts permission not granted)", null)
        }
        val query = argument.trim().takeIf { it.isNotEmpty() }
        val items = mutableListOf<String>()
        val selection = if (query != null) "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?" else null
        val args = if (query != null) arrayOf("%$query%") else null
        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                selection, args, null
            )?.use { c ->
                while (c.moveToNext() && items.size < 8) {
                    val name = c.getString(0) ?: continue
                    items.add("- $name: ${c.getString(1) ?: ""}")
                }
            }
        }
        return if (items.isEmpty()) Result("(no matching contacts)", "Contacts")
        else Result("Contacts:\n" + items.joinToString("\n"), "Contacts")
    }

    private fun lookupFirstPhoneNumber(context: Context, query: String): String? {
        if (!isGranted(context, Manifest.permission.READ_CONTACTS)) return null
        return runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%${query.trim()}%"),
                null
            )?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.trim() else null
            }
        }.getOrNull()
    }

    private fun workerMissingResult(context: Context, featureLabel: String): Result {
        val stores = AppUpdater.detectStores(context)
        onOfferWorkerSetup?.invoke(featureLabel, stores)
        val guidance = when {
            stores.hasAppStore ->
                "App Store (com.yilai.appstore) is installed. Explain this clearly and offer to open App Store (<open_appstore>full</open_appstore>) so the user can download AI Worker."
            stores.hasAppStoreLite ->
                "App Store Lite (com.yilai.appstore.lite) is installed. Offer to open App Store Lite (<open_appstore>lite</open_appstore>) to install the full App Store, or download full AppStore.apk to Downloads (<download_appstore/>)."
            else ->
                "Neither App Store nor App Store Lite is installed. Offer to download AppStore.apk to their Downloads folder (<download_appstore/>) so they can open Files, install App Store, and then download AI Worker."
        }
        return Result(
            "[WORKER_REQUIRED] $featureLabel requires the AI Worker app because Google Play restricts those permissions on ShallowSeek. $guidance",
            null,
        )
    }

    private fun promptWorkerInstall(context: Context, featureLabel: String): Result {
        val stores = AppUpdater.detectStores(context)
        if (stores.hasWorker) return Result("AI Worker is already installed on this device.", null)
        onOfferWorkerSetup?.invoke(featureLabel, stores)
        val storeOpt = when {
            stores.hasAppStore -> "Open App Store (`<open_appstore>full</open_appstore>`)"
            stores.hasAppStoreLite -> "Open App Store Lite (`<open_appstore>lite</open_appstore>`) or save AppStore.apk to Downloads (`<download_appstore/>`)"
            else -> "save AppStore.apk to Downloads (`<download_appstore/>`)"
        }
        return Result(
            "Shown the AI Worker quick-setup card to the user ($storeOpt). Wait for the user to confirm before invoking <open_appstore> or <download_appstore/>; do not call <install_worker/> again.",
            null,
        )
    }

    private fun openStoreAction(context: Context, argument: String): Result {
        val norm = argument.trim().lowercase()
        val stores = AppUpdater.detectStores(context)
        if (norm in setOf("play", "playstore", "play_store", "google_play")) {
            return if (AppUpdater.openPlayStoreForApp(context)) {
                Result("Opened ShallowSeek on Google Play Store.", "App control")
            } else {
                Result("(Could not open Google Play Store on this device.)", null)
            }
        }
        if (norm == "lite" || (norm.isEmpty() && !stores.hasAppStore && stores.hasAppStoreLite)) {
            if (stores.hasAppStoreLite && AppUpdater.openPackage(context, AppUpdater.APPSTORE_LITE_PACKAGE)) {
                return Result("Opened App Store Lite. You can install the full App Store from there, then download AI Worker.", "App control")
            }
        }
        if (stores.hasAppStore && AppUpdater.openPackage(context, AppUpdater.APPSTORE_PACKAGE)) {
            return Result("Opened App Store. Search or tap AI Worker to install it.", "App control")
        }
        return workerMissingResult(context, "Opening App Store to get AI Worker")
    }

    private fun downloadAppStoreAction(context: Context, argument: String): Result {
        val targetPkg = if (argument.trim().equals("lite", ignoreCase = true)) {
            AppUpdater.APPSTORE_LITE_PACKAGE
        } else {
            AppUpdater.APPSTORE_PACKAGE
        }
        val callback = onStartAppStoreDownload
        return if (callback != null) {
            callback(targetPkg)
            Result("Started downloading AppStore.apk into Downloads. Once saved, open Files and tap it to install App Store, then install AI Worker.", "App update")
        } else {
            Result("(App Store downloader is unavailable right now.)", null)
        }
    }

    private fun openFilesAction(context: Context): Result {
        return if (AppUpdater.openFilesApp(context)) {
            Result("Opened Files / Downloads folder.", "App control")
        } else {
            Result("(Could not open the Files app — open your device's Files -> Downloads folder manually.)", null)
        }
    }

    private fun recentMessages(context: Context, query: String = ""): Result {
        val worker = WorkerBridge(context)
        if (worker.isInstalled()) {
            val res = worker.runCommand("sms", query)
            if (res.ok && res.text.isNotBlank()) return Result(res.text, "Messages")
        }
        return workerMissingResult(context, "Reading SMS messages (READ_SMS)")
    }

    private suspend fun composeSms(context: Context, argument: String): Result {
        val parts = argument.split("|", limit = 2).map { it.trim() }
        val rawRecipient = parts.getOrNull(0).orEmpty()
        val body = parts.getOrNull(1).orEmpty()
        if (rawRecipient.isEmpty() && body.isEmpty()) {
            return Result("(sms_send requires 'recipient | message')", null)
        }
        val resolvedNumber = if (rawRecipient.any { it.isLetter() }) {
            withContext(Dispatchers.IO) { lookupFirstPhoneNumber(context, rawRecipient) } ?: rawRecipient
        } else rawRecipient

        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("smsto:${Uri.encode(resolvedNumber)}")
            if (body.isNotEmpty()) putExtra("sms_body", body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            Result("Opened SMS composer to '$resolvedNumber'.", "Messages")
        }.getOrElse {
            Result("(could not open SMS app on this device)", null)
        }
    }

    private fun composeEmail(context: Context, argument: String): Result {
        val parts = argument.split("|", limit = 3).map { it.trim() }
        val to = parts.getOrNull(0).orEmpty()
        val subject = parts.getOrNull(1).orEmpty()
        val body = parts.getOrNull(2).orEmpty()
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:")
            if (to.contains("@")) putExtra(Intent.EXTRA_EMAIL, arrayOf(to))
            if (subject.isNotEmpty()) putExtra(Intent.EXTRA_SUBJECT, subject)
            if (body.isNotEmpty()) putExtra(Intent.EXTRA_TEXT, body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            Result("Opened email composer${if (to.isNotEmpty()) " to $to" else ""}.", "Email")
        }.getOrElse {
            Result("(could not open an email app on this device)", null)
        }
    }

    private suspend fun dialNumber(context: Context, argument: String): Result {
        val raw = argument.trim()
        if (raw.isEmpty()) {
            val intent = Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching {
                context.startActivity(intent)
                Result("Opened phone dialer.", "Phone dialer")
            }.getOrElse { Result("(could not open dialer)", null) }
        }
        val number = if (raw.any { it.isLetter() }) {
            withContext(Dispatchers.IO) { lookupFirstPhoneNumber(context, raw) }
                ?: return Result("(could not find a phone number for '$raw' in contacts)", null)
        } else raw

        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(number)}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            Result("Opened phone dialer with $number.", "Phone dialer")
        }.getOrElse {
            Result("(could not open phone dialer)", null)
        }
    }

    private fun recentCalls(context: Context, query: String = ""): Result {
        val worker = WorkerBridge(context)
        if (worker.isInstalled()) {
            val res = worker.runCommand("calls", query)
            if (res.ok && res.text.isNotBlank()) return Result(res.text, "Call log")
        }
        return workerMissingResult(context, "Reading call history (READ_CALL_LOG)")
    }

    private fun recentPhotos(context: Context): Result {
        val worker = WorkerBridge(context)
        if (worker.isInstalled()) {
            val res = worker.runCommand("photos", "recent")
            if (res.ok && res.text.isNotBlank()) return Result(res.text, "Photos")
        }
        return workerMissingResult(context, "Browsing recent gallery photos (you can attach photos with + in chat without Worker)")
    }

    // Timer & Alarm intents

    /**
     * Format: `seconds_or_duration | optional label` (e.g. `300 | Pasta`, `10m | Tea`, `1h 30m`).
     */
    private fun setTimer(context: Context, argument: String): Result {
        val parts = argument.split("|", limit = 2).map { it.trim() }
        val durationRaw = parts.getOrNull(0).orEmpty()
        val label = parts.getOrNull(1).orEmpty()
        val seconds = parseDurationSeconds(durationRaw)
            ?: return Result("(could not parse timer duration '$durationRaw'; use seconds like '300' or '5m')", null)

        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            if (label.isNotEmpty()) putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            val pretty = formatSeconds(seconds)
            Result(
                "Set a timer for $pretty${if (label.isNotEmpty()) " ('$label')" else ""}.",
                "Timer"
            )
        } catch (_: SecurityException) {
            openClockFallback(
                context = context,
                showAction = AlarmClock.ACTION_SHOW_TIMERS,
                featureName = "timer ($seconds s)",
                label = "Timer",
            )
        } catch (_: Throwable) {
            openClockFallback(
                context = context,
                showAction = AlarmClock.ACTION_SHOW_TIMERS,
                featureName = "timer ($seconds s)",
                label = "Timer",
            )
        }
    }

    /**
     * Format: `HH:MM | optional label` (supports 24h `07:30` or 12h `7:30 am`).
     */
    private fun setAlarm(context: Context, argument: String): Result {
        val parts = argument.split("|", limit = 2).map { it.trim() }
        val timeRaw = parts.getOrNull(0).orEmpty()
        val label = parts.getOrNull(1).orEmpty()
        val (hour, minute) = parseHourMinute(timeRaw)
            ?: return Result("(could not parse alarm time '$timeRaw'; use HH:MM such as '07:30' or '19:45')", null)

        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            if (label.isNotEmpty()) putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val formattedTime = String.format(Locale.US, "%02d:%02d", hour, minute)
        return try {
            context.startActivity(intent)
            Result(
                "Set an alarm for $formattedTime${if (label.isNotEmpty()) " ('$label')" else ""}.",
                "Alarm"
            )
        } catch (_: SecurityException) {
            openClockFallback(
                context = context,
                showAction = AlarmClock.ACTION_SHOW_ALARMS,
                featureName = "alarm ($formattedTime)",
                label = "Alarm",
            )
        } catch (_: Throwable) {
            openClockFallback(
                context = context,
                showAction = AlarmClock.ACTION_SHOW_ALARMS,
                featureName = "alarm ($formattedTime)",
                label = "Alarm",
            )
        }
    }

    private fun openClockFallback(
        context: Context,
        showAction: String,
        featureName: String,
        label: String,
    ): Result {
        val showIntent = Intent(showAction).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(showIntent) }.isSuccess) {
            return Result(
                "Opened Clock for $featureName (add com.android.alarm.permission.SET_ALARM to AndroidManifest.xml to pre-fill directly).",
                label,
            )
        }
        val clockPackages = listOf(
            "com.sec.android.app.clockpackage",
            "com.google.android.deskclock",
            "com.android.deskclock",
        )
        for (pkg in clockPackages) {
            val launch = context.packageManager.getLaunchIntentForPackage(pkg)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (launch != null && runCatching { context.startActivity(launch) }.isSuccess) {
                return Result(
                    "Opened Clock app for $featureName (direct $label creation requires com.android.alarm.permission.SET_ALARM in AndroidManifest.xml).",
                    label,
                )
            }
        }
        return Result(
            "(could not set $featureName: com.android.alarm.permission.SET_ALARM is required in AndroidManifest.xml or no Clock app is installed)",
            null,
        )
    }

    internal fun parseDurationSeconds(raw: String): Int? {
        val s = raw.trim().lowercase()
        if (s.isEmpty()) return null
        s.toIntOrNull()?.takeIf { it > 0 }?.let { return it }

        if (s.contains(":")) {
            val segs = s.split(":").mapNotNull { it.trim().toIntOrNull() }
            if (segs.size == 2) return (segs[0] * 60 + segs[1]).takeIf { it > 0 }
            if (segs.size == 3) return (segs[0] * 3600 + segs[1] * 60 + segs[2]).takeIf { it > 0 }
        }

        val regex = Regex("""(\d+)\s*(hours?|hrs?|h|minutes?|mins?|m|seconds?|secs?|s)""")
        val matches = regex.findAll(s).toList()
        if (matches.isEmpty()) return null
        var total = 0
        for (m in matches) {
            val amount = m.groupValues[1].toIntOrNull() ?: continue
            val unit = m.groupValues[2]
            total += when {
                unit.startsWith("h") -> amount * 3600
                unit.startsWith("m") -> amount * 60
                else -> amount
            }
        }
        return total.takeIf { it > 0 }
    }

    internal fun parseHourMinute(raw: String): Pair<Int, Int>? {
        val s = raw.trim().lowercase()
        val match = Regex("""^(\d{1,2})(?::(\d{2}))?\s*(am|pm)?$""").find(s) ?: return null
        var hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
        val mer = match.groupValues[3]
        if (minute !in 0..59) return null
        if (mer == "am") {
            if (hour !in 1..12) return null
            if (hour == 12) hour = 0
        } else if (mer == "pm") {
            if (hour !in 1..12) return null
            if (hour != 12) hour += 12
        } else if (hour !in 0..23) {
            return null
        }
        return hour to minute
    }

    private fun formatSeconds(seconds: Int): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return buildList {
            if (h > 0) add("${h}h")
            if (m > 0) add("${m}m")
            if (s > 0 || isEmpty()) add("${s}s")
        }.joinToString(" ")
    }

    // Phone clipboard (copy to phone)

    private suspend fun copyToClipboard(context: Context, argument: String): Result {
        val text = argument.trim()
        if (text.isEmpty()) {
            return Result("(clipboard_copy needs non-empty text to copy)", null)
        }
        return withContext(Dispatchers.Main) {
            val cm = context.getSystemService(ClipboardManager::class.java)
                ?: return@withContext Result("(clipboard service unavailable on this device)", null)
            cm.setPrimaryClip(ClipData.newPlainText("ShallowSeek", text))
            Result("Copied to phone clipboard (${text.length} chars).", "Phone clipboard")
        }
    }

    // Maps, Web Search & Flashlight

    private fun openMaps(context: Context, argument: String): Result {
        val query = argument.trim()
        if (query.isEmpty()) return Result("(maps needs a place, address, or search query)", null)
        val uri = Uri.parse("geo:0,0?q=${Uri.encode(query)}")
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            Result("Opened Maps for '$query'.", "Maps")
        }.getOrElse {
            val webUri = Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode(query)}")
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, webUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                Result("Opened Maps in browser for '$query'.", "Maps")
            }.getOrElse {
                Result("(could not open Maps on this device)", null)
            }
        }
    }

    private fun webSearch(context: Context, argument: String): Result {
        val query = argument.trim()
        if (query.isEmpty()) return Result("(web_search needs a query or URL)", null)
        if (query.startsWith("http://", ignoreCase = true) || query.startsWith("https://", ignoreCase = true)) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(query)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching {
                context.startActivity(intent)
                Result("Opened URL $query.", "Web search")
            }.getOrElse { Result("(could not open URL)", null) }
        }
        val searchIntent = Intent(Intent.ACTION_WEB_SEARCH).apply {
            putExtra(SearchManager.QUERY, query)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(searchIntent)
            Result("Searched the web for '$query'.", "Web search")
        }.getOrElse {
            val fallback = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://www.google.com/search?q=${Uri.encode(query)}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching {
                context.startActivity(fallback)
                Result("Opened browser search for '$query'.", "Web search")
            }.getOrElse { Result("(could not open web browser)", null) }
        }
    }

    private fun setFlashlight(context: Context, argument: String): Result {
        // Delegate to AI-worker first so timed durations ("on for 5s") and patterns ("on 1s, off 0.2s, repeat 10")
        // run reliably in the background daemon with real TorchCallback state tracking.
        val worker = WorkerBridge(context)
        if (worker.isInstalled()) {
            val res = worker.runCommand("flashlight", argument.ifBlank { "toggle" })
            if (res.ok && res.text.isNotBlank()) {
                return Result(res.text, "Flashlight")
            }
        }
        val cm = context.getSystemService(CameraManager::class.java)
            ?: return Result("(camera/torch service unavailable)", null)
        val norm = argument.trim().lowercase()
        if (norm == "status") {
            return Result("Flashlight is ${if (torchEnabledState) "ON" else "OFF"}.", "Flashlight")
        }
        val desired = when (norm) {
            "off", "false", "0", "disable", "stop" -> false
            "toggle" -> !torchEnabledState
            else -> true
        }
        return try {
            val torchCameraId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return Result("(this device has no camera flash)", null)
            cm.setTorchMode(torchCameraId, desired)
            torchEnabledState = desired
            Result("Turned phone flashlight ${if (desired) "on" else "off"}.", "Flashlight")
        } catch (t: Throwable) {
            Result("(could not toggle flashlight: ${t.message ?: t.javaClass.simpleName})", null)
        }
    }

    // Device & App Launching

    private fun openApp(context: Context, argument: String): Result {
        val raw = argument.trim()
        val key = raw.lowercase().replace("-", "_").replace(" ", "_")

        if (key == "home" || key == "homescreen" || key == "launcher") {
            val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(homeIntent) }.isSuccess) {
                return Result("Returned to Home screen.", "App control")
            }
        }

        val systemIntent: Intent? = when (key) {
            "settings", "system_settings" -> Intent(Settings.ACTION_SETTINGS)
            "wifi", "wi_fi", "wifi_settings" -> Intent(Settings.ACTION_WIFI_SETTINGS)
            "bluetooth", "bluetooth_settings" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            "display", "screen", "display_settings" -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
            "sound", "audio", "volume", "sound_settings" -> Intent(Settings.ACTION_SOUND_SETTINGS)
            "battery", "power" -> Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
            "apps", "applications" -> Intent(Settings.ACTION_APPLICATION_SETTINGS)
            "location", "location_settings" -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            "notifications", "notification_settings" -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            "airplane", "airplane_mode" -> Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
            "storage" -> Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
            "nfc" -> Intent(Settings.ACTION_NFC_SETTINGS)
            "dnd", "do_not_disturb" -> Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS)
            "camera" -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            "dialer", "phone" -> Intent(Intent.ACTION_DIAL)
            "messages", "sms" -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING)
            "contacts", "people" -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CONTACTS)
            "calendar" -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR)
            "calculator" -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALCULATOR)
            "email", "mail" -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_EMAIL)
            "maps" -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MAPS)
            "gallery", "photos" -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY)
            "files" -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_FILES)
            "browser", "web" -> Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com"))
            "clock", "alarms" -> Intent(AlarmClock.ACTION_SHOW_ALARMS)
            else -> null
        }

        if (systemIntent != null) {
            systemIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(systemIntent) }.isSuccess) {
                return Result("Opened $raw on the device.", "App control")
            }
        }

        // Known common Android / Samsung packages fallback
        val knownPackages = when (key) {
            "clock", "alarms" -> listOf("com.sec.android.app.clockpackage", "com.google.android.deskclock")
            "calculator" -> listOf("com.sec.android.app.popupcalculator", "com.google.android.calculator")
            "notes", "samsung_notes" -> listOf("com.samsung.android.app.notes", "com.google.android.keep")
            "youtube" -> listOf("com.google.android.youtube")
            "spotify" -> listOf("com.spotify.music")
            "gmail" -> listOf("com.google.android.gm")
            "chrome" -> listOf("com.android.chrome")
            "play_store", "store" -> listOf("com.yilai.appstore", "com.android.vending")
            else -> if (raw.contains(".")) listOf(raw) else emptyList()
        }
        for (pkg in knownPackages) {
            val launch = context.packageManager.getLaunchIntentForPackage(pkg)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (launch != null && runCatching { context.startActivity(launch) }.isSuccess) {
                return Result("Opened $raw on the device.", "App control")
            }
        }

        // Resolve any visible app declared via <queries> (no QUERY_ALL_PACKAGES)
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching { pm.queryIntentActivities(mainIntent, 0) }.getOrNull().orEmpty()
        val lower = raw.lowercase()
        val match = resolved.firstOrNull { it.loadLabel(pm).toString().lowercase() == lower }
            ?: resolved.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(lower) }
            ?: resolved.firstOrNull { it.activityInfo.packageName.lowercase().contains(lower) }
        if (match != null) {
            val pkg = match.activityInfo.packageName
            val label = match.loadLabel(pm).toString()
            val launch = pm.getLaunchIntentForPackage(pkg)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (launch != null && runCatching { context.startActivity(launch) }.isSuccess) {
                return Result("Opened $label ($pkg).", "App control")
            }
        }

        // Delegate full installed app lookup/launch to AI Worker (holds QUERY_ALL_PACKAGES)
        val worker = WorkerBridge(context)
        if (worker.isInstalled()) {
            val res = worker.runCommand("open_app", raw)
            if (res.ok && res.text.isNotBlank()) return Result(res.text, "App control")
            return Result("(could not open '$raw'. Use apps_list to see installed apps.)", null)
        }

        return workerMissingResult(context, "Opening installed app '$raw' by name (QUERY_ALL_PACKAGES)")
    }

    // Call Answer / Call Reject, Vibrate, Device Command Dispatcher, & Update Check

    private fun callControl(context: Context, answer: Boolean): Result {
        val worker = WorkerBridge(context)
        if (worker.isInstalled()) {
            val res = worker.runCommand(if (answer) "call_answer" else "call_reject", "")
            if (res.ok && res.text.isNotBlank()) return Result(res.text, "Phone calls")
        }
        return workerMissingResult(context, "Answering or ending phone calls (ANSWER_PHONE_CALLS)")
    }

    private fun vibrate(context: Context, argument: String): Result {
        val worker = WorkerBridge(context)
        if (worker.isInstalled()) {
            val res = worker.runCommand("vibrate", argument)
            if (res.ok && res.text.isNotBlank()) return Result(res.text, "Vibration")
        }
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (vibrator == null || !vibrator.hasVibrator()) {
            return Result("(device does not have a vibrator)", null)
        }
        val norm = argument.trim().lowercase()
        if (norm in setOf("off", "stop", "cancel", "0", "false")) {
            vibrator.cancel()
            return Result("Vibration stopped.", "Vibration")
        }
        val ms = parseDurationSeconds(norm)?.let { it * 1000L }
            ?: norm.removeSuffix("ms").trim().toLongOrNull()
            ?: 400L
        vibrator.vibrate(VibrationEffect.createOneShot(ms.coerceIn(20L, 30_000L), VibrationEffect.DEFAULT_AMPLITUDE))
        return Result("Vibrated for ${ms}ms.", "Vibration")
    }

    /**
     * Executes `<device_cmd action="..." value="..."/>` or `<device_cmd>action | arg</device_cmd>`.
     * Routes `notify` to [NotificationScheduler] so notifications always originate from ShallowSeek (`com.yilai.ai`),
     * and routes background/hardware commands to AI-worker (`com.yilai.ai.worker`) with local fallbacks.
     */
    private suspend fun deviceCmd(context: Context, argument: String): Result {
        val parts = argument.split("|").map { it.trim() }
        val (rawAction, rawArg) = when {
            parts.size >= 3 -> parts[1].lowercase() to parts.drop(2).joinToString("|").trim()
            parts.size == 2 -> {
                if (parts[0].isEmpty()) parts[1].lowercase() to ""
                else parts[0].lowercase() to parts[1]
            }
            else -> parts.firstOrNull().orEmpty().lowercase() to ""
        }
        if (rawAction.isEmpty()) {
            return Result("(device_cmd requires an action, e.g. action=\"vibrate\" or action=\"brightness\")", null)
        }

        // Notifications posted on demand must originate from ShallowSeek (com.yilai.ai)
        if (rawAction == "notify" || rawAction == "post_notification" || rawAction == "notification_send") {
            return Result(NotificationScheduler.execute(context, rawArg), "Notifications")
        }

        if (rawAction == "stop_all" || rawAction == "silence_all" || rawAction == "halt") {
            NotificationScheduler.execute(context, "stop")
            val worker = WorkerBridge(context)
            if (worker.isInstalled()) {
                val res = worker.runCommand("stop_all", "")
                if (res.ok && res.text.isNotBlank()) return Result(res.text, "Device control")
            }
            setFlashlight(context, "off")
            vibrate(context, "off")
            return Result("Stopped local ShallowSeek alerts.", "Device control")
        }

        when (rawAction) {
            "location", "gps", "where" -> return location(context)
            "sms", "messages", "texts", "inbox" -> return recentMessages(context, rawArg)
            "calls", "call_log", "recent_calls" -> return recentCalls(context, rawArg)
            "contacts", "contact" -> return contacts(context, rawArg)
            "calendar", "events", "schedule" -> return queryCalendar(context, rawArg)
            "timer", "countdown" -> return setTimer(context, rawArg)
            "alarm", "set_alarm" -> return setAlarm(context, rawArg)
            "maps", "navigate", "directions" -> return openMaps(context, rawArg)
            "web_search", "search", "browse" -> return webSearch(context, rawArg)
            "calendar_add", "add_event" -> return addCalendarEvent(context, rawArg)
            "photos", "gallery", "images" -> return recentPhotos(context)
            "dial" -> return dialNumber(context, rawArg)
            "update_check" -> return updateCheck(context, install = false)
            "update_start" -> return updateCheck(context, install = true)
            "install_worker" -> return promptWorkerInstall(context, rawArg.ifBlank { "AI Worker permissions & tools" })
            "open_appstore" -> return openStoreAction(context, rawArg)
            "download_appstore" -> return downloadAppStoreAction(context, rawArg)
            "open_files" -> return openFilesAction(context)
        }

        // Delegate to AI-worker first for system/hardware/background actions
        val worker = WorkerBridge(context)
        if (worker.isInstalled()) {
            val res = worker.runCommand(rawAction, rawArg)
            if (res.ok && res.text.isNotBlank()) {
                return Result(res.text, "Device control")
            }
        }

        // Foreground & local API fallbacks when AI Worker is absent or action works natively in ShallowSeek
        return when (rawAction) {
            "ping", "status_ping" -> Result("ShallowSeek online (${Build.MODEL}, Android ${Build.VERSION.RELEASE}).", "Device control")
            "permissions", "perms", "permission_status" -> {
                val audit = summarizePermissions(context)
                Result("Granted (${audit.granted.size}): ${audit.granted.joinToString(", ")}\nMissing (${audit.missing.size}): ${audit.missing.joinToString(", ")}", "Device control")
            }
            "vibrate", "buzz", "haptic" -> vibrate(context, rawArg)
            "flashlight", "torch" -> setFlashlight(context, rawArg)
            "open_app", "app_open", "launch" -> openApp(context, rawArg)
            "call_answer", "answer_call", "answer" -> callControl(context, answer = true)
            "call_reject", "reject_call", "end_call", "hangup" -> callControl(context, answer = false)
            "call_place", "make_call" -> dialNumber(context, rawArg)
            "sms_send", "send_sms", "text_send" -> composeSms(context, rawArg)
            "clipboard_set", "clipboard_copy", "clipboard" -> copyToClipboard(context, rawArg)
            "clipboard_get", "paste" -> localReadClipboard(context)
            "brightness", "screen_brightness" -> localBrightness(context, rawArg)
            "media", "music", "playback" -> localMedia(context, rawArg)
            "wifi", "wi-fi" -> localWifi(context, rawArg)
            "battery", "battery_status" -> localBattery(context)
            "stats", "system_stats", "status" -> localStats(context)
            "network", "wifi_info", "net" -> localNetwork(context)
            "volume", "sound", "audio" -> localVolume(context, rawArg)
            "dnd", "do_not_disturb" -> localDnd(context, rawArg)
            "screen_timeout", "display_timeout" -> localScreenTimeout(context, rawArg)
            "auto_rotate", "rotation", "rotate" -> localAutoRotate(context, rawArg)
            "apps_list", "apps", "installed_apps" -> localAppsList(context)
            else -> workerMissingResult(context, "Device command '$rawAction'")
        }
    }

    private suspend fun localReadClipboard(context: Context): Result = withContext(Dispatchers.Main) {
        val cm = context.getSystemService(ClipboardManager::class.java)
            ?: return@withContext Result("(Clipboard service unavailable)", null)
        val clip = cm.primaryClip
        val txt = if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        } else ""
        if (txt.isEmpty()) Result("(Phone clipboard is empty or ShallowSeek lacks focus)", "Phone clipboard")
        else Result("Phone clipboard (${txt.length} chars):\n${txt.take(4000)}", "Phone clipboard")
    }

    private fun localBattery(context: Context): Result {
        val bm = context.getSystemService(BatteryManager::class.java)
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            ?: intent?.let { (it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100) / it.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1) }
            ?: -1
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val tempC = (intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0
        return Result("Battery: $level% (${if (charging) "Charging" else "Discharging"}, ${tempC}C).", "Device control")
    }

    private fun localStats(context: Context): Result {
        val stat = StatFs(Environment.getDataDirectory().path)
        val freeGb = (stat.availableBlocksLong * stat.blockSizeLong) / (1024.0 * 1024 * 1024)
        val totalGb = (stat.blockCountLong * stat.blockSizeLong) / (1024.0 * 1024 * 1024)
        val am = context.getSystemService(ActivityManager::class.java)
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val freeRamGb = memInfo.availMem / (1024.0 * 1024 * 1024)
        val totalRamGb = memInfo.totalMem / (1024.0 * 1024 * 1024)
        val upHrs = SystemClock.elapsedRealtime() / 3_600_000
        val upMin = (SystemClock.elapsedRealtime() / 60_000) % 60
        return Result(
            String.format(Locale.US, "RAM: %.1f/%.1f GB free | Storage: %.1f/%.1f GB free | Uptime: %dh %dm", freeRamGb, totalRamGb, freeGb, totalGb, upHrs, upMin),
            "Device control"
        )
    }

    private fun localNetwork(context: Context): Result {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return Result("(ConnectivityManager unavailable)", null)
        val net = cm.activeNetwork
        val caps = net?.let { cm.getNetworkCapabilities(it) }
        val links = net?.let { cm.getLinkProperties(it) }
        val ips = links?.linkAddresses?.mapNotNull { it.address?.hostAddress }?.joinToString(", ").orEmpty()
        val transports = buildList {
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) add("Wi-Fi")
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true) add("Cellular")
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) add("VPN")
        }.ifEmpty { listOf("Offline") }
        return Result("Transports: ${transports.joinToString(", ")}" + (if (ips.isNotEmpty()) " | IP: $ips" else ""), "Device control")
    }

    private fun localVolume(context: Context, arg: String): Result {
        val am = context.getSystemService(AudioManager::class.java) ?: return Result("(AudioManager unavailable)", null)
        val lower = arg.trim().lowercase()
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val curPct = ((cur * 100.0) / max).roundToInt()
        if (lower.isEmpty() || lower == "status") {
            return Result("Media volume: $curPct% ($cur/$max).", "Device control")
        }
        val pct = when {
            lower in setOf("mute", "silent", "off") -> 0
            lower in setOf("max", "full") -> 100
            lower.startsWith("up") -> (curPct + 15).coerceIn(0, 100)
            lower.startsWith("down") -> (curPct - 15).coerceIn(0, 100)
            else -> lower.filter { it.isDigit() }.toIntOrNull()?.coerceIn(0, 100) ?: return Result("(invalid volume '$arg')", null)
        }
        val target = ((max * pct) / 100.0).roundToInt().coerceIn(0, max)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        return Result("Media volume set to $pct%.", "Device control")
    }

    private fun localDnd(context: Context, arg: String): Result {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return Result("(NotificationManager unavailable)", null)
        val cur = nm.currentInterruptionFilter
        val norm = arg.trim().lowercase()
        if (norm.isEmpty() || norm == "status") {
            return Result("Do Not Disturb: ${if (cur == NotificationManager.INTERRUPTION_FILTER_ALL) "OFF" else "ON"}.", "Device control")
        }
        if (!nm.isNotificationPolicyAccessGranted) {
            return Result("(DND policy access not granted to ShallowSeek)", null)
        }
        val next = when (norm) {
            "off", "disable", "0", "false" -> NotificationManager.INTERRUPTION_FILTER_ALL
            "toggle" -> if (cur == NotificationManager.INTERRUPTION_FILTER_ALL) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL
            "silent" -> NotificationManager.INTERRUPTION_FILTER_NONE
            "alarms" -> NotificationManager.INTERRUPTION_FILTER_ALARMS
            else -> NotificationManager.INTERRUPTION_FILTER_PRIORITY
        }
        nm.setInterruptionFilter(next)
        return Result("Do Not Disturb updated (${if (next == NotificationManager.INTERRUPTION_FILTER_ALL) "OFF" else "ON"}).", "Device control")
    }

    private fun localScreenTimeout(context: Context, arg: String): Result {
        val norm = arg.trim().lowercase()
        val curMs = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, 30_000)
        if (norm.isEmpty() || norm == "status") return Result("Screen timeout: ${curMs / 1000}s.", "Device control")
        return workerMissingResult(context, "Changing screen timeout (WRITE_SETTINGS)")
    }

    private fun localAutoRotate(context: Context, arg: String): Result {
        val norm = arg.trim().lowercase()
        val cur = Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
        if (norm == "status") return Result("Auto-rotate is ${if (cur) "ON" else "OFF"}.", "Device control")
        return workerMissingResult(context, "Toggling auto-rotate (WRITE_SETTINGS)")
    }

    private fun localAppsList(context: Context): Result =
        workerMissingResult(context, "Listing installed apps (QUERY_ALL_PACKAGES)")

    private fun localBrightness(context: Context, arg: String): Result {
        val cr = context.contentResolver
        val currentRaw = runCatching { Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS) }.getOrDefault(128)
        val currentPct = ((currentRaw / 255.0) * 100.0).toInt().coerceIn(0, 100)
        if (arg.trim().isEmpty() || arg.trim().lowercase() == "status") {
            return Result("Screen brightness: $currentPct% ($currentRaw/255).", "Device control")
        }
        return workerMissingResult(context, "Changing screen brightness (WRITE_SETTINGS)")
    }

    private fun localMedia(context: Context, arg: String): Result {
        val am = context.getSystemService(AudioManager::class.java)
            ?: return Result("(AudioManager unavailable)", null)
        val norm = arg.trim().lowercase().ifEmpty { "status" }
        if (norm == "status") {
            return Result("Music active: ${am.isMusicActive}", "Device control")
        }
        val keyCode = when (norm) {
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "toggle", "play_pause" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            "next", "skip" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "prev", "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> return Result("(unknown media command '$arg')", null)
        }
        val now = android.os.SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
        return Result("Dispatched media '$norm'.", "Device control")
    }

    @Suppress("DEPRECATION")
    private fun localWifi(context: Context, arg: String): Result {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: return Result("(WifiManager unavailable)", null)
        val norm = arg.trim().lowercase().ifEmpty { "status" }
        if (norm == "status") {
            return Result("Wi-Fi is ${if (wm.isWifiEnabled) "ON" else "OFF"}.", "Device control")
        }
        val target = when (norm) {
            "on", "enable", "true", "1" -> true
            "off", "disable", "false", "0" -> false
            "toggle" -> !wm.isWifiEnabled
            else -> return Result("(use on, off, toggle, or status for wifi)", null)
        }
        val ok = runCatching { wm.setWifiEnabled(target) }.getOrDefault(false)
        if (ok || wm.isWifiEnabled == target) {
            return Result("Wi-Fi turned ${if (target) "ON" else "OFF"}.", "Device control")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                context.startActivity(Intent(Settings.Panel.ACTION_WIFI).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            return Result("Opened Wi-Fi panel to switch Wi-Fi ${if (target) "ON" else "OFF"}.", "Device control")
        }
        return Result("(could not toggle Wi-Fi)", null)
    }

    @Volatile
    var onStartInAppUpdates: ((List<AppUpdater.AvailableAppUpdate>) -> Unit)? = null

    private suspend fun updateCheck(context: Context, install: Boolean): Result = withContext(Dispatchers.IO) {
        val ssInstalled = AppUpdater.installedVersion(context, AppUpdater.SHALLOWSEEK_PACKAGE)
        val workerInstalled = AppUpdater.installedVersion(context, AppUpdater.WORKER_PACKAGE)
        val repo = SettingsRepository(context)
        val base = AppUpdater.normalizeBaseUrl(repo.updateBaseUrl.firstOrNull())

        val ssUpdate = ssInstalled?.let { runCatching { AppUpdater.checkUpdate(base, it) }.getOrNull() }
        val workerUpdate = workerInstalled?.let { runCatching { AppUpdater.checkUpdate(base, it) }.getOrNull() }

        val updates = listOfNotNull(workerUpdate, ssUpdate)
        if (updates.isEmpty()) {
            val ssStr = ssInstalled?.let { "ShallowSeek v${it.versionName}" } ?: "ShallowSeek"
            val wStr = workerInstalled?.let { ", AI Worker v${it.versionName}" } ?: ""
            return@withContext Result(
                "Up to date ($ssStr$wStr) via $base.",
                "App update",
            )
        }

        val summary = updates.joinToString("; ") { u ->
            "${u.displayName} v${u.versionName} (installed v${u.installedVersionName})"
        }
        if (!install) {
            return@withContext Result("Updates available: $summary.", "App update")
        }

        val stores = AppUpdater.detectStores(context)
        if (!stores.hasWorker) {
            onOfferWorkerSetup?.invoke("Installing app updates ($summary)", stores)
            val fallbackHint = when {
                stores.hasAppStore -> "App Store is installed (<open_appstore>full</open_appstore>)"
                stores.hasAppStoreLite -> "App Store Lite is installed (<open_appstore>lite</open_appstore>)"
                else -> "save AppStore.apk to Downloads (<download_appstore/>) or open Play Store (<open_appstore>play</open_appstore>)"
            }
            return@withContext Result(
                "[WORKER_REQUIRED] Updates available ($summary), and in-app APK installing uses AI Worker (REQUEST_INSTALL_PACKAGES). Options: $fallbackHint.",
                null,
            )
        }

        val callback = onStartInAppUpdates
        if (callback != null) {
            callback(updates)
            return@withContext Result("Started update via AI Worker for: $summary.", "App update")
        }
        return@withContext Result("Updates available: $summary. Open Settings -> App updates to install via AI Worker.", "App update")
    }

    private fun todayStart(): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }
}
