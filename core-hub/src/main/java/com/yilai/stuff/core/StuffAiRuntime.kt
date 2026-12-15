package com.yilai.stuff.core

/**
 * The AI side of miniOS, which is the only thing allowed to start it.
 *
 * The model, the download queue and the worker daemon live in the `:ai` process and stay there:
 * a llama.cpp allocation must never take the home screen with it. What moves here is *ownership*.
 * miniOS decides whether that process exists, when it is asked for, and when it goes away when AI
 * is switched off, instead of the chat screen quietly starting a daemon for the whole shell.
 *
 * The implementation cannot live in `core-hub`: the module graph points the other way. So the app
 * module installs a [Host] and this object owns the policy and the call count.
 */
object StuffAiRuntime {

    interface Host {
        /** Asks the `:ai` process to come up. Called at most once per [ensureRunning]. */
        fun start()

        /** Asks it to go away, for when AI is switched off. Best effort. */
        fun stop()
    }

    @Volatile
    private var host: Host? = null

    @Volatile
    private var running = false

    fun install(host: Host) {
        this.host = host
    }

    /** Idempotent: miniOS asks on every headless start, and most of them change nothing. */
    fun ensureRunning(): Boolean {
        if (running) return false
        val target = host ?: return false
        running = true
        target.start()
        return true
    }

    fun shutdown() {
        if (!running) return
        running = false
        runCatching { host?.stop() }
    }

    /** Only for tests: a host installed by one test must not leak into the next. */
    internal fun resetForTest() {
        running = false
        host = null
    }

    internal fun isRunning(): Boolean = running
}