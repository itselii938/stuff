package com.yilai.ai.worker.chat

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** Runs model requests off the binder threads and keeps results around long enough to be polled. */
object ChatJobs {
    private val jobs = ConcurrentHashMap<String, ChatJob>()
    private val executor = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "worker-chat").apply { isDaemon = true }
    }

    /** Finished jobs are dropped after this long; a client that never polled again is gone. */
    private const val KEEP_FINISHED_MS = 5 * 60_000L
    private const val MAX_RUNNING = 3

    /** Last outcome, shown on the worker's own screen. Never contains prompt text. */
    @Volatile var lastOutcome: String = "No request yet."
        private set

    fun start(request: ChatRequest, apiKey: String): ChatJob? {
        purge()
        if (jobs.values.count { !it.done } >= MAX_RUNNING) return null
        val job = ChatJob(UUID.randomUUID().toString())
        jobs[job.id] = job
        executor.execute {
            DeepSeekStreamer.run(job, request, apiKey)
            lastOutcome = job.error?.takeIf { it != "cancelled" }?.let { "Failed: $it" }
                ?: if (job.cancelled) "Cancelled." else "Last request finished (${job.billableTokens} tokens)."
        }
        return job
    }

    fun get(id: String?): ChatJob? = id?.let { jobs[it] }

    fun cancel(id: String?) { get(id)?.cancel() }

    private fun purge() {
        val now = System.currentTimeMillis()
        jobs.values.removeAll { it.done && now - it.finishedAt > KEEP_FINISHED_MS }
    }
}
