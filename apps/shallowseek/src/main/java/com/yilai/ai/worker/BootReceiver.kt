package com.yilai.ai.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Ensures the worker daemon starts immediately when the device finishes booting.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == "android.intent.action.QUICKBOOT_POWERON") {
            WorkerDaemonService.start(context, fromBoot = true)
        }
    }
}
