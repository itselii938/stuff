package com.yilai.stuff

import android.content.Context
import com.yilai.stuff.core.StuffAutoUpdateScheduler
import com.yilai.stuff.core.StuffChannel
import com.yilai.stuff.core.telemetry.StuffTelemetry

/**
 * The beta app: our own OTA channel, our own usage reports. This is the only place either of those
 * is switched on, and it only exists in the beta flavour's source set.
 */
object ChannelInstaller {

    fun install(context: Context) {
        com.yilai.stuff.core.StuffChannels.install(BetaChannel(context.applicationContext))
    }

    private class BetaChannel(private val appContext: Context) : StuffChannel {

        override val appLabel: String = "Stuff Beta"
        override val sourceLabel: String = "Beta OTA"
        override val offersSelfUpdate: Boolean = true
        override val reportsUsage: Boolean = true

        override fun install(context: Context) {
            StuffTelemetry.install(context)
            StuffAutoUpdateScheduler.scheduleNextCheck(context)
        }

        override fun onReturnFromApp(context: Context) {
            StuffTelemetry.recordReturnFromApp(appContext)
        }
    }
}
