package com.yilai.ai.worker

import android.app.Notification
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.yilai.stuff.core.StuffNotificationItem
import com.yilai.stuff.core.StuffNotificationStore
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Listens to incoming status bar notifications and provides active MediaSession access:
 * - Captures recent incoming notifications in a ring buffer so AI can read/summarize them
 * - Allows dismissing/clearing notifications on command
 * - Reads active media playback metadata (title, artist, album, playback state) and controls media sessions
 */
class WorkerNotificationListenerService : NotificationListenerService() {

    data class CapturedNotification(
        val key: String,
        val packageName: String,
        val appLabel: String,
        val title: String,
        val text: String,
        val postTime: Long,
        val isClearable: Boolean,
        val supportsReply: Boolean = false,
        val actionLabels: List<String> = emptyList(),
    )

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        refreshActiveSnapshot()
        mirrorToNotificationCenter()
    }

    override fun onCreate() {
        super.onCreate()
        val filter = android.content.IntentFilter().apply {
            addAction(StuffNotificationStore.ACTION_CANCEL_EXTERNAL_NOTIF)
            addAction(StuffNotificationStore.ACTION_CLEAR_EXTERNAL_NOTIFS)
        }
        runCatching { registerReceiver(centerReceiver, filter, Context.RECEIVER_NOT_EXPORTED) }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(centerReceiver) }
        super.onDestroy()
    }

    private val centerReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                StuffNotificationStore.ACTION_CANCEL_EXTERNAL_NOTIF -> {
                    val key = intent.getStringExtra(StuffNotificationStore.EXTRA_KEY) ?: return
                    runCatching { cancelNotification(key) }
                }
                StuffNotificationStore.ACTION_CLEAR_EXTERNAL_NOTIFS -> {
                    runCatching { cancelAllNotifications() }
                }
            }
        }
    }

    /**
     * One listener serves the whole product, so it also feeds the launcher's notification centre.
     * The store is file backed and announces changes with a broadcast, so this works from the
     * worker process.
     */
    private fun mirrorToNotificationCenter() {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        val pm = packageManager
        val items = active.mapNotNull { sbn ->
            if (sbn.packageName == packageName) return@mapNotNull null
            val notif = sbn.notification ?: return@mapNotNull null
            if ((notif.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return@mapNotNull null
            val extras = notif.extras
            val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            val body = (extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?: extras?.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
            if (title.isBlank() && body.isBlank()) return@mapNotNull null
            val appName = runCatching {
                val ai = pm.getApplicationInfo(sbn.packageName, 0)
                pm.getApplicationLabel(ai).toString()
            }.getOrDefault(sbn.packageName)
            StuffNotificationItem(
                id = sbn.key,
                sourcePackage = sbn.packageName,
                appId = "",
                appName = appName,
                title = title,
                body = body,
                timestampMs = sbn.postTime,
                isExternal = true
            )
        }
        runCatching { StuffNotificationStore.replaceExternalNotifications(this, items) }
    }

    override fun onListenerDisconnected() {
        if (instance === this) {
            instance = null
        }
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val entry = toCaptured(this, sbn) ?: return
        val acts = sbn.notification.actions?.toList().orEmpty()
        if (acts.isNotEmpty()) {
            activeActions[entry.key] = acts
        }
        recordNotification(entry)
        mirrorToNotificationCenter()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val k = sbn?.key
        if (k != null) {
            activeActions.remove(k)
        }
        mirrorToNotificationCenter()
    }

    private fun refreshActiveSnapshot() {
        runCatching {
            val active = activeNotifications ?: return
            for (sbn in active) {
                val entry = toCaptured(this, sbn) ?: continue
                val acts = sbn.notification.actions?.toList().orEmpty()
                if (acts.isNotEmpty()) {
                    activeActions[entry.key] = acts
                }
                recordNotification(entry)
            }
        }
    }

    companion object {
        private const val MAX_HISTORY = 60

        @Volatile
        var instance: WorkerNotificationListenerService? = null
            private set

        private val recentHistory = CopyOnWriteArrayList<CapturedNotification>()
        private val activeActions = ConcurrentHashMap<String, List<Notification.Action>>()

        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ).orEmpty()
            val cn = ComponentName(context, WorkerNotificationListenerService::class.java).flattenToString()
            return flat.split(":").any { it.equals(cn, ignoreCase = true) }
        }

        private fun recordNotification(entry: CapturedNotification) {
            recentHistory.removeAll { it.key == entry.key && it.title == entry.title && it.text == entry.text }
            recentHistory.add(0, entry)
            while (recentHistory.size > MAX_HISTORY) {
                recentHistory.removeAt(recentHistory.size - 1)
            }
        }

        private fun toCaptured(context: Context, sbn: StatusBarNotification): CapturedNotification? {
            if (sbn.packageName == context.packageName) return null
            if (sbn.packageName == "android" || sbn.packageName == "com.android.systemui") {
                // Skip low-level system charging/USB ongoing noise unless it has meaningful text
            }
            val extras = sbn.notification.extras ?: return null
            val title = (extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)
                ?: extras.getCharSequence(Notification.EXTRA_TITLE))?.toString()?.trim().orEmpty()
            val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
            val stdText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
            val body = bigText.ifEmpty { stdText }
            if (title.isEmpty() && body.isEmpty()) return null

            val pm = context.packageManager
            val appLabel = runCatching {
                val appInfo = pm.getApplicationInfo(sbn.packageName, 0)
                pm.getApplicationLabel(appInfo).toString()
            }.getOrDefault(sbn.packageName)

            val actionList = sbn.notification.actions?.toList().orEmpty()
            val canReply = actionList.any { act -> (act.remoteInputs?.isNotEmpty() == true) }
            val labels = actionList.mapNotNull { it.title?.toString()?.trim()?.takeIf { t -> t.isNotEmpty() } }

            return CapturedNotification(
                key = sbn.key ?: "${sbn.packageName}:${sbn.id}",
                packageName = sbn.packageName,
                appLabel = appLabel,
                title = title,
                text = body,
                postTime = sbn.postTime,
                isClearable = sbn.isClearable,
                supportsReply = canReply,
                actionLabels = labels,
            )
        }

        fun readNotifications(context: Context, arg: String): String {
            if (!isEnabled(context)) {
                return "Notification access is not enabled for ShallowFind yet. Enable 'ShallowFind' in Settings -> Notification access."
            }
            val trimmed = arg.trim()
            val lower = trimmed.lowercase()

            // Clear / dismiss support (opposite of reading notifications)
            if (lower == "clear" || lower == "dismiss" || lower == "clear_all" || lower.startsWith("clear:") || lower.startsWith("dismiss:")) {
                val svc = instance ?: return "Notification listener service is not connected right now."
                val targetFilter = lower.substringAfter(":", "").trim()
                return runCatching {
                    val active = svc.activeNotifications?.toList().orEmpty()
                        .filter { it.packageName != context.packageName && it.isClearable }
                    if (targetFilter.isEmpty()) {
                        svc.cancelAllNotifications()
                        recentHistory.clear()
                        "Cleared ${active.size} active notification(s)."
                    } else {
                        var count = 0
                        for (sbn in active) {
                            val cap = toCaptured(context, sbn)
                            val matches = sbn.packageName.lowercase().contains(targetFilter) ||
                                (cap?.appLabel?.lowercase()?.contains(targetFilter) == true) ||
                                (cap?.title?.lowercase()?.contains(targetFilter) == true)
                            if (matches) {
                                svc.cancelNotification(sbn.key)
                                count++
                            }
                        }
                        recentHistory.removeAll {
                            it.packageName.lowercase().contains(targetFilter) ||
                                it.appLabel.lowercase().contains(targetFilter) ||
                                it.title.lowercase().contains(targetFilter)
                        }
                        "Cleared $count notification(s) matching '$targetFilter'."
                    }
                }.getOrElse { "Failed to clear notifications: ${it.message}" }
            }

            val svc = instance
            val activeItems = runCatching {
                svc?.activeNotifications?.mapNotNull { toCaptured(context, it) }.orEmpty()
            }.getOrDefault(emptyList())

            // Merge active notifications with recent ring buffer
            val combined = LinkedHashMap<String, CapturedNotification>()
            for (item in activeItems) {
                combined["${item.packageName}|${item.title}|${item.text}"] = item
            }
            for (item in recentHistory) {
                val k = "${item.packageName}|${item.title}|${item.text}"
                if (!combined.containsKey(k)) {
                    combined[k] = item
                }
            }

            val allList = combined.values.sortedByDescending { it.postTime }
            if (allList.isEmpty()) {
                return "No incoming notifications."
            }

            val countLimit = trimmed.toIntOrNull()?.coerceIn(1, 50) ?: 15
            val queryFilter = if (lower in setOf("", "recent", "list", "all", "unread", "status") || trimmed.toIntOrNull() != null) {
                ""
            } else {
                lower
            }

            val filtered = if (queryFilter.isEmpty()) {
                allList.take(countLimit)
            } else {
                allList.filter {
                    it.appLabel.lowercase().contains(queryFilter) ||
                        it.packageName.lowercase().contains(queryFilter) ||
                        it.title.lowercase().contains(queryFilter) ||
                        it.text.lowercase().contains(queryFilter)
                }.take(countLimit)
            }

            if (filtered.isEmpty()) {
                return "No notifications matching '$trimmed'."
            }

            val now = System.currentTimeMillis()
            val lines = filtered.map { n ->
                val ageSec = ((now - n.postTime) / 1000).coerceAtLeast(0)
                val ageStr = when {
                    ageSec < 60 -> "${ageSec}s ago"
                    ageSec < 3600 -> "${ageSec / 60}m ago"
                    ageSec < 86400 -> "${ageSec / 3600}h ago"
                    else -> "${ageSec / 86400}d ago"
                }
                val titlePart = if (n.title.isNotEmpty()) "${n.title}: " else ""
                val actionHint = when {
                    n.actionLabels.isNotEmpty() -> " [actions: ${n.actionLabels.joinToString(", ")}]"
                    n.supportsReply -> " [reply supported]"
                    else -> ""
                }
                "- [${n.appLabel} · $ageStr] $titlePart${n.text}$actionHint"
            }
            return "Notifications (${filtered.size}):\n" + lines.joinToString("\n")
        }

        fun replyNotification(context: Context, arg: String): String {
            if (!isEnabled(context)) {
                return "Notification access is not enabled for ShallowFind yet. Enable 'ShallowFind' in Settings -> Notification access."
            }
            val svc = instance ?: return "Notification listener is not connected right now."
            val parts = arg.split("|", limit = 2).map { it.trim() }
            if (parts.size < 2 || parts[1].isEmpty()) {
                return "Use format: '<app_or_sender> | <reply text>'."
            }
            val targetQuery = parts[0].lowercase()
            val replyText = parts[1]

            val active = runCatching { svc.activeNotifications?.toList().orEmpty() }.getOrDefault(emptyList())
            val matching = active.sortedByDescending { it.postTime }.firstOrNull { sbn ->
                val cap = toCaptured(context, sbn) ?: return@firstOrNull false
                val hasReply = sbn.notification.actions?.any { it.remoteInputs?.isNotEmpty() == true } == true
                hasReply && (targetQuery.isEmpty() ||
                    cap.key.lowercase() == targetQuery ||
                    cap.appLabel.lowercase().contains(targetQuery) ||
                    cap.packageName.lowercase().contains(targetQuery) ||
                    cap.title.lowercase().contains(targetQuery))
            } ?: return "No active replyable notification matched '${parts[0]}'."

            val replyAction = matching.notification.actions?.firstOrNull { it.remoteInputs?.isNotEmpty() == true }
                ?: return "Matched notification does not expose an inline reply action."
            val remoteInputs = replyAction.remoteInputs ?: return "RemoteInput missing."
            val intent = Intent()
            val bundle = Bundle()
            for (ri in remoteInputs) {
                bundle.putCharSequence(ri.resultKey, replyText)
            }
            RemoteInput.addResultsToIntent(remoteInputs, intent, bundle)
            return runCatching {
                replyAction.actionIntent.send(context, 0, intent)
                val cap = toCaptured(context, matching)
                "Sent inline reply \"$replyText\" to ${cap?.title?.ifEmpty { cap.appLabel } ?: matching.packageName}."
            }.getOrElse { "Failed to send notification reply: ${it.message}" }
        }

        fun triggerNotificationAction(context: Context, arg: String): String {
            if (!isEnabled(context)) {
                return "Notification access is not enabled for ShallowFind yet."
            }
            val svc = instance ?: return "Notification listener is not connected right now."
            val parts = arg.split("|", limit = 2).map { it.trim() }
            val targetQuery = parts[0].lowercase()
            val btnQuery = parts.getOrElse(1) { "" }.lowercase()

            val active = runCatching { svc.activeNotifications?.toList().orEmpty() }.getOrDefault(emptyList())
            val matching = active.sortedByDescending { it.postTime }.firstOrNull { sbn ->
                val cap = toCaptured(context, sbn) ?: return@firstOrNull false
                (sbn.notification.actions?.isNotEmpty() == true) && (targetQuery.isEmpty() ||
                    cap.key.lowercase() == targetQuery ||
                    cap.appLabel.lowercase().contains(targetQuery) ||
                    cap.packageName.lowercase().contains(targetQuery) ||
                    cap.title.lowercase().contains(targetQuery))
            } ?: return "No active notification with actions matched '${parts[0]}'."

            val actions = matching.notification.actions.orEmpty()
            val chosen = if (btnQuery.isEmpty()) {
                actions.firstOrNull { it.actionIntent != null }
            } else {
                actions.firstOrNull { it.title?.toString()?.lowercase()?.contains(btnQuery) == true && it.actionIntent != null }
            } ?: return "No action button matched '${parts.getOrElse(1) { "" }}'. Available: ${actions.mapNotNull { it.title }.joinToString(", ")}"

            return runCatching {
                chosen.actionIntent.send()
                "Triggered notification action '${chosen.title}' on ${matching.packageName}."
            }.getOrElse { "Failed to trigger notification action: ${it.message}" }
        }

        fun getActiveMediaControllers(context: Context): List<MediaController> {
            if (!isEnabled(context)) return emptyList()
            val msm = context.getSystemService(MediaSessionManager::class.java) ?: return emptyList()
            val cn = ComponentName(context, WorkerNotificationListenerService::class.java)
            return runCatching { msm.getActiveSessions(cn) }.getOrDefault(emptyList())
        }

        fun describeMediaSession(context: Context): String? {
            val controllers = getActiveMediaControllers(context)
            val active = controllers.firstOrNull {
                val state = it.playbackState?.state
                state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_PAUSED || state == PlaybackState.STATE_BUFFERING
            } ?: controllers.firstOrNull() ?: return null

            val meta = active.metadata
            val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            val album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM)
            val stateStr = when (active.playbackState?.state) {
                PlaybackState.STATE_PLAYING -> "Playing"
                PlaybackState.STATE_PAUSED -> "Paused"
                PlaybackState.STATE_STOPPED -> "Stopped"
                PlaybackState.STATE_BUFFERING -> "Buffering"
                else -> "Idle"
            }
            val pm = context.packageManager
            val appName = runCatching {
                pm.getApplicationLabel(pm.getApplicationInfo(active.packageName, 0)).toString()
            }.getOrDefault(active.packageName)

            val trackDesc = buildString {
                if (!title.isNullOrBlank()) append(title) else append("Unknown track")
                if (!artist.isNullOrBlank()) append(" — ").append(artist)
                if (!album.isNullOrBlank()) append(" (").append(album).append(")")
            }
            return "[$appName · $stateStr] $trackDesc"
        }
    }
}
