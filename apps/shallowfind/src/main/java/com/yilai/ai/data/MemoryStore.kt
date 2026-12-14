package com.yilai.ai.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** A single durable fact ShallowFind learned about the user. */
data class MemoryEntry(
    val id: String,
    val text: String,
    val createdAt: Long,
)

/**
 * On-device long-term memory. When memory is enabled the model emits `<remember>fact</remember>`
 * (and `<forget>fact</forget>`) inside its reply; those are captured here and surfaced in Settings
 * where the user can read and delete any of them. Persisted as a small JSON file so it survives
 * restarts. Kept local so it is always inspectable and deletable by the user, regardless of whether
 * the remote bridge also keeps its own copy.
 */
class MemoryStore(context: Context) {

    private val file = File(context.applicationContext.filesDir, "shallowfind_memory.json")

    private val _entries = MutableStateFlow(load())
    val entries: StateFlow<List<MemoryEntry>> = _entries.asStateFlow()

    private fun load(): List<MemoryEntry> = runCatching {
        if (!file.exists()) return emptyList()
        val arr = JSONArray(file.readText())
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val text = o.optString("text").trim()
                if (text.isEmpty()) continue
                add(
                    MemoryEntry(
                        id = o.optString("id").ifEmpty { UUID.randomUUID().toString() },
                        text = text,
                        createdAt = o.optLong("createdAt"),
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun persist() {
        runCatching {
            val arr = JSONArray()
            for (e in _entries.value) {
                arr.put(JSONObject().apply {
                    put("id", e.id)
                    put("text", e.text)
                    put("createdAt", e.createdAt)
                })
            }
            file.writeText(arr.toString())
        }
    }

    /** Adds a fact, ignoring blanks and exact duplicates. */
    fun add(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        if (_entries.value.any { it.text.equals(t, ignoreCase = true) }) return
        _entries.value = _entries.value + MemoryEntry(UUID.randomUUID().toString(), t, System.currentTimeMillis())
        persist()
    }

    /** Removes a fact by id (used from Settings). */
    fun remove(id: String) {
        _entries.value = _entries.value.filterNot { it.id == id }
        persist()
    }

    fun clear() {
        _entries.value = emptyList()
        persist()
    }

    /** Removes any memory matching the given text (used by `<forget>`). */
    fun forgetMatching(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        _entries.value = _entries.value.filterNot {
            it.text.contains(t, ignoreCase = true) || t.contains(it.text, ignoreCase = true)
        }
        persist()
    }

    /** Text block for the system prompt so the model knows what it already knows. */
    fun promptBlock(): String {
        val list = _entries.value
        if (list.isEmpty()) return "You have a long-term memory, but it is currently empty."
        return buildString {
            appendLine("You have a long-term memory of this user. What you know so far:")
            list.forEach { appendLine("- ${it.text}") }
        }.trimEnd()
    }
}
