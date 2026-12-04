package com.yilai.stuff.core

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class StuffCapsuleAction(
    val id: String,
    val label: String,
    val iconKey: String,
    val serviceClass: String? = null,
    val action: String,
    val foregroundService: Boolean = false
)

data class StuffLiveCapsule(
    val id: String,
    val appId: String,
    val priority: Int,
    val title: String,
    val subtitle: String = "",
    val badgeText: String = "",
    val iconKey: String = "default",
    val accentArgb: Long = 0xFF4F8BFF,
    val progress: Float? = null,
    val chronometerBaseMs: Long? = null,
    val chronometerCountDown: Boolean = false,
    val isRunning: Boolean = true,
    val actions: List<StuffCapsuleAction> = emptyList(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

object StuffLiveCapsuleStore {
    const val ACTION_CAPSULES_CHANGED = "com.yilai.stuff.action.CAPSULES_CHANGED"
    private const val FILE_NAME = "stuff_live_capsules.json"
    private const val STALE_MS = 6L * 60L * 60L * 1000L

    @Synchronized
    fun readAll(context: Context): List<StuffLiveCapsule> {
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        if (!file.exists()) return emptyList()
        val now = System.currentTimeMillis()
        return runCatching {
            val arr = JSONArray(file.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val capsule = decodeCapsule(obj)
                    if (capsule.chronometerBaseMs == null && now - capsule.updatedAtMs > STALE_MS) {
                        continue
                    }
                    add(capsule)
                }
            }.sortedWith(
                compareByDescending<StuffLiveCapsule> { it.priority }
                    .thenByDescending { it.updatedAtMs }
            )
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun upsert(context: Context, capsule: StuffLiveCapsule) {
        val appCtx = context.applicationContext
        val current = readAll(appCtx).filterNot { it.id == capsule.id }
        val next = (current + capsule.copy(updatedAtMs = System.currentTimeMillis()))
            .sortedWith(
                compareByDescending<StuffLiveCapsule> { it.priority }
                    .thenByDescending { it.updatedAtMs }
            )
        writeAll(appCtx, next)
        notifyChanged(appCtx)
    }

    @Synchronized
    fun remove(context: Context, capsuleId: String) {
        val appCtx = context.applicationContext
        val current = readAll(appCtx)
        val next = current.filterNot { it.id == capsuleId }
        if (next.size != current.size) {
            writeAll(appCtx, next)
            notifyChanged(appCtx)
        }
    }

    @Synchronized
    fun clear(context: Context) {
        val appCtx = context.applicationContext
        writeAll(appCtx, emptyList())
        notifyChanged(appCtx)
    }

    fun invokeAction(context: Context, action: StuffCapsuleAction) {
        val appCtx = context.applicationContext
        if (!action.serviceClass.isNullOrBlank()) {
            val intent = Intent(action.action).apply {
                component = ComponentName(appCtx.packageName, action.serviceClass)
            }
            runCatching {
                if (action.foregroundService) {
                    ContextCompat.startForegroundService(appCtx, intent)
                } else {
                    appCtx.startService(intent)
                }
            }
        } else {
            val intent = Intent(action.action).apply {
                setPackage(appCtx.packageName)
            }
            runCatching { appCtx.sendBroadcast(intent) }
        }
    }

    private fun notifyChanged(context: Context) {
        runCatching {
            val intent = Intent(ACTION_CAPSULES_CHANGED).apply {
                setPackage(context.packageName)
            }
            context.sendBroadcast(intent)
        }
    }

    private fun writeAll(context: Context, capsules: List<StuffLiveCapsule>) {
        runCatching {
            val file = File(context.filesDir, FILE_NAME)
            file.parentFile?.mkdirs()
            val arr = JSONArray()
            capsules.forEach { arr.put(encodeCapsule(it)) }
            val tmp = File(file.parentFile, "$FILE_NAME.tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(file)) {
                file.writeText(arr.toString())
                tmp.delete()
            }
        }
    }

    private fun encodeCapsule(c: StuffLiveCapsule): JSONObject = JSONObject().apply {
        put("id", c.id)
        put("appId", c.appId)
        put("priority", c.priority)
        put("title", c.title)
        put("subtitle", c.subtitle)
        put("badgeText", c.badgeText)
        put("iconKey", c.iconKey)
        put("accentArgb", c.accentArgb)
        if (c.progress != null) put("progress", c.progress.toDouble())
        if (c.chronometerBaseMs != null) put("chronometerBaseMs", c.chronometerBaseMs)
        put("chronometerCountDown", c.chronometerCountDown)
        put("isRunning", c.isRunning)
        put("updatedAtMs", c.updatedAtMs)
        val actArr = JSONArray()
        c.actions.forEach { act ->
            actArr.put(
                JSONObject().apply {
                    put("id", act.id)
                    put("label", act.label)
                    put("iconKey", act.iconKey)
                    if (act.serviceClass != null) put("serviceClass", act.serviceClass)
                    put("action", act.action)
                    put("foregroundService", act.foregroundService)
                }
            )
        }
        put("actions", actArr)
    }

    private fun decodeCapsule(obj: JSONObject): StuffLiveCapsule {
        val actArr = obj.optJSONArray("actions") ?: JSONArray()
        val actions = buildList {
            for (i in 0 until actArr.length()) {
                val a = actArr.optJSONObject(i) ?: continue
                add(
                    StuffCapsuleAction(
                        id = a.optString("id"),
                        label = a.optString("label"),
                        iconKey = a.optString("iconKey"),
                        serviceClass = a.optString("serviceClass").takeIf { it.isNotBlank() },
                        action = a.optString("action"),
                        foregroundService = a.optBoolean("foregroundService", false)
                    )
                )
            }
        }
        return StuffLiveCapsule(
            id = obj.optString("id"),
            appId = obj.optString("appId"),
            priority = obj.optInt("priority", 0),
            title = obj.optString("title"),
            subtitle = obj.optString("subtitle"),
            badgeText = obj.optString("badgeText"),
            iconKey = obj.optString("iconKey", "default"),
            accentArgb = obj.optLong("accentArgb", 0xFF4F8BFF),
            progress = if (obj.has("progress")) obj.optDouble("progress").toFloat() else null,
            chronometerBaseMs = if (obj.has("chronometerBaseMs")) obj.optLong("chronometerBaseMs") else null,
            chronometerCountDown = obj.optBoolean("chronometerCountDown", false),
            isRunning = obj.optBoolean("isRunning", true),
            actions = actions,
            updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis())
        )
    }
}
