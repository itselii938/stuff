package com.yilai.stuff.core

import android.content.Context
import android.content.Intent
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class StuffNotificationItem(
    val id: String,
    val sourcePackage: String,
    val appId: String,
    val appName: String,
    val title: String,
    val body: String,
    val timestampMs: Long,
    val isExternal: Boolean,
    val deepLinkAction: String? = null,
    val deepLinkData: String? = null
)

object StuffNotificationStore {
    const val ACTION_NOTIFICATIONS_CHANGED = "com.yilai.stuff.action.NOTIFICATIONS_CHANGED"
    const val ACTION_CANCEL_EXTERNAL_NOTIF = "com.yilai.stuff.action.CANCEL_EXTERNAL_NOTIF"
    const val ACTION_CLEAR_EXTERNAL_NOTIFS = "com.yilai.stuff.action.CLEAR_EXTERNAL_NOTIFS"
    const val EXTRA_KEY = "notif_key"

    private const val STUFF_FILE = "stuff_notifications.json"
    private const val EXTERNAL_FILE = "stuff_external_notifications.json"
    private const val MAX_STUFF_ITEMS = 40

    fun hasNotificationAccess(context: Context): Boolean {
        val enabled = runCatching {
            Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
        }.getOrNull().orEmpty()
        return enabled.split(":").any { it.startsWith("${context.packageName}/") || it == context.packageName }
    }

    fun openNotificationAccessSettings(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    @Synchronized
    fun recordStuffNotification(
        context: Context,
        appId: String,
        title: String,
        body: String,
        deepLinkAction: String? = null,
        deepLinkData: String? = null
    ) {
        if (title.isBlank() && body.isBlank()) return
        val appCtx = context.applicationContext
        val appName = MiniAppRegistry.byId(appId)?.name
            ?: appId.replaceFirstChar { it.uppercase() }.ifBlank { "Stuff" }
        val item = StuffNotificationItem(
            id = "stuff_${UUID.randomUUID()}",
            sourcePackage = appCtx.packageName,
            appId = appId,
            appName = appName,
            title = title,
            body = body,
            timestampMs = System.currentTimeMillis(),
            isExternal = false,
            deepLinkAction = deepLinkAction,
            deepLinkData = deepLinkData
        )
        val existing = readFile(File(appCtx.filesDir, STUFF_FILE))
        val updated = (listOf(item) + existing).take(MAX_STUFF_ITEMS)
        writeFile(File(appCtx.filesDir, STUFF_FILE), updated)
        notifyChanged(appCtx)
    }

    @Synchronized
    fun replaceExternalNotifications(context: Context, items: List<StuffNotificationItem>) {
        val appCtx = context.applicationContext
        writeFile(File(appCtx.filesDir, EXTERNAL_FILE), items)
        notifyChanged(appCtx)
    }

    @Synchronized
    fun readAll(context: Context): List<StuffNotificationItem> {
        val appCtx = context.applicationContext
        val stuffItems = readFile(File(appCtx.filesDir, STUFF_FILE))
        val externalItems = if (hasNotificationAccess(appCtx)) {
            readFile(File(appCtx.filesDir, EXTERNAL_FILE))
        } else {
            emptyList()
        }
        return (stuffItems + externalItems).sortedByDescending { it.timestampMs }
    }

    @Synchronized
    fun dismiss(context: Context, item: StuffNotificationItem) {
        val appCtx = context.applicationContext
        if (item.isExternal) {
            val existing = readFile(File(appCtx.filesDir, EXTERNAL_FILE))
            writeFile(File(appCtx.filesDir, EXTERNAL_FILE), existing.filterNot { it.id == item.id })
            runCatching {
                appCtx.sendBroadcast(
                    Intent(ACTION_CANCEL_EXTERNAL_NOTIF).apply {
                        setPackage(appCtx.packageName)
                        putExtra(EXTRA_KEY, item.id)
                    }
                )
            }
        } else {
            val existing = readFile(File(appCtx.filesDir, STUFF_FILE))
            writeFile(File(appCtx.filesDir, STUFF_FILE), existing.filterNot { it.id == item.id })
        }
        notifyChanged(appCtx)
    }

    @Synchronized
    fun clearAll(context: Context) {
        val appCtx = context.applicationContext
        writeFile(File(appCtx.filesDir, STUFF_FILE), emptyList())
        if (hasNotificationAccess(appCtx)) {
            writeFile(File(appCtx.filesDir, EXTERNAL_FILE), emptyList())
            runCatching {
                appCtx.sendBroadcast(
                    Intent(ACTION_CLEAR_EXTERNAL_NOTIFS).apply {
                        setPackage(appCtx.packageName)
                    }
                )
            }
        }
        notifyChanged(appCtx)
    }

    private fun notifyChanged(context: Context) {
        runCatching {
            context.sendBroadcast(
                Intent(ACTION_NOTIFICATIONS_CHANGED).apply {
                    setPackage(context.packageName)
                }
            )
        }
    }

    private fun readFile(file: File): List<StuffNotificationItem> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        StuffNotificationItem(
                            id = o.optString("id"),
                            sourcePackage = o.optString("sourcePackage"),
                            appId = o.optString("appId"),
                            appName = o.optString("appName"),
                            title = o.optString("title"),
                            body = o.optString("body"),
                            timestampMs = o.optLong("timestampMs"),
                            isExternal = o.optBoolean("isExternal", false),
                            deepLinkAction = o.optString("deepLinkAction").takeIf { it.isNotBlank() },
                            deepLinkData = o.optString("deepLinkData").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeFile(file: File, items: List<StuffNotificationItem>) {
        runCatching {
            file.parentFile?.mkdirs()
            val arr = JSONArray()
            items.forEach { n ->
                arr.put(
                    JSONObject().apply {
                        put("id", n.id)
                        put("sourcePackage", n.sourcePackage)
                        put("appId", n.appId)
                        put("appName", n.appName)
                        put("title", n.title)
                        put("body", n.body)
                        put("timestampMs", n.timestampMs)
                        put("isExternal", n.isExternal)
                        if (n.deepLinkAction != null) put("deepLinkAction", n.deepLinkAction)
                        if (n.deepLinkData != null) put("deepLinkData", n.deepLinkData)
                    }
                )
            }
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(file)) {
                file.writeText(arr.toString())
                tmp.delete()
            }
        }
    }
}
