package com.yilai.stuff.channel.telemetry

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.StatFs
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.yilai.stuff.core.StuffHubPrefs
import com.yilai.stuff.core.StuffPermissionBroker
import com.yilai.stuff.core.StuffPermissionGroup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.WeekFields
import java.util.UUID

private val Context.telemetryDataStore by preferencesDataStore(name = "stuff_telemetry")
private val CRASH_PREFS = "stuff_telemetry_crashes"

/**
 * Local-first usage telemetry. Everything is written to a throwaway local
 * store, aggregated once a week inside a Friday-night window, uploaded, and
 * then deleted. Nothing leaves the device unless the user opted in.
 */
object StuffTelemetry {

    private const val PREFS_INSTALL_ID = "install_id"
    private const val PREFS_OPT_IN = "opt_in"
    private const val PREFS_PENDING_VERSION = "pending_version"
    private const val PREFS_PENDING_SINCE = "pending_since"
    private const val PREFS_EGGS = "eggs"
    private const val PREFS_LAST_UPLOAD_WEEK = "last_upload_week"
    private const val PREFS_PERM_PREFIX = "perm_"
    private const val PREFS_HIGHEST_VERSION_SEEN = "highest_version_seen"

    private val keyInstallId = stringPreferencesKey(PREFS_INSTALL_ID)
    private val keyOptIn = booleanPreferencesKey(PREFS_OPT_IN)
    private val keyPendingVersion = stringPreferencesKey(PREFS_PENDING_VERSION)
    private val keyPendingSince = stringPreferencesKey("${PREFS_PENDING_SINCE}_at")
    private val keyEggs = stringSetPreferencesKey(PREFS_EGGS)
    private val keyLastWeek = stringPreferencesKey(PREFS_LAST_UPLOAD_WEEK)
    private val keyLastNight = stringPreferencesKey("last_upload_night")
    private val keyHighestVersion = stringPreferencesKey(PREFS_HIGHEST_VERSION_SEEN)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var lastLaunchAppId: String? = null

    @Volatile
    private var lastLaunchAt: Long = 0L

    /** Call once, from Application.onCreate. */
    fun install(context: Context) {
        scope.launch { runCatching { ensureInstallId(context) } }
        runCatching { installCrashHandler(context) }
        runCatching { trackVersionChange(context) }
        runCatching { schedule(context) }
    }

    fun isOptedIn(context: Context): Boolean =
        runBlocking { withTimeoutOrNull(300) { context.telemetryDataStore.data.first() } }
            ?.let { it[keyOptIn] ?: false } ?: false

    suspend fun setOptedIn(context: Context, optedIn: Boolean) {
        context.telemetryDataStore.edit { it[keyOptIn] = optedIn }
        if (optedIn) schedule(context)
    }

    suspend fun installId(context: Context): String = ensureInstallId(context)

    private suspend fun ensureInstallId(context: Context): String {
        val prefs = context.telemetryDataStore.data.first()
        prefs[keyInstallId]?.let { return it }
        val fresh = UUID.randomUUID().toString()
        context.telemetryDataStore.edit { it[keyInstallId] = fresh }
        return fresh
    }

    // ---------------------------------------------------------------- events

    fun recordLaunch(context: Context, appId: String) {
        android.util.Log.d("StuffTelemetry", "recordLaunch $appId")
        lastLaunchAppId = appId
        lastLaunchAt = System.currentTimeMillis()
        insert(context, TelemetryEvent(kind = "launch", appId = appId))
    }

    /**
     * Call when the launcher regains focus, so the time spent inside the last
     * launched mini-app can be attributed to it.
     */
    fun recordReturnFromApp(context: Context) {
        val id = lastLaunchAppId ?: return
        val start = lastLaunchAt
        if (start <= 0L) return
        val elapsed = System.currentTimeMillis() - start
        lastLaunchAppId = null
        lastLaunchAt = 0L
        if (elapsed in 1_000..86_400_000L) {
            insert(context, TelemetryEvent(kind = "foreground", appId = id, longValue = elapsed))
        }
    }

    fun recordPermission(context: Context, group: StuffPermissionGroup, state: String) {
        scope.launch {
            runCatching {
                context.telemetryDataStore.edit {
                    it[stringPreferencesKey("$PREFS_PERM_PREFIX${group.id}")] = state
                }
            }
        }
    }

    fun recordTowerDefenseResult(context: Context, won: Boolean) {
        insert(context, TelemetryEvent(kind = "td", longValue = if (won) 1 else 0))
    }

    /** Returns true when this egg had not been discovered before. */
    fun discoverEgg(context: Context, eggId: String): Boolean {
        var isNew = false
        runCatching {
            runBlocking {
                context.telemetryDataStore.edit { prefs ->
                    val current = prefs[keyEggs] ?: emptySet()
                    if (!current.contains(eggId)) {
                        prefs[keyEggs] = current + eggId
                        isNew = true
                    }
                }
            }
        }
        return isNew
    }

    fun discoveredEggCount(context: Context): Int =
        runBlocking { withTimeoutOrNull(500) { context.telemetryDataStore.data.first()[keyEggs] } }
            ?.size ?: 0

    /** Called when an update is offered, to measure how long people wait. */
    fun noteAvailableVersion(context: Context, version: String) {
        scope.launch {
            runCatching {
                context.telemetryDataStore.edit {
                    it[keyPendingVersion] = version
                    it[keyPendingSince] = System.currentTimeMillis().toString()
                }
            }
        }
    }

    private fun trackVersionChange(context: Context) {
        scope.launch {
            runCatching {
                val current = versionName(context) ?: return@launch
                val prefs = context.telemetryDataStore.data.first()
                val pending = prefs[keyPendingVersion]
                if (pending != null && pending == current) {
                    val since = prefs[stringPreferencesKey("${PREFS_PENDING_SINCE}_at")]?.toLongOrNull()
                    if (since != null) {
                        insert(
                            context,
                            TelemetryEvent(kind = "update_latency", longValue = System.currentTimeMillis() - since)
                        )
                    }
                    context.telemetryDataStore.edit {
                        it.remove(keyPendingVersion)
                        it.remove(stringPreferencesKey("${PREFS_PENDING_SINCE}_at"))
                    }
                }
                context.telemetryDataStore.edit { it[keyHighestVersion] = current }
            }
        }
    }

    // ---------------------------------------------------------------- crashes

    private fun installCrashHandler(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { stashCrash(context, throwable) }
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun stashCrash(context: Context, throwable: Throwable) {
        val prefs = context.getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
        val record = buildString {
            append(throwable.javaClass.simpleName)
            throwable.message?.take(160)?.let { append(": ").append(it) }
            append(" @ ").append(throwable.stackTrace.firstOrNull()?.let { "${it.fileName}:${it.lineNumber}" } ?: "?")
        }
        val existing = prefs.getStringSet("items", emptySet())?.toMutableSet() ?: mutableSetOf()
        existing.add(record)
        val trimmed = existing.toList().takeLast(20).toSet()
        prefs.edit().putStringSet("items", trimmed).apply()
    }

    private fun readCrashes(context: Context): List<String> =
        context.getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
            .getStringSet("items", emptySet())?.toList() ?: emptyList()

    private fun clearCrashes(context: Context) {
        context.getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    // ---------------------------------------------------------------- payload

    internal fun weekKey(now: Long = System.currentTimeMillis()): String {
        val zone = ZoneId.of("Pacific/Auckland")
        val date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val fields = WeekFields.ISO
        return "${date.get(fields.weekBasedYear())}-W${date.get(fields.weekOfWeekBasedYear()).toString().padStart(2, '0')}"
    }

    suspend fun buildReport(context: Context): JSONObject? {
        if (!isOptedIn(context)) return null
        val now = System.currentTimeMillis()
        val since = now - 7L * 24 * 60 * 60 * 1000
        val events = TelemetryDatabase.get(context).dao().since(since)
        val crashes = readCrashes(context)
        if (events.isEmpty() && crashes.isEmpty()) return null
        val prefs = context.telemetryDataStore.data.first()

        val launches = events.filter { it.kind == "launch" }.groupBy { it.appId.orEmpty() }.mapValues { it.value.size }
        val foreground = events.filter { it.kind == "foreground" }.groupBy { it.appId.orEmpty() }
            .mapValues { entry -> entry.value.sumOf { it.longValue } }

        val ranked = launches.entries
            .filter { it.key.isNotBlank() }
            .sortedByDescending { it.value }
            .map { (id, count) ->
                JSONObject().apply {
                    put("id", id)
                    put("launches", count)
                    put("foreground_ms", foreground[id] ?: 0L)
                }
            }

        val top = ranked.take(3)
        val bottom = ranked.reversed().take(3)

        val tdPlays = events.count { it.kind == "td" }
        val tdWins = events.count { it.kind == "td" && it.longValue == 1L }

        val latency = events.lastOrNull { it.kind == "update_latency" }?.longValue

        val report = JSONObject().apply {
            put("install_id", ensureInstallId(context))
            put("week", weekKey(now))
            put("sent_at", now)
            put("version", versionName(context) ?: "unknown")
            put("version_code", versionCode(context))
            put("device", JSONObject().apply {
                put("model", Build.MODEL ?: "unknown")
                put("android", Build.VERSION.RELEASE ?: "unknown")
                put("sdk", Build.VERSION.SDK_INT)
                put("abi", Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown")
                put("ram_mb", totalRamMb(context))
                put("storage_free_gb", freeStorageGb(context))
                put("storage_total_gb", totalStorageGb(context))
            })
            put("permissions", permissionSnapshot(context, prefs))
            put("apps", JSONObject().apply {
                put("top", JSONArray(top))
                put("bottom", JSONArray(bottom))
                put("total_launches", launches.values.sum())
            })
            put("tower_defense", JSONObject().apply {
                put("plays", tdPlays)
                put("wins", tdWins)
            })
            put("eggs", JSONObject().apply {
                put("discovered", (prefs[keyEggs] ?: emptySet()).size)
                put("ids", JSONArray((prefs[keyEggs] ?: emptySet()).sorted()))
            })
            put("crashes", JSONObject().apply {
                put("count", readCrashes(context).size)
                put("messages", JSONArray(readCrashes(context)))
            })
            if (latency != null) put("update_latency_ms", latency)
        }
        return report
    }

    private suspend fun permissionSnapshot(
        context: Context,
        prefs: androidx.datastore.preferences.core.Preferences
    ): JSONObject {
        val out = JSONObject()
        StuffPermissionGroup.entries.forEach { group ->
            val granted = group.androidPermissions.all {
                StuffPermissionBroker.isOsGranted(context, it)
            }
            val asked = prefs[stringPreferencesKey("$PREFS_PERM_PREFIX${group.id}")]
            out.put(
                group.id,
                when {
                    granted -> "granted"
                    asked == "denied" || asked == "asked" -> "denied"
                    else -> "never asked"
                }
            )
        }
        return out
    }

    // ---------------------------------------------------------------- upload

    suspend fun postReport(context: Context, report: JSONObject): Boolean =
        postReportResult(context, report).isSuccess

    /** The build number the running APK reports, not whatever a store listing says. */
    fun installedVersionCode(context: Context): Long = versionCode(context)

    private val uploadClient by lazy {
        okhttp3.OkHttpClient.Builder()
            .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
            .callTimeout(40, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }

    suspend fun postReportResult(context: Context, report: JSONObject): Result<Unit> = withContext(Dispatchers.IO) {
        if (!context.packageName.endsWith(".beta")) {
            return@withContext Result.failure(IllegalStateException("Beta channel only"))
        }
        runCatching {
            val id = ensureInstallId(context)
            val token = context.applicationContext
                .getSharedPreferences("worker_settings", Context.MODE_PRIVATE)
                .getString("account_token", null)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            val body = report.toString()
            val reqBuilder = okhttp3.Request.Builder()
                .url("https://stuff-shallowfind-worker.elicampbell938.workers.dev/ai/telemetry")
                .header("x-stuff-install", id)
                .post(body.toRequestBody("application/json".toMediaType()))
            if (token != null) {
                reqBuilder.header("Authorization", "Bearer $token")
            }
            uploadClient.newCall(reqBuilder.build()).execute().use { res ->
                android.util.Log.d("StuffTelemetry", "post -> ${res.code}")
                if (!res.isSuccessful) {
                    val detail = res.body?.string()?.replace("\n", " ")?.take(240).orEmpty()
                    error("HTTP ${res.code}${if (detail.isNotBlank()) ": $detail" else ""}")
                }
            }
        }.onFailure { android.util.Log.e("StuffTelemetry", "post failed", it) }
    }

    suspend fun lastUploadNight(context: Context): String? =
        runCatching { context.telemetryDataStore.data.first()[keyLastNight] }.getOrNull()

    suspend fun markNightChecked(context: Context, nightKey: String) {
        runCatching {
            context.telemetryDataStore.edit { it[keyLastNight] = nightKey }
        }
    }

    suspend fun markUploaded(context: Context, nightKey: String, newestId: Long?) {
        withContext(Dispatchers.IO) {
            runCatching {
                if (newestId != null) TelemetryDatabase.get(context).dao().deleteUpTo(newestId)
                clearCrashes(context)
                context.telemetryDataStore.edit {
                    it[keyLastNight] = nightKey
                    it[keyLastWeek] = weekKey()
                }
            }
        }
    }

    suspend fun newestEventId(context: Context): Long? = TelemetryDatabase.get(context).dao().newestId()

    fun schedule(context: Context) = StuffTelemetryScheduler.schedule(context)

    internal fun insert(context: Context, event: TelemetryEvent) {
        scope.launch {
            runCatching { TelemetryDatabase.get(context).dao().insert(event) }
                .onSuccess { android.util.Log.d("StuffTelemetry", "inserted ${event.kind}") }
                .onFailure { android.util.Log.e("StuffTelemetry", "insert ${event.kind} failed", it) }
        }
    }

    internal fun versionName(context: Context): String? = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull()

    private fun versionCode(context: Context): Long = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
    }.getOrDefault(0L)

    private fun totalRamMb(context: Context): Long {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.totalMem / (1024 * 1024)
    }

    private fun freeStorageGb(context: Context): Double {
        val stat = StatFs(context.filesDir.path)
        return stat.availableBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
    }

    private fun totalStorageGb(context: Context): Double {
        val stat = StatFs(context.filesDir.path)
        return stat.totalBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
    }
}
