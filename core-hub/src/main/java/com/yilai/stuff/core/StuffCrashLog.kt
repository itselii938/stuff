package com.yilai.stuff.core

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import com.yilai.stuff.core.profiles.StuffSessionStore
import com.yilai.stuff.core.profiles.StuffSystemContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Where a crash was fired from. Only the dev-options injector names a layer; real crashes leave it
 * null, because by the time the handler runs nobody knows which subsystem was at fault.
 *
 * [onlyReaches] is the last tier that can still save a crash raised here, which is what makes the
 * injector honest: choosing process start means choosing a crash nothing can recover from.
 */
enum class StuffStartupStage(val label: String, val onlyReaches: Int, val note: String) {
    /** Inside the boot guard provider, before Application.onCreate. Nothing can recover from this. */
    PROCESS_START(
        "process start", 0,
        "before the gate has a screen. Nothing recovers: the next start sees a crash it cannot explain.",
    ),

    /** Inside Application.onCreate. The shell has not been built yet. */
    APPLICATION(
        "application start", 1,
        "before anything asks for the shell, so there is no relaunch to make. The next start climbs a tier.",
    ),

    /** Inside the shell activity before it composed anything. */
    SHELL_ONCREATE(
        "shell onCreate", 3,
        "the latest point a relaunch can still rescue. Reaches the last repair tier before the recovery screen.",
    ),

    /** On the composition frame loop, after onCreate already returned. */
    SHELL_COMPOSE(
        "shell composition", 2,
        "after the first frame, so it reads as a normal crash and stays in the run the user is in.",
    );

    companion object {
        fun byName(name: String?): StuffStartupStage? = entries.firstOrNull { it.name == name }
    }
}

/** One process death, either caught by our handler or reported afterwards by the system. */
data class StuffCrash(
    val whenMs: Long,
    val exception: String,
    val message: String,
    val frames: List<String>,
    val layer: String?,
    val tier: Int,
    val exitReason: String,
    val version: String,
    /**
     * The deepest cause, when the throwable that reached the handler was only a wrapper.
     *
     * Launch failures arrive as "Unable to start activity ..." from ActivityThread, which says
     * nothing about what actually threw. Reporting the wrapper is how a crash report ends up
     * useless, so the root cause travels with it.
     */
    val cause: String = "",
    /**
     * Which process died: "main", or the process suffix for a mini-app or the worker.
     *
     * The buffer is shared by every process in the app, so without this a notes crash reads exactly
     * like a failed launch of the home screen. Blank on records written before this existed.
     */
    val process: String = "",
    /**
     * The mini-app this death belonged to, or blank when it was the shell's own failure.
     *
     * An app that is not isolated dies in the shell's process, so `process` reads "main" either way
     * and the ladder would treat a broken mini-app as a broken home screen. Naming the app is what
     * keeps those apart: a record with an app id is an app's problem and never climbs a tier.
     */
    val app: String = "",
    /**
     * What the phone was: "Pixel 10 Pro XL, API 37". Blank on records written before this existed.
     *
     * The build says which code died; this says which hardware and which Android. A crash that only
     * happens on one device is a different bug from one that happens everywhere, and the report is
     * read weeks later on a machine that cannot ask.
     */
    val device: String = "",
    /**
     * Stable fingerprint of this death: exception, top frames, build.
     *
     * Two runs of the same bug have the same hash, which is what lets a repeat be counted instead of
     * filed again, and what lets the server drop a report it already has. Empty for old records,
     * which is honest: a record with no hash is one we cannot promise is new.
     */
    val hash: String = "",
    /** How many times this exact death has been recorded, this one included. */
    val count: Int = 1,
    /** Active profile id when this death happened, or blank for system/pre-login deaths. */
    val profileId: String = "",
) {
    /** True for the shell's own failures, and for records too old to say. Mini-app deaths are not. */
    val fromShellProcess: Boolean
        get() = (process.isBlank() || process == MAIN_PROCESS) && app.isBlank()

    /** Two or three lines, the way the recovery screen and the report want it. */
    fun summary(): String = buildString {
        append(exception.substringAfterLast('.'))
        if (message.isNotBlank()) append(": ").append(message.take(160))
        if (frames.isNotEmpty()) append("\n  at ").append(frames.first().take(160))
        if (cause.isNotBlank()) append("\n  caused by: ").append(cause.take(200))
        layer?.let { append("\n  stage: ").append(it) }
        if (!fromShellProcess) append("\n  process: ").append(process)
        if (app.isNotBlank()) append("\n  app: ").append(app)
        append("\n  exit: ").append(exitReason)
    }

    /**
     * What the recovery screen copies: the death, then the surroundings that make it actionable.
     *
     * Build and device are printed even though the header repeats the build, because this block is
     * what gets pasted into an issue on its own, and a report stripped of the two lines that say
     * where it came from cannot be reproduced.
     */
    fun reportText(): String = buildString {
        append(summary())
        if (count > 1) append("\n  seen: ").append(count).append(" times")
        if (hash.isNotBlank()) append("\n  hash: ").append(hash)
        if (version.isNotBlank()) append("\n  build: ").append(version)
        if (device.isNotBlank()) append("\n  device: ").append(device)
    }

    fun toJson(): JSONObject = JSONObject()
        .put("ts", whenMs)
        .put("exception", exception)
        .put("message", message)
        .put("frames", JSONArray(frames))
        .put("layer", layer ?: JSONObject.NULL)
        .put("tier", tier)
        .put("exitReason", exitReason)
        .put("version", version)
        .put("cause", cause)
        .put("process", process)
        .put("app", app)
        .put("device", device)
        .put("hash", hash)
        .put("count", count)
        .put("profileId", profileId)

    companion object {
        const val MAIN_PROCESS = "main"

        fun fromJson(json: JSONObject): StuffCrash = StuffCrash(
            whenMs = json.optLong("ts"),
            exception = json.optString("exception"),
            message = json.optString("message"),
            frames = json.optJSONArray("frames")?.let { arr ->
                (0 until arr.length()).map { arr.optString(it) }
            }.orEmpty(),
            layer = json.optString("layer").takeIf { it.isNotBlank() && it != "null" },
            tier = json.optInt("tier"),
            exitReason = json.optString("exitReason").ifBlank { "unknown" },
            version = json.optString("version"),
            cause = json.optString("cause"),
            process = json.optString("process"),
            app = json.optString("app"),
            device = json.optString("device"),
            hash = json.optString("hash"),
            count = json.optInt("count", 1).coerceAtLeast(1),
            profileId = json.optString("profileId"),
        )
    }
}

/**
 * The last few crashes, newest first, in one small file.
 *
 * Four is deliberate: the buffer is shared by every process, so a mini-app that crashes twice must
 * not be able to push the shell's own failure out of the list the recovery screen reads. One crash
 * is often a coincidence, a repeat of the same top frame is a pattern, and anything older is not
 * worth the bytes on a phone that is already misbehaving. Records carry the build they happened on,
 * so a report from a phone several updates behind still means something.
 */
object StuffCrashLog {

    private const val FILE = "crash_history.json"
    private const val KEEP = 4

    /** Set by the dev-options injector immediately before it throws. Cleared with the process. */
    @Volatile
    var triggeringStage: StuffStartupStage? = null

    private fun crashFile(context: Context): File =
        File(File(StuffSystemContext.rawDataDir(context), "files").apply { mkdirs() }, FILE)

    fun all(context: Context): List<StuffCrash> {
        val file = crashFile(context)
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let(StuffCrash::fromJson) }
        }.getOrDefault(emptyList())
    }

    fun latest(context: Context): StuffCrash? = all(context).firstOrNull()

    /**
     * Push a record to the front and drop everything past [KEEP].
     *
     * Written through a temporary file and renamed, because every process writes this file and one
     * dying mid-write would otherwise leave half a JSON array behind. A file that will not parse
     * reads as "no crashes at all", which is the one answer the recovery screen must never invent.
     */
    fun record(context: Context, crash: StuffCrash) {
        val existing = all(context)
        val hash = crash.hash.ifBlank { stackHash(crash) }
        val filled = crash.copy(hash = hash, count = maxOf(crash.count, nextCount(existing, hash)))
        val next = merge(existing, filled)
        val arr = JSONArray().apply { next.forEach { put(it.toJson()) } }
        runCatching {
            val file = crashFile(context)
            val tmp = File(file.parentFile, "$FILE.tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(file)) {
                file.writeText(arr.toString())
                tmp.delete()
            }
        }
    }

    /**
     * Fingerprint of one death, twelve hex characters.
     *
     * Exception, the first three frames and the build. The message is left out on purpose: it is
     * where the varying part lives ("file 3 of 9"), so including it would file the same bug as a new
     * bug every time. Frames past the third are left out because a deep call chain differs by
     * runtime, not by cause, and would split a single bug into a family.
     */
    internal fun stackHash(crash: StuffCrash): String {
        val seed = buildString {
            append(crash.exception)
            crash.frames.take(3).forEach { append('\n').append(it) }
            append('\n').append(crash.version)
            append('\n').append(crash.process)
        }
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(seed.toByteArray())
        return digest.take(6).joinToString("") { "%02x".format(it) }
    }

    /**
     * The count this death should carry: one more than the highest already recorded for its hash.
     *
     * Highest rather than size, because the buffer holds four records and a hash seen nine times is
     * represented by one row that already says nine. Split out so the arithmetic can be checked
     * without a phone.
     */
    internal fun nextCount(existing: List<StuffCrash>, hash: String): Int =
        (existing.filter { it.hash == hash }.maxOfOrNull { it.count } ?: 0) + 1

    /** "Pixel 10 Pro XL, API 37", or as much of it as this phone will say. */
    internal fun deviceLabel(model: String?, sdk: Int): String {
        val name = model?.trim().orEmpty().ifBlank { "unknown" }
        return "$name, API $sdk"
    }

    /**
     * Newest first, at most [KEEP] of them, with a repeat of the same death folded into one row.
     *
     * Without the fold, an app that dies in a loop fills all four slots with one bug and the buffer
     * stops being a history. The row that is kept is the newest, and its count is what says it has
     * happened before. Split out so both rules can be checked on a JVM.
     */
    internal fun merge(existing: List<StuffCrash>, crash: StuffCrash): List<StuffCrash> {
        val same = crash.hash.takeIf { it.isNotBlank() }
        val kept = if (same == null) existing else existing.filter { it.hash != same }
        return (listOf(crash) + kept).take(KEEP)
    }

    /** True when this exact death has already been recorded, so the boot count does not double it. */
    fun has(context: Context, whenMs: Long): Boolean =
        all(context).any { it.fromShellProcess && kotlin.math.abs(it.whenMs - whenMs) < 2_000 }

    fun clear(context: Context) {
        runCatching { crashFile(context).delete() }
    }

    /** "1.7.0-beta3 (121)", for the report header. Cheap enough to ask twice. */
    fun version(context: Context): String = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        "${info.versionName} (${info.longVersionCode})"
    }.getOrDefault("unknown")

    /** The handler runs on a dying thread, so this must survive anything. */
    fun capture(context: Context, thread: Thread, error: Throwable, app: String = "") {
        val crash = StuffCrash(
            whenMs = System.currentTimeMillis(),
            exception = error.javaClass.name,
            message = error.message ?: "",
            frames = error.stackTrace.take(12).map { it.toString() },
            layer = triggeringStage?.name,
            tier = StuffBootGate.tier(context),
            exitReason = "crash",
            version = version(context),
            cause = rootCause(error),
            process = processLabel(context),
            app = app,
            device = deviceLabel(android.os.Build.MODEL, android.os.Build.VERSION.SDK_INT),
            profileId = runCatching { StuffSessionStore.activeProfileId(context).orEmpty() }.getOrDefault(""),
        )
        record(context, crash)
    }

    /**
     * "main", or the process suffix, read from the process this code is actually running in.
     *
     * `applicationInfo.processName` is not that: it is the package's main process in every process,
     * which made every record read "main" and, through [StuffAppHealth.processAppId], kept every
     * mini-app death looking like the shell's own.
     */
    fun processLabel(context: Context): String = runCatching {
        labelFor(Application.getProcessName().orEmpty(), context.packageName)
    }.getOrDefault(StuffCrash.MAIN_PROCESS)

    internal fun labelFor(rawName: String, pkg: String): String = when {
        rawName.isBlank() || rawName == pkg -> StuffCrash.MAIN_PROCESS
        rawName.startsWith("$pkg:") -> rawName.removePrefix(pkg)
        else -> rawName
    }

    /**
     * "IllegalStateException: Deliberate crash" for the deepest throwable in the chain, or blank when
     * the throwable that arrived already is the root. Depth-limited because a self-referential cause
     * chain would otherwise hang the dying thread.
     */
    internal fun rootCause(error: Throwable): String {
        var deepest: Throwable? = null
        var cursor: Throwable? = error
        var hops = 0
        while (cursor != null && hops < 8) {
            deepest = cursor
            cursor = cursor.cause?.takeIf { it !== cursor }
            hops++
        }
        val root = deepest ?: return ""
        if (root === error) return ""
        val text = buildString {
            append(root.javaClass.simpleName)
            root.message?.takeIf { it.isNotBlank() }?.let { append(": ").append(it) }
        }
        return text
    }
}

/**
 * Asks the system why the last process died.
 *
 * This is the whole difference between "the shell crashed" and "the system reclaimed us while we
 * sat in the background". Guessing from a start counter cannot tell those apart, and a launcher
 * that cries crash after every low-memory kill is worse than one that says nothing.
 */
object StuffProcessExit {

    enum class Verdict {
        /** Died of its own fault. Worth counting. */
        CRASH,

        /** Something outside the app ended it. Never worth counting. */
        CLEAN,

        /** No record, too old, or the platform refused. Count, but more reluctantly. */
        UNKNOWN,
    }

    data class Last(val verdict: Verdict, val reason: String, val whenMs: Long) {
        companion object {
            val NONE = Last(Verdict.UNKNOWN, "no record", 0L)
        }
    }

    private val crashReasons = setOf(
        "crash", "native crash", "not responding", "failed to initialise",
    )

    /**
     * Does this exit label describe the app's own fault. Only known crash reasons count: an
     * explanation nobody understands is not a crash and must not be called one on screen.
     */
    fun readsAsCrash(reason: String): Boolean =
        reason in crashReasons || reason.startsWith("signal ")

    /**
     * The newest exit record for our main process at or after [sinceMs]. [sinceMs] is the timestamp
     * of the previous start, so a record older than that belongs to an earlier life and is ignored.
     */
    fun lastMainProcessExit(context: Context, sinceMs: Long): Last =
        lastProcessExit(context, context.applicationInfo.processName, sinceMs)

    fun lastProcessExit(context: Context, processName: String, sinceMs: Long): Last {
        val am = runCatching {
            context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        }.getOrNull() ?: return Last.NONE
        val records = runCatching {
            am.getHistoricalProcessExitReasons(context.packageName, 0, 10)
        }.getOrNull() ?: return Last.NONE
        val newest = records
            .filter { it.processName == processName && it.timestamp >= sinceMs }
            .maxByOrNull { it.timestamp }
            ?: return Last.NONE
        return Last(verdictOf(newest), reasonOf(newest), newest.timestamp)
    }

    private fun verdictOf(info: ApplicationExitInfo): Verdict = when (info.reason) {
        ApplicationExitInfo.REASON_CRASH,
        ApplicationExitInfo.REASON_CRASH_NATIVE,
        ApplicationExitInfo.REASON_ANR,
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> Verdict.CRASH

        // Killed by a signal. SIGKILL is someone else's decision, everything else is ours.
        ApplicationExitInfo.REASON_SIGNALED ->
            if (info.status == 9) Verdict.CLEAN else Verdict.CRASH

        ApplicationExitInfo.REASON_LOW_MEMORY,
        ApplicationExitInfo.REASON_PACKAGE_UPDATED,
        ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE,
        ApplicationExitInfo.REASON_USER_REQUESTED,
        ApplicationExitInfo.REASON_EXIT_SELF,
        ApplicationExitInfo.REASON_FREEZER,
        ApplicationExitInfo.REASON_OTHER -> Verdict.CLEAN

        else -> Verdict.UNKNOWN
    }

    private fun reasonOf(info: ApplicationExitInfo): String = when (info.reason) {
        ApplicationExitInfo.REASON_CRASH -> "crash"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
        ApplicationExitInfo.REASON_ANR -> "not responding"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "failed to initialise"
        ApplicationExitInfo.REASON_SIGNALED -> "signal ${info.status}"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "out of memory"
        ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "updated"
        ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE -> "package state change"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "stopped by you"
        ApplicationExitInfo.REASON_EXIT_SELF -> "exited on purpose"
        ApplicationExitInfo.REASON_FREEZER -> "frozen"
        ApplicationExitInfo.REASON_OTHER -> "other"
        else -> "unknown (${info.reason})"
    }
}