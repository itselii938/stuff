package com.yilai.ai.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.yilai.ai.MainActivity
import com.yilai.ai.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

/**
 * Posts single or repeating/pattern notifications from ShallowFind (`com.yilai.ai`).
 *
 * Examples supported:
 * - "Reminder | Take the food out of the oven"
 * - "every 5s for 30s | random"
 * - "on 1s, off 5s, repeat 6 | Hey! ; Check your phone ; Still there?"
 * - "stop" / "clear" / "off"
 */
object NotificationScheduler {

    private const val CHANNEL_ID = "shallowfind_assistant_notifications"
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var patternJob: Job? = null
    private val notifIdCounter = AtomicInteger(4000)
    private val postedIds = mutableListOf<Int>()

    private val RANDOM_POOL = listOf(
        "ShallowFind" to "Just checking in.",
        "ShallowFind · Heads up" to "Did you know octopuses have three hearts?",
        "ShallowFind · Reminder" to "Take a quick stretch and drink some water.",
        "ShallowFind · Ping" to "Your scheduled notification pulse is running.",
        "ShallowFind · Thought" to "Honey never spoils. 3,000-year-old honey is still edible.",
        "ShallowFind · Alert" to "Beep boop! Another notification from ShallowFind.",
        "ShallowFind · Update" to "A day on Venus is longer than a year on Venus.",
        "ShallowFind" to "Open ShallowFind to pick up where you left off.",
    )

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "ShallowFind Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifications and alerts triggered by ShallowFind"
                enableVibration(true)
            }
            nm.createNotificationChannel(channel)
        }
    }

    fun hasPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
    }

    fun execute(context: Context, rawSpec: String): String {
        val appCtx = context.applicationContext
        val spec = rawSpec.trim()
        val lower = spec.lowercase()

        if (lower in setOf("stop", "off", "cancel", "clear", "dismiss", "disable")) {
            patternJob?.cancel()
            patternJob = null
            val nm = appCtx.getSystemService(NotificationManager::class.java)
            synchronized(postedIds) {
                postedIds.forEach { id -> nm?.cancel(id) }
                postedIds.clear()
            }
            return "Stopped ShallowFind notification pattern and cleared posted notifications."
        }

        if (!hasPermission(appCtx)) {
            return "Notification permission (POST_NOTIFICATIONS) is not granted to ShallowFind."
        }

        ensureChannel(appCtx)

        // Check if this is a repeating schedule ("every 5s", "repeat 5", "on 1s, off 5s", "for 30s")
        val everyMatch = Regex("""\bevery\s+(\d+(?:\.\d+)?)\s*(ms|s|sec|seconds?|m|min)?""", RegexOption.IGNORE_CASE).find(spec)
        val offMatch = Regex("""\boff\s+(\d+(?:\.\d+)?)\s*(ms|s|sec|seconds?|m|min)?""", RegexOption.IGNORE_CASE).find(spec)
        val forMatch = Regex("""\bfor\s+(\d+(?:\.\d+)?)\s*(ms|s|sec|seconds?|m|min)?""", RegexOption.IGNORE_CASE).find(spec)
        val repeatMatch = Regex("""\b(?:repeat|x|times)\s*(\d+)\b""", RegexOption.IGNORE_CASE).find(spec)

        val intervalMs: Long? = when {
            everyMatch != null -> parseUnitMs(everyMatch.groupValues[1], everyMatch.groupValues[2])
            offMatch != null -> parseUnitMs(offMatch.groupValues[1], offMatch.groupValues[2])
            else -> null
        }

        if (intervalMs != null || repeatMatch != null) {
            val stepMs = (intervalMs ?: 5_000L).coerceIn(1_000L, 300_000L)
            val totalMs = forMatch?.let { parseUnitMs(it.groupValues[1], it.groupValues[2]) }
            val count = repeatMatch?.groupValues?.get(1)?.toIntOrNull()
                ?: if (totalMs != null) (totalMs / stepMs).toInt().coerceIn(1, 30) else 5
            val maxCount = count.coerceIn(1, 30)

            // Extract message payload after "|" if provided
            val payloadPart = if ("|" in spec) spec.substringAfter("|").trim() else ""
            val customMessages = payloadPart.split(";")
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.equals("random", ignoreCase = true) }

            patternJob?.cancel()
            patternJob = scope.launch {
                for (i in 0 until maxCount) {
                    if (!isActive) break
                    val (title, body) = if (customMessages.isNotEmpty()) {
                        val item = customMessages[i % customMessages.size]
                        if (":" in item) {
                            item.substringBefore(":").trim() to item.substringAfter(":").trim()
                        } else {
                            "ShallowFind (${i + 1}/$maxCount)" to item
                        }
                    } else {
                        RANDOM_POOL.random()
                    }
                    postSingle(appCtx, title, body)
                    if (i < maxCount - 1) {
                        delay(stepMs)
                    }
                }
            }
            return "Started ShallowFind notification schedule: $maxCount notification(s) every ${stepMs / 1000.0}s (send 'stop' or 'clear' to cancel)."
        }

        // Single notification: "Title | Body" or just "Body"
        val (title, body) = if ("|" in spec) {
            spec.substringBefore("|").trim().ifEmpty { "ShallowFind" } to spec.substringAfter("|").trim()
        } else if (lower == "random" || spec.isEmpty()) {
            RANDOM_POOL.random()
        } else {
            "ShallowFind" to spec
        }
        postSingle(appCtx, title, body)
        return "Posted notification from ShallowFind: \"$title · $body\""
    }

    private fun postSingle(context: Context, title: String, body: String) {
        com.yilai.stuff.core.stuffPostBannerOrNotify(
            context = context,
            appId = "shallowfind",
            title = title,
            body = body
        ) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return@stuffPostBannerOrNotify
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pi = PendingIntent.getActivity(
                context,
                0,
                launchIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val id = notifIdCounter.incrementAndGet()
            val notif = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_miniapp_shallowfind)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            nm.notify(id, notif)
            synchronized(postedIds) {
                postedIds.add(id)
            }
        }
    }

    private fun parseUnitMs(numStr: String, unitStr: String): Long {
        val n = numStr.toDoubleOrNull() ?: 5.0
        val u = unitStr.lowercase()
        return when {
            u.startsWith("ms") -> n.toLong()
            u.startsWith("m") -> (n * 60_000).toLong()
            else -> (n * 1_000).toLong()
        }
    }
}

class ShallowFindNotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            "com.yilai.ai.ACTION_POST_NOTIFICATION" -> {
                val spec = intent.getStringExtra("spec") ?: return
                NotificationScheduler.execute(context, spec)
            }
            "com.yilai.ai.ACTION_STOP_ALL" -> {
                NotificationScheduler.execute(context, "stop")
            }
        }
    }
}
