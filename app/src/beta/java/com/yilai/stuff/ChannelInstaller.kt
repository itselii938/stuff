package com.yilai.stuff

import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import com.yilai.stuff.channel.StuffAutoUpdateScheduler
import com.yilai.stuff.channel.CrashInjectorPanel
import com.yilai.stuff.channel.StuffCrashInjector
import com.yilai.stuff.channel.StuffOtaUpdater
import com.yilai.stuff.channel.UpdateSettingsPanel
import com.yilai.stuff.channel.telemetry.StuffTelemetry
import com.yilai.stuff.core.StuffChannel
import com.yilai.stuff.core.StuffChannels
import com.yilai.stuff.core.StuffReinstaller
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

        override suspend fun submitCrash(context: Context, crash: com.yilai.stuff.core.StuffCrash): String? =
            com.yilai.stuff.channel.telemetry.StuffCrashUpload.submit(appContext, crash)

        override fun clearSentCrashReports(context: Context) {
            com.yilai.stuff.channel.telemetry.StuffCrashUpload.clear(context)
        }

        override fun onStartupStage(layer: StuffStartupStage) {
            StuffCrashInjector.check(appContext, layer)
        }

        // Clearing settings has to take the injector with it, or the reset is undone by the first
        // retry: every launch dies at the armed layer and the ladder can never get past it.
        override fun onSettingsCleared(context: Context) {
            StuffCrashInjector.disarm(context)
        }

        override val developerExtras: (@Composable () -> Unit) = @Composable { CrashInjectorPanel() }

        /**
         * Reinstalling straight from the channel, for the recovery environment.
         *
         * Deliberately the same downloader and the same installer the normal update uses: a repair
         * path that installs differently from the routine one is a second thing that can be wrong.
         */
        override val reinstaller: StuffReinstaller = object : StuffReinstaller {

            override suspend fun newest(context: Context): String? =
                StuffOtaUpdater.newest(context).getOrNull()?.let { "${it.versionName} (${it.versionCode})" }

            override suspend fun reinstall(context: Context): String {
                val release = StuffOtaUpdater.newest(context).getOrElse { error ->
                    return "Could not reach the update server: ${error.message ?: error.javaClass.simpleName}"
                } ?: return "The channel has no build to install"

                return StuffOtaUpdater.downloadAndInstall(context, release).fold(
                    onSuccess = { "Installing ${release.versionName}. Confirm the system prompt." },
                    onFailure = { error ->
                        error.message ?: "The download failed (${error.javaClass.simpleName})"
                    }
                )
            }
        }
    }
}
