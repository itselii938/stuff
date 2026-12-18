package com.yilai.stuff.core

import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class StuffSuperHubItem(
    val id: String,
    val type: String, // "text" | "image" | "file"
    val title: String,
    val text: String = "",
    val uriString: String? = null,
    val mimeType: String = "text/plain",
    val sourceAppId: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

data class StuffSuperHubHoldEntry(
    val text: String = "",
    val uriString: String? = null,
    val mimeType: String = "text/plain",
    val title: String = "",
    val sourceAppId: String = ""
)

object StuffSuperHubStore {
    const val ACTION_SUPERHUB_CHANGED = "com.yilai.stuff.action.SUPERHUB_CHANGED"
    private const val FILE_NAME = "stuff_superhub.json"
    private const val HOLD_FILE_NAME = "stuff_active_hold.json"
    private const val HOLD_TTL_MS = 15_000L
    private const val MAX_ITEMS = 25

    @Synchronized
    fun beginHold(
        context: Context,
        text: String = "",
        uriString: String? = null,
        mimeType: String = "text/plain",
        title: String = "",
        sourceAppId: String = ""
    ) {
        beginHoldBatch(
            context,
            listOf(StuffSuperHubHoldEntry(text, uriString, mimeType, title, sourceAppId))
        )
    }

    @Synchronized
    fun beginHoldBatch(context: Context, entries: List<StuffSuperHubHoldEntry>) {
        if (entries.isEmpty()) return
        val appCtx = context.applicationContext
        runCatching {
            val file = File(appCtx.filesDir, HOLD_FILE_NAME)
            file.parentFile?.mkdirs()
            val arr = JSONArray()
            entries.forEach { entry ->
                arr.put(JSONObject().apply {
                    put("text", entry.text)
                    if (!entry.uriString.isNullOrBlank()) put("uriString", entry.uriString)
                    put("mimeType", entry.mimeType)
                    put("title", entry.title)
                    put("sourceAppId", entry.sourceAppId)
                })
            }
            val obj = JSONObject().apply {
                put("createdAtMs", System.currentTimeMillis())
                put("items", arr)
            }
            file.writeText(obj.toString())
        }
    }

    @Synchronized
    fun clearHold(context: Context) {
        runCatching {
            File(context.applicationContext.filesDir, HOLD_FILE_NAME).delete()
        }
    }

    @Synchronized
    fun commitHoldToSuperHub(context: Context): Boolean {
        val appCtx = context.applicationContext
        val file = File(appCtx.filesDir, HOLD_FILE_NAME)
        if (!file.exists()) return false
        val obj = runCatching { JSONObject(file.readText()) }.getOrNull() ?: run {
            file.delete()
            return false
        }
        file.delete()
        val created = obj.optLong("createdAtMs", 0L)
        if (System.currentTimeMillis() - created > HOLD_TTL_MS) return false
        val itemsArr = obj.optJSONArray("items")
        if (itemsArr != null) {
            var any = false
            for (i in 0 until itemsArr.length()) {
                val entry = itemsArr.optJSONObject(i) ?: continue
                if (commitHoldEntry(appCtx, entry)) any = true
            }
            return any
        }
        return commitHoldEntry(appCtx, obj)
    }

    private fun commitHoldEntry(appCtx: Context, obj: JSONObject): Boolean {
        val uriString = obj.optString("uriString").takeIf { it.isNotBlank() }
        val text = obj.optString("text")
        val mime = obj.optString("mimeType", "text/plain")
        val title = obj.optString("title")
        val sourceAppId = obj.optString("sourceAppId")
        return if (uriString != null) {
            addUri(appCtx, uriString, mime, title, sourceAppId)
            true
        } else if (text.isNotBlank()) {
            addText(appCtx, text, title, sourceAppId)
            true
        } else {
            false
        }
    }

    @Synchronized
    fun readAll(context: Context): List<StuffSuperHubItem> {
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        StuffSuperHubItem(
                            id = o.optString("id"),
                            type = o.optString("type", "text"),
                            title = o.optString("title"),
                            text = o.optString("text"),
                            uriString = o.optString("uriString").takeIf { it.isNotBlank() },
                            mimeType = o.optString("mimeType", "text/plain"),
                            sourceAppId = o.optString("sourceAppId"),
                            createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun addText(context: Context, text: String, title: String = "", sourceAppId: String = "") {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val item = StuffSuperHubItem(
            id = UUID.randomUUID().toString(),
            type = "text",
            title = title.ifBlank { clean.lines().firstOrNull()?.take(36).orEmpty().ifBlank { "Text clip" } },
            text = clean,
            mimeType = "text/plain",
            sourceAppId = sourceAppId
        )
        prependAndSave(context, item)
    }

    @Synchronized
    fun addUri(
        context: Context,
        uriString: String,
        mimeType: String = "*/*",
        title: String = "",
        sourceAppId: String = ""
    ) {
        if (uriString.isBlank()) return
        val type = if (mimeType.startsWith("image/")) "image" else "file"
        val item = StuffSuperHubItem(
            id = UUID.randomUUID().toString(),
            type = type,
            title = title.ifBlank { if (type == "image") "Image" else "File" },
            uriString = uriString,
            mimeType = mimeType,
            sourceAppId = sourceAppId
        )
        prependAndSave(context, item)
    }

    @Synchronized
    fun remove(context: Context, id: String) {
        val appCtx = context.applicationContext
        val current = readAll(appCtx)
        val next = current.filterNot { it.id == id }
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

    private fun prependAndSave(context: Context, item: StuffSuperHubItem) {
        val appCtx = context.applicationContext
        val current = readAll(appCtx)
        val next = (listOf(item) + current).take(MAX_ITEMS)
        writeAll(appCtx, next)
        notifyChanged(appCtx)
    }

    private fun notifyChanged(context: Context) {
        runCatching {
            context.sendBroadcast(
                Intent(ACTION_SUPERHUB_CHANGED).apply {
                    setPackage(context.packageName)
                }
            )
        }
    }

    private fun writeAll(context: Context, items: List<StuffSuperHubItem>) {
        runCatching {
            val file = File(context.filesDir, FILE_NAME)
            file.parentFile?.mkdirs()
            val arr = JSONArray()
            items.forEach { item ->
                arr.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("type", item.type)
                        put("title", item.title)
                        put("text", item.text)
                        if (item.uriString != null) put("uriString", item.uriString)
                        put("mimeType", item.mimeType)
                        put("sourceAppId", item.sourceAppId)
                        put("createdAtMs", item.createdAtMs)
                    }
                )
            }
            val tmp = File(file.parentFile, "$FILE_NAME.tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(file)) {
                file.writeText(arr.toString())
                tmp.delete()
            }
        }
    }
}
