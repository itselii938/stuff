package com.yilai.stuff.core

import android.os.Build
import org.json.JSONArray
import org.json.JSONObject

/**
 * What a crash is allowed to carry off the phone.
 *
 * A crash message is not a diagnostic by default. It is whatever the throwable was built with, and
 * this app builds throwables next to file names, chat prompts and URLs with tokens in them. So the
 * report is not "the crash, minus the secrets": it is a fixed set of fields, each passed through
 * [text] first, and the free-form message is withheld outright for the processes that hold user
 * text. Copying is held to the same rules as sending, because the usual next step after copying is
 * pasting it into a public issue.
 */
object StuffCrashScrub {

    /** A path, from its second segment on, so `/data/user/0/com.x/files/a.json` becomes one token. */
    private val pathRule = Regex("""(?:/[^\s/:"'()\[\]{}<>]+){2,}""")

    private val emailRule = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")

    private val urlRule = Regex("""https?://[^\s"'<>]+""")

    /** Anything long and quoted is somebody's text, not an error description. */
    private val quotedRule = Regex("\"([^\"\\n]{24,})\"")

    private val blobRule = Regex("""[A-Za-z0-9+/=_-]{40,}""")

    /** Processes whose throwable messages are built from what the user typed or pasted. */
    private val promptCarrying = setOf("worker")

    /**
     * One string, cleaned. Idempotent: running it twice changes nothing, which is what lets the
     * copied text and the uploaded text be produced by the same function without drifting apart.
     */
    fun text(raw: String, limit: Int = 400): String {
        if (raw.isEmpty()) return raw
        var out = urlRule.replace(raw) { hit -> hostOnly(hit.value) }
        out = pathRule.replace(out, "<path>")
        out = emailRule.replace(out, "<email>")
        out = quotedRule.replace(out, "\"<text>\"")
        out = blobRule.replace(out, "<blob>")
        return out.take(limit)
    }

    /** `https://host/a/b?token=1` keeps its host and loses everything that could identify a call. */
    private fun hostOnly(url: String): String {
        val rest = url.removePrefix("https://").removePrefix("http://")
        val host = rest.substringBefore('/').substringBefore('?')
        if (host.isBlank()) return "<url>"
        return "https://$host"
    }

    /**
     * The message, or nothing when this death happened where prompts live.
     *
     * A short message in the worker is still an error ("queue full"). A long one is content: it was
     * assembled from a prompt and a model's answer, and neither belongs in a bug report.
     */
    internal fun message(crash: StuffCrash): String {
        val raw = crash.message
        if (raw.isBlank()) return ""
        val carriesPrompts = crash.app == "shallowfind" ||
            crash.process.removePrefix(":").substringAfterLast(':') in promptCarrying
        if (carriesPrompts && readsAsProse(raw)) return ""
        return text(raw, 160)
    }

    /**
     * Long and wordy, which is what a prompt and an answer look like.
     *
     * Length alone was the first rule and it ate real errors: an exception message is long too. The
     * difference is shape. An error names a thing and its value, in a handful of words; a prompt is
     * a sentence. Eight words is the line, and it is a guess that errs toward sending the error.
     */
    internal fun readsAsProse(raw: String): Boolean =
        raw.length > 60 && raw.trim().split(Regex("\\s+")).size >= 8

    private fun frames(crash: StuffCrash): List<String> = crash.frames.take(12).map { text(it, 200) }

    /** The block the recovery screen copies, and the only thing it copies. */
    fun reportText(crash: StuffCrash): String = buildString {
        val clean = crash.copy(
            message = message(crash),
            frames = frames(crash),
            cause = text(crash.cause, 200),
        )
        append(clean.reportText())
        if (crash.message.isNotBlank() && clean.message.isBlank()) {
            append("\n  message: withheld (held user text)")
        }
    }

    /**
     * The report that leaves the phone.
     *
     * [installId] is the same one usage reports use, so two reports from one phone can be told apart
     * from two phones each reporting once. A payload with no install id is refused by the endpoint,
     * which is the right way round: nothing anonymous gets stored by accident.
     */
    fun payload(crash: StuffCrash, installId: String, versionCode: Long): JSONObject {
        val model = crash.device.substringBefore(',').trim().ifBlank { "unknown" }
        val sdk = crash.device.substringAfter("API ", "").trim().toIntOrNull() ?: Build.VERSION.SDK_INT
        return JSONObject().apply {
            put("install_id", installId)
            put("kind", "crash")
            put("sent_at", System.currentTimeMillis())
            put("version", crash.version)
            put("version_code", versionCode)
            put("device", JSONObject().apply {
                put("model", model)
                put("android", Build.VERSION.RELEASE ?: "unknown")
                put("sdk", sdk)
                // The stub android.jar in a JVM test has no abi list, and a report is not worth
                // failing over a field that only decorates it.
                put("abi", runCatching { Build.SUPPORTED_ABIS.firstOrNull() }.getOrNull() ?: "unknown")
            })
            put("crash", JSONObject().apply {
                put("hash", crash.hash)
                put("count", crash.count)
                put("exception", text(crash.exception, 160))
                put("message", message(crash))
                put("frames", JSONArray(frames(crash)))
                put("cause", text(crash.cause, 200))
                put("layer", crash.layer ?: JSONObject.NULL)
                put("tier", crash.tier)
                put("exit", crash.exitReason)
                put("process", crash.process)
                put("app", crash.app)
                put("version", crash.version)
            })
        }
    }

    /** Reports are deduped per build, so a fixed bug does not come back as a new one after an update. */
    fun dedupeKey(hash: String, version: String): String = "$hash@$version"
}