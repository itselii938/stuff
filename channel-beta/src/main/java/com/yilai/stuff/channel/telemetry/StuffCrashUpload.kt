package com.yilai.stuff.channel.telemetry

import android.content.Context
import com.yilai.stuff.core.StuffCrash
import com.yilai.stuff.core.StuffCrashScrub
import org.json.JSONObject

/**
 * Sending one crash, once.
 *
 * The same endpoint that takes a usage report takes this, because a crash is a report with one
 * event in it and a second route would be a second thing to keep working. What makes it a crash
 * report is the `kind` field, not the URL.
 *
 * Three refusals, all deliberate. Reporting off means nothing leaves, and the recovery screen then
 * offers copy and share instead. A record with no hash is one written before fingerprints existed,
 * and re-filing it would be a duplicate by definition. And a hash already filed for this build is
 * not filed again: an app that dies in a loop must not fill the server with the same stack.
 */
object StuffCrashUpload {

    private const val PREFS = "stuff_crash_sent"
    private const val KEY_SENT = "sent"
    private const val KEEP = 40

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun alreadySent(context: Context, crash: StuffCrash): Boolean {
        if (crash.hash.isBlank()) return true
        val key = StuffCrashScrub.dedupeKey(crash.hash, crash.version)
        return prefs(context).getStringSet(KEY_SENT, emptySet())?.contains(key) == true
    }

    private fun markSent(context: Context, crash: StuffCrash) {
        val key = StuffCrashScrub.dedupeKey(crash.hash, crash.version)
        val existing = prefs(context).getStringSet(KEY_SENT, emptySet()).orEmpty().toMutableList()
        existing.remove(key)
        existing.add(key)
        prefs(context).edit().putStringSet(KEY_SENT, existing.takeLast(KEEP).toSet()).apply()
    }

    /** Everything this build has already filed, for the dev section to clear when asked. */
    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
    }

    /**
     * Returns the line to put on screen, or null when nothing was sent.
     *
     * Null is not an error and the caller must not render it as one: "reporting is off" and "already
     * filed" both arrive here, and both mean the copy button is the whole story.
     */
    suspend fun submit(context: Context, crash: StuffCrash): String? {
        if (!StuffTelemetry.isOptedIn(context)) return null
        if (alreadySent(context, crash)) return null
        val installId = runCatching { StuffTelemetry.installId(context) }.getOrNull() ?: return null
        val versionCode = StuffTelemetry.installedVersionCode(context)
        val payload: JSONObject = StuffCrashScrub.payload(crash, installId, versionCode)
        return StuffTelemetry.postReportResult(context, payload).fold(
            onSuccess = {
                markSent(context, crash)
                "Report sent"
            },
            onFailure = { null }
        )
    }
}