package com.yilai.stuff

import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import com.yilai.stuff.channel.StuffAutoUpdateScheduler
import com.yilai.stuff.channel.CrashInjectorPanel
import com.yilai.stuff.channel.StuffCrashInjector
import com.yilai.stuff.channel.UpdateSettingsPanel
import com.yilai.stuff.channel.telemetry.StuffTelemetry
import com.yilai.stuff.core.StuffChannel
import com.yilai.stuff.core.StuffChannels
import com.yilai.stuff.core.StuffStartupStage
import kotlinx.coroutines.launch

/**
 * The beta app: our own OTA channel, our own usage reports. This is the only place either of those
 * is switched on, and this whole file only exists in the beta flavour's source set.
 */
object ChannelInstaller {

    fun install(context: Context) {
        StuffChannels.install(BetaChannel(context.applicationContext))
    }

    private class BetaChannel(private val appContext: Context) : StuffChannel {

        override val appLabel: String = "Stuff Beta"
        override val sourceLabel: String = "Beta OTA"
        override val offersSelfUpdate: Boolean = true
        override val reportsUsage: Boolean = true

        override val updatePanel: (@Composable (String, PaddingValues, () -> Unit) -> Unit)? =
            @Composable { versionName, contentPadding, onOpenPrivacy ->
                UpdateSettingsPanel(versionName, contentPadding, onOpenPrivacy)
            }

        override fun install(context: Context) {
            StuffTelemetry.install(context)
            StuffAutoUpdateScheduler.scheduleNextCheck(context)
        }

        override fun onReturnFromApp(context: Context) {
            StuffTelemetry.recordReturnFromApp(appContext)
        }

        override fun onAppLaunch(context: Context, appId: String) {
            StuffTelemetry.recordLaunch(context, appId)
        }

        override fun onPermissionDecision(context: Context, groupId: String, granted: Boolean) {
            val group = com.yilai.stuff.core.StuffPermissionGroup.byId(groupId) ?: return
            StuffTelemetry.recordPermission(context, group, if (granted) "granted" else "denied")
        }

        override fun onGameFinished(context: Context, victory: Boolean) {
            StuffTelemetry.recordTowerDefenseResult(context, victory)
        }

        override fun onDiscovery(context: Context, id: String) {
            StuffTelemetry.discoverEgg(context, id)
        }

        override fun isUsageOptedIn(context: Context): Boolean = StuffTelemetry.isOptedIn(context)

        override fun setUsageOptedIn(context: Context, optedIn: Boolean) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                StuffTelemetry.setOptedIn(context, optedIn)
            }
        }

        override suspend fun sendUsageReportNow(context: Context): String? {
            val report = StuffTelemetry.buildReport(context) ?: return "Usage insights is off"
            return StuffTelemetry.postReportResult(context, report).fold(
                onSuccess = { "Sent" },
                onFailure = { "Couldn't reach the server" }
            )
        }

        override fun onStartupStage(layer: StuffStartupStage) {
            StuffCrashInjector.check(appContext, layer)
        }

        override val developerExtras: (@Composable () -> Unit) = @Composable { CrashInjectorPanel() }
    }
}
