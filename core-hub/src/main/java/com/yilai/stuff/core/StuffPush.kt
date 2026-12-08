package com.yilai.stuff.core

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.yilai.stuff.core.telemetry.StuffTelemetry
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

data class StuffPushMessage(
    val id: String,
    val title: String,
    val body: String,
    val tag: String,
    val at: Long,
    val route: String?,
    val extras: Map<String, String>
)

/**
 * Account-level notifications. Delivery is a worker-side mailbox that this client drains, because
 * Stuff does not use FCM. Closed-app delivery is therefore bounded by WorkManager's 15 minute floor.
 */
object StuffPush {

    const val CHANNEL_ACCOUNT = "stuff_account"
    const val CHANNEL_CONNECTIVITY = "stuff_connectivity"

    const val EXTRA_ROUTE = "stuff.route"
    const val EXTRA_ROUTE_EXTRAS = "stuff.route.extras"

    private const val WORK_PERIODIC = "stuff-push-periodic"
    private const val WORK_NOW = "stuff-push-now"
    private const val ROUTER_CLASS = "com.yilai.stuff.StuffNotificationRouterActivity"
    private const val HUB_CLASS = "com.yilai.stuff.StuffLauncherActivity"
    private const val CONNECTIVITY_NOTIFICATION_ID = 4101

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ACCOUNT, "Stuff account", NotificationManager.IMPORTANCE_DEFAULT)
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_CONNECTIVITY, "Connection status", NotificationManager.IMPORTANCE_LOW)
        )
    }

    fun hasPostPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    suspend fun registerDevice(context: Context): Boolean = withContext(Dispatchers.IO) {
        val state = StuffHubPrefs.refresh(context)
        val token = state.aiSessionToken.trim()
        if (token.isEmpty()) return@withContext false
        if (!state.pushEnabled) return@withContext false
        val deviceId = StuffTelemetry.installId(context)
        val base = state.aiWorkerBaseUrl.trimEnd('/')
        runCatching {
            val payload = JSONObject()
                .put("deviceId", deviceId)
                .put("platform", "android")
                .toString()
                .toByteArray(StandardCharsets.UTF_8)
            val connection = (URL("$base/push/register").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 15_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
                setFixedLengthStreamingMode(payload.size)
            }
            try {
                connection.outputStream.use { it.write(payload) }
                connection.responseCode in 200..299
            } finally {
                connection.disconnect()
            }
        }.getOrDefault(false)
    }

    /** Returns null when the request could not be completed, so callers can retry. */
    suspend fun fetchInbox(context: Context): List<StuffPushMessage>? = withContext(Dispatchers.IO) {
        val state = StuffHubPrefs.refresh(context)
        val token = state.aiSessionToken.trim()
        if (token.isEmpty() || !state.pushEnabled) return@withContext emptyList()
        val deviceId = StuffTelemetry.installId(context)
        val base = state.aiWorkerBaseUrl.trimEnd('/')
        runCatching {
            val connection = (URL("$base/push/inbox?deviceId=$deviceId").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Accept", "application/json")
            }
            try {
                val code = connection.responseCode
                if (code !in 200..299) return@runCatching null
                val raw = connection.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
                val root = JSONObject(raw)
                val array = root.optJSONArray("messages") ?: return@runCatching emptyList<StuffPushMessage>()
                buildList<StuffPushMessage> {
                    for (i in 0 until array.length()) {
                        val item = array.optJSONObject(i) ?: continue
                        val extrasObj = item.optJSONObject("extras")
                        val extras = buildMap {
                            if (extrasObj != null) {
                                for (key in extrasObj.keys()) {
                                    put(key, extrasObj.optString(key))
                                }
                            }
                        }
                        add(
                            StuffPushMessage(
                                id = item.optString("id"),
                                title = item.optString("title"),
                                body = item.optString("body"),
                                tag = item.optString("tag", "stuff"),
                                at = item.optLong("at", 0L),
                                route = item.optString("route").takeIf { it.isNotBlank() },
                                extras = extras
                            )
                        )
                    }
                }
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    suspend fun ack(context: Context, ids: List<String>): Boolean = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext true
        val state = StuffHubPrefs.refresh(context)
        val token = state.aiSessionToken.trim()
        if (token.isEmpty()) return@withContext false
        val base = state.aiWorkerBaseUrl.trimEnd('/')
        runCatching {
            val payload = JSONObject().put("ids", org.json.JSONArray(ids)).toString()
                .toByteArray(StandardCharsets.UTF_8)
            val connection = (URL("$base/push/ack").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 15_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
                setFixedLengthStreamingMode(payload.size)
            }
            try {
                connection.outputStream.use { it.write(payload) }
                connection.responseCode in 200..299
            } finally {
                connection.disconnect()
            }
        }.getOrDefault(false)
    }

    fun post(context: Context, message: StuffPushMessage) {
        ensureChannels(context)
        if (!hasPostPermission(context)) return
        val intent = Intent().apply {
            component = ComponentName(context.packageName, ROUTER_CLASS)
            putExtra(EXTRA_ROUTE, message.route)
            putExtra(EXTRA_ROUTE_EXTRAS, android.os.Bundle().apply {
                message.extras.forEach { (k, v) -> putString(k, v) }
            })
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            context,
            message.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ACCOUNT)
            .setSmallIcon(context.applicationInfo.icon)
            .setContentTitle(message.title)
            .setContentText(message.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message.body))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(pending)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(message.tag, message.id.hashCode(), notification) }
    }

    fun postConnectivityRestored(context: Context) {
        val state = StuffHubPrefs.stateFlow.value
        if (!state.pushEnabled || !state.pushConnectionAlerts) return
        ensureChannels(context)
        if (!hasPostPermission(context)) return
        val intent = Intent().apply {
            component = ComponentName(context.packageName, HUB_CLASS)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            context,
            CONNECTIVITY_NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_CONNECTIVITY)
            .setSmallIcon(context.applicationInfo.icon)
            .setContentTitle("Stuff is back online")
            .setContentText("Connected to the internet. Anything queued will sync now.")
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pending)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(CONNECTIVITY_NOTIFICATION_ID, notification)
        }
    }

    fun schedule(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val periodic = PeriodicWorkRequestBuilder<StuffPushWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_PERIODIC,
            ExistingPeriodicWorkPolicy.KEEP,
            periodic
        )
    }

    fun pollNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<StuffPushWorker>()
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            )
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NOW, ExistingWorkPolicy.REPLACE, request)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_PERIODIC)
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NOW)
    }
}

class StuffPushWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val state = StuffHubPrefs.refresh(context)
        if (!state.pushEnabled || state.aiSessionToken.isBlank()) return Result.success()
        if (!StuffPush.hasPostPermission(context)) return Result.success()
        val messages = StuffPush.fetchInbox(context) ?: return Result.retry()
        if (messages.isEmpty()) return Result.success()
        val delivered = mutableListOf<String>()
        for (message in messages) {
            runCatching { StuffPush.post(context, message) }
            delivered.add(message.id)
        }
        StuffPush.ack(context, delivered)
        return Result.success()
    }
}
