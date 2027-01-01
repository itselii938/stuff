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
    val foregroundService: Boolean = false,
    // Explicit broadcast receiver inside this app (used when the receiver has no intent filter).
    val receiverClass: String? = null,
    // Non-null label turns this action into an inline text input in the live deck.
    val inputLabel: String? = null,
    val inputExtraKey: String? = null,
    val extras: Map<String, String> = emptyMap(),
    // Remove the capsule after this action fires (e.g. reply or mark read).
    val removesCapsule: Boolean = false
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
    val durationMs: Long? = null,
    val positionMs: Long? = null,
    val positionUpdatedAtMs: Long? = null,
    val chronometerBaseMs: Long? = null,
    val chronometerCountDown: Boolean = false,
    val isRunning: Boolean = true,
    val actions: List<StuffCapsuleAction> = emptyList(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

object StuffLiveCapsuleStore {
    const val ACTION_CAPSULES_CHANGED = "com.yilai.stuff.action.CAPSULES_CHANGED"
    private const val FILE_NAME = "stuff_live_capsules.json"
    private const val LOCK_FILE_NAME = "stuff_live_capsules.lock"
    private const val STALE_MS = 6L * 60L * 60L * 1000L
    private const val CHRONO_STALE_MS = 12L * 60L * 60L * 1000L
    private const val RUNNING_COUNTDOWN_GRACE_MS = 10L * 60L * 1000L
    private const val RUNNING_CHRONO_MAX_IDLE_MS = 24L * 60L * 60L * 1000L

    private fun lockFile(context: Context): File = File(context.applicationContext.filesDir, LOCK_FILE_NAME)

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
                    if (isExpired(capsule, now)) continue
                    add(capsule)
                }
            }.sortedWith(
                compareByDescending<StuffLiveCapsule> { it.priority }
                    .thenByDescending { it.updatedAtMs }
            )
        }.getOrDefault(emptyList())
    }

    internal fun isExpired(capsule: StuffLiveCapsule, nowMs: Long): Boolean {
        val age = nowMs - capsule.updatedAtMs
        val base = capsule.chronometerBaseMs
        return if (base != null) {
            if (!capsule.isRunning) {
                age > CHRONO_STALE_MS
            } else if (capsule.chronometerCountDown) {
                nowMs > base + RUNNING_COUNTDOWN_GRACE_MS
            } else {
                age > RUNNING_CHRONO_MAX_IDLE_MS
            }
        } else {
            age > STALE_MS
        }
    }

    @Synchronized
    fun upsert(context: Context, capsule: StuffLiveCapsule) {
        val appCtx = context.applicationContext
        com.yilai.stuff.core.profiles.StuffFileLock.withLock(lockFile(appCtx)) {
            val current = readAll(appCtx).filterNot { it.id == capsule.id }
            val next = (current + capsule.copy(updatedAtMs = System.currentTimeMillis()))
                .sortedWith(
                    compareByDescending<StuffLiveCapsule> { it.priority }
                        .thenByDescending { it.updatedAtMs }
                )
            writeAll(appCtx, next)
        }
        notifyChanged(appCtx)
    }

    @Synchronized
    fun remove(context: Context, capsuleId: String) {
        val appCtx = context.applicationContext
        val changed = com.yilai.stuff.core.profiles.StuffFileLock.withLock(lockFile(appCtx)) {
            val current = readAll(appCtx)
            val next = current.filterNot { it.id == capsuleId }
            if (next.size != current.size) {
                writeAll(appCtx, next)
                true
            } else {
                false
            }
        }
        if (changed) notifyChanged(appCtx)
    }

    @Synchronized
    fun clear(context: Context) {
        val appCtx = context.applicationContext
        com.yilai.stuff.core.profiles.StuffFileLock.withLock(lockFile(appCtx)) {
            writeAll(appCtx, emptyList())
        }
        notifyChanged(appCtx)
    }

    fun invokeAction(context: Context, action: StuffCapsuleAction, inputText: String? = null) {
        val appCtx = context.applicationContext
        val intent = Intent(action.action)
        action.extras.forEach { (k, v) -> intent.putExtra(k, v) }
        if (inputText != null && action.inputExtraKey != null) {
            intent.putExtra(action.inputExtraKey, inputText)
        }
        if (!action.serviceClass.isNullOrBlank()) {
            intent.component = ComponentName(appCtx.packageName, action.serviceClass)
            runCatching {
                if (action.foregroundService) {
                    ContextCompat.startForegroundService(appCtx, intent)
                } else {
                    appCtx.startService(intent)
                }
            }
        } else {
            if (!action.receiverClass.isNullOrBlank()) {
                intent.component = ComponentName(appCtx.packageName, action.receiverClass)
            } else {
                intent.setPackage(appCtx.packageName)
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
            val tmp = File(file.parentFile, "$FILE_NAME.${android.os.Process.myPid()}.tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(file)) {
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
        if (c.durationMs != null) put("durationMs", c.durationMs)
        if (c.positionMs != null) put("positionMs", c.positionMs)
        if (c.positionUpdatedAtMs != null) put("positionUpdatedAtMs", c.positionUpdatedAtMs)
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
                    if (act.receiverClass != null) put("receiverClass", act.receiverClass)
                    if (act.inputLabel != null) put("inputLabel", act.inputLabel)
                    if (act.inputExtraKey != null) put("inputExtraKey", act.inputExtraKey)
                    if (act.extras.isNotEmpty()) {
                        put("extras", JSONObject().apply { act.extras.forEach { (k, v) -> put(k, v) } })
                    }
                    put("removesCapsule", act.removesCapsule)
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
                val extrasObj = a.optJSONObject("extras")
                val extras = buildMap {
                    if (extrasObj != null) {
                        extrasObj.keys().forEach { k -> put(k, extrasObj.optString(k)) }
                    }
                }
                add(
                    StuffCapsuleAction(
                        id = a.optString("id"),
                        label = a.optString("label"),
                        iconKey = a.optString("iconKey"),
                        serviceClass = a.optString("serviceClass").takeIf { it.isNotBlank() },
                        action = a.optString("action"),
                        foregroundService = a.optBoolean("foregroundService", false),
                        receiverClass = a.optString("receiverClass").takeIf { it.isNotBlank() },
                        inputLabel = a.optString("inputLabel").takeIf { it.isNotBlank() },
                        inputExtraKey = a.optString("inputExtraKey").takeIf { it.isNotBlank() },
                        extras = extras,
                        removesCapsule = a.optBoolean("removesCapsule", false)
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
            progress = if (obj.has("progress") && !obj.isNull("progress")) {
                obj.optDouble("progress").takeIf { it.isFinite() }?.toFloat()?.coerceIn(0f, 1f)
            } else {
                null
            },
            durationMs = if (obj.has("durationMs")) obj.optLong("durationMs") else null,
            positionMs = if (obj.has("positionMs")) obj.optLong("positionMs") else null,
            positionUpdatedAtMs = if (obj.has("positionUpdatedAtMs")) obj.optLong("positionUpdatedAtMs") else null,
            chronometerBaseMs = if (obj.has("chronometerBaseMs")) obj.optLong("chronometerBaseMs") else null,
            chronometerCountDown = obj.optBoolean("chronometerCountDown", false),
            isRunning = obj.optBoolean("isRunning", true),
            actions = actions,
            updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis())
        )
    }
}

object StuffLiveCapsuleProgress {
    fun effectivePositionMs(capsule: StuffLiveCapsule, nowMs: Long): Long? {
        val dur = capsule.durationMs?.takeIf { it > 0L } ?: return capsule.positionMs
        val pos = capsule.positionMs ?: return null
        if (!capsule.isRunning) return pos.coerceIn(0L, dur)
        val base = capsule.positionUpdatedAtMs ?: capsule.updatedAtMs
        return (pos + (nowMs - base).coerceAtLeast(0L)).coerceIn(0L, dur)
    }

    fun effectiveProgress(capsule: StuffLiveCapsule, nowMs: Long): Float? {
        val dur = capsule.durationMs?.takeIf { it > 0L }
        if (capsule.chronometerBaseMs != null && capsule.chronometerCountDown && dur != null) {
            val remaining = if (!capsule.isRunning) {
                capsule.chronometerBaseMs.coerceAtLeast(0L)
            } else {
                (capsule.chronometerBaseMs - nowMs).coerceAtLeast(0L)
            }
            return (remaining.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
        }
        val pos = effectivePositionMs(capsule, nowMs)
        if (pos != null && dur != null) {
            return (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
        }
        return capsule.progress?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)
    }

    /**
     * Lifts very dark accent colours (such as Paper Ink #17181A or dark album art) so fills,
     * progress bars and icons stay clearly visible on the pure-black dynamic island surface.
     */
    fun visibleAccentArgb(accentArgb: Long): Long {
        val rgb = accentArgb and 0x00FFFFFFL
        var r = ((rgb shr 16) and 0xFFL).toInt()
        var g = ((rgb shr 8) and 0xFFL).toInt()
        var b = (rgb and 0xFFL).toInt()
        val lum = (0.2126f * r + 0.7152f * g + 0.0722f * b) / 255f
        val minLum = 0.34f
        if (lum < minLum) {
            val targetLum = 0.50f
            val blend = ((targetLum - lum) / (1f - lum)).coerceIn(0f, 0.72f)
            r = (r + ((255 - r) * blend)).toInt().coerceIn(0, 255)
            g = (g + ((255 - g) * blend)).toInt().coerceIn(0, 255)
            b = (b + ((255 - b) * blend)).toInt().coerceIn(0, 255)
        }
        return 0xFF000000L or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
    }
}
