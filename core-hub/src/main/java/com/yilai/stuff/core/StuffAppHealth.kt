package com.yilai.stuff.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Which mini-apps keep dying, and what the shell stops doing about it.
 *
 * An isolated mini-app runs in its own process, so its death is its own: the home screen is still
 * there, nothing else was touched, and the boot ladder has no business reacting to it. What the
 * shell owes the user is smaller and more specific. If an app died last time, do not hand it back
 * the screen it died on. If it died twice in a row, stop pretending it works and open it clean.
 *
 * Deliberately tiny: a counter per app in one preferences file, and one line on disk naming the app
 * that was last taken down. Read by the crash handler on a dying thread, so every write is synchronous.
 */
object StuffAppHealth {

    private const val PREFS = "stuff_app_health"
    private const val KEY_BOOK = "streaks"
    private const val CLOSED_FILE = "mini_app_closed.txt"

    /** Two deaths with no clean open in between is a pattern, not bad luck. */
    const val OFFENDER = 2

    /** A streak nobody added to for this long is old news. Ten minutes is longer than a session. */
    const val MEMORY_MS = 10L * 60L * 1_000L

    /** How long after the death the returned shell may still say which app it was. */
    private const val SAY_MS = 20L * 1_000L

    private const val ISO = ":iso_"

    /**
     * The mini-app whose screen is in front of the user right now, in this process.
     *
     * Set from the activity lifecycle, read by the crash handler: a mini-app that is not isolated
     * dies inside the shell's own process, where the process name says nothing about which app it
     * was. The resumed activity does.
     */
    @Volatile
    private var foreground: String? = null

    fun noteForeground(appId: String?) {
        foreground = appId
    }

    fun foregroundApp(): String? = foreground

    /**
     * The mini-app this process exists for, or null when this is the shell, the worker, or anything
     * else that is not one app in isolation.
     */
    fun processAppId(context: Context): String? = runCatching {
        val label = StuffCrashLog.processLabel(context)
        if (!label.startsWith(ISO)) return@runCatching null
        label.removePrefix(ISO).takeIf { it.isNotBlank() }
    }.getOrNull()

    /** Count a death. Called from the handler, before the process goes away. */
    fun crash(context: Context, appId: String) {
        val prefs = prefs(context) ?: return
        val now = System.currentTimeMillis()
        val next = StreakBook.bump(prefs.getString(KEY_BOOK, "").orEmpty(), appId, now)
        prefs.edit().putString(KEY_BOOK, next).commit()
    }

    /** Deaths in a row, zero once the streak is older than [MEMORY_MS]. */
    fun standing(context: Context, appId: String): Int {
        val raw = prefs(context)?.getString(KEY_BOOK, "").orEmpty()
        return StreakBook.count(raw, appId, System.currentTimeMillis())
    }

    fun isOffender(context: Context, appId: String): Boolean = standing(context, appId) >= OFFENDER

    /**
     * The app opened, or the user asked for it. Either way the streak stops counting: the next death
     * will be the first one again.
     */
    fun clear(context: Context, appId: String) {
        val prefs = prefs(context) ?: return
        val next = StreakBook.forget(prefs.getString(KEY_BOOK, "").orEmpty(), appId)
        prefs.edit().putString(KEY_BOOK, next).commit()
    }

    /**
     * Remember which app just died in its own process, so the shell can say so when it returns.
     *
     * A file rather than a preference, because the process that writes this is not the process that
     * reads it back: SharedPreferences caches per process, and the shell that returns to read the
     * notice may already be alive with an older copy of the file in memory.
     */
    fun noteClosed(context: Context, appId: String) {
        runCatching {
            File(context.filesDir, CLOSED_FILE)
                .writeText("$appId\n${System.currentTimeMillis()}")
        }
    }

    /**
     * The name of the app that died a moment ago, once. Null when nothing died, when it died long
     * enough ago that saying it now would be confusing, or when it has already been said.
     */
    fun takeClosed(context: Context): String? {
        val file = File(context.filesDir, CLOSED_FILE)
        if (!file.exists()) return null
        val text = runCatching { file.readText() }.getOrNull()
        runCatching { file.delete() }
        val lines = text?.lineSequence()?.filter { it.isNotBlank() }?.toList().orEmpty()
        val appId = lines.firstOrNull()?.trim().orEmpty()
        val at = lines.getOrNull(1)?.trim()?.toLongOrNull() ?: 0L
        if (appId.isBlank()) return null
        if (System.currentTimeMillis() - at > SAY_MS) return null
        return MiniAppRegistry.byId(appId)?.name ?: appId
    }

    private fun prefs(context: Context): android.content.SharedPreferences? =
        runCatching { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }.getOrNull()
}

/**
 * The counter itself, as text in and text out, so the arithmetic is checkable without a device.
 *
 * One JSON object of app id to `[count, lastMs]`. A file that will not parse reads as an empty book
 * rather than as an error: the worst it can cost is one extra clean open.
 */
internal object StreakBook {

    fun bump(json: String, appId: String, nowMs: Long): String {
        val book = parse(json)
        val count = liveCount(book, appId, nowMs) + 1
        prune(book, nowMs)
        book.put(appId, JSONArray().put(count).put(nowMs))
        return book.toString()
    }

    fun count(json: String, appId: String, nowMs: Long): Int =
        liveCount(parse(json), appId, nowMs)

    fun forget(json: String, appId: String): String {
        val book = parse(json)
        book.remove(appId)
        return book.toString()
    }

    private fun liveCount(book: JSONObject, appId: String, nowMs: Long): Int {
        val entry = book.optJSONArray(appId) ?: return 0
        val last = entry.optLong(1)
        if (nowMs - last > StuffAppHealth.MEMORY_MS) return 0
        return entry.optInt(0)
    }

    private fun prune(book: JSONObject, nowMs: Long) {
        book.keys().asSequence().toList().forEach { key ->
            val entry = book.optJSONArray(key)
            if (entry == null || nowMs - entry.optLong(1) > StuffAppHealth.MEMORY_MS) book.remove(key)
        }
    }

    private fun parse(json: String): JSONObject =
        if (json.isBlank()) JSONObject() else runCatching { JSONObject(json) }.getOrDefault(JSONObject())
}