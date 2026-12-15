package com.yilai.stuff

import android.content.Context
import com.yilai.ai.worker.WorkerDaemonService
import com.yilai.stuff.core.StuffAiRuntime

/**
 * The `:ai` process, as miniOS sees it. Everything it touches already lives in the `:ai` and
 * `:worker` processes; this is only the handle the shell is allowed to hold.
 */
object StuffAiHost : StuffAiRuntime.Host {

    private var appContext: Context? = null

    fun install(context: Context) {
        appContext = context.applicationContext
        StuffAiRuntime.install(this)
    }

    override fun start() {
        appContext?.let { runCatching { WorkerDaemonService.start(it) } }
    }

    override fun stop() {
        appContext?.let { runCatching { WorkerDaemonService.stop(it) } }
    }
}
