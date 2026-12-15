package com.yilai.stuff.channel

import android.content.Context
import com.yilai.stuff.core.StuffStartupStage
import com.yilai.stuff.core.StuffCrashLog
import java.io.File

/**
 * A crash on purpose, for finding out what recovery actually does when a given part of the app
 * dies. Only the beta build has one.
 *
 * The armed state lives in a plain file rather than in preferences, because it has to be readable
 * from [BetaChannelProvider] before Application.onCreate, and because it has to be readable at all
 * when almost nothing else works. Recovery cannot switch it off: it is not in the boot guard's
 * prefs and no code path in the recovery screen touches it.
 *
 * Deliberate means deliberate. There is no downgrade, no catch, no "safe" variant. Arming this at
 * process start, every launch, produces an app that cannot open until a new build is sideloaded or
 * the file is removed with adb. That is the point: the escape hatch has to be tested before the day
 * you need it to exist.
 */
object StuffCrashInjector {

    enum class Mode(val label: String) {
        /** Dies once, then disarms itself. */
        ONCE("once"),

        /** Dies on every launch until disarmed. */
        EVERY("every launch"),
    }

    fun armedState(context: Context): String? {
        val raw = read(context) ?: return null
        val parts = raw.split('|')
        val layer = StuffStartupStage.byName(parts.getOrNull(0)) ?: return null
        val mode = Mode.entries.firstOrNull { it.name == parts.getOrNull(1) } ?: Mode.EVERY
        return "${layer.label} · ${mode.label}"
    }

    fun arm(context: Context, layer: StuffStartupStage, mode: Mode) {
        runCatching { file(context).writeText("${layer.name}|${mode.name}") }
    }

    fun disarm(context: Context) {
        runCatching { file(context).delete() }
    }

    /** What the buffer says the last death was, if anything, for the panel to show back. */
    fun report(context: Context): String? {
        val crash = StuffCrashLog.latest(context) ?: return null
        val head = crash.exception.substringAfterLast('.')
        val at = crash.frames.firstOrNull()?.take(90)
        return buildString {
            append("Last: ").append(head)
            crash.layer?.let { append(" at ").append(it) }
            append(" · ").append(crash.exitReason).append(" · ").append(crash.version)
            if (at != null) append("\n  ").append(at)
        }
    }

    /**
     * Throws if this layer is the armed one. Never returns normally in that case, which is what
     * makes it useful: everything downstream of here gets to be tested against a real death.
     */
    fun check(context: Context, layer: StuffStartupStage) {
        val raw = read(context) ?: return
        val parts = raw.split('|')
        if (StuffStartupStage.byName(parts.getOrNull(0)) != layer) return
        val mode = Mode.entries.firstOrNull { it.name == parts.getOrNull(1) } ?: Mode.EVERY
        if (mode == Mode.ONCE) disarm(context)
        StuffCrashLog.triggeringStage = layer
        throw IllegalStateException("Deliberate crash: ${layer.name} (${mode.label})")
    }

    private const val FILE = "crash_inject"

    private fun file(context: Context) = File(context.filesDir, FILE)

    private fun read(context: Context): String? = runCatching {
        val f = file(context)
        if (!f.exists()) null else f.readText().trim().ifBlank { null }
    }.getOrNull()
}

