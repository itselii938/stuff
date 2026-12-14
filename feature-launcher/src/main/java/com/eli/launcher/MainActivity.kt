package com.eli.launcher

import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.yilai.stuff.core.StuffChannels
import com.yilai.stuff.core.StuffStartupStage
import com.yilai.stuff.core.StuffSafeBoot
import kotlinx.coroutines.delay
import com.eli.launcher.ui.LauncherApp
import com.eli.launcher.ui.StuffRecoveryScreen
import com.eli.launcher.ui.StuffOnboardingScreen
import com.eli.launcher.ui.theme.LauncherTheme
import com.yilai.stuff.core.StuffHubPrefs
import com.yilai.stuff.core.StuffThemeHelper

open class MainActivity : FragmentActivity() {

    private val viewModel: LauncherViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return LauncherViewModel(applicationContext) as T
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Nothing catches this. If the build has an injector armed for the shell, start-up dies
        // here the same way a real fault in the shell would.
        StuffChannels.current.onStartupStage(StuffStartupStage.SHELL_ONCREATE)

        val activity = this
        val safeMode = StuffSafeBoot.safeMode(this)
        val exitReason = if (safeMode) StuffSafeBoot.lastExitReason(this) else ""
        val crashes = if (safeMode) StuffSafeBoot.crashes(this) else emptyList()

        if (!safeMode) {
            StuffHubPrefs.refresh(this)
            StuffProfileSyncBridge.install(this)
            viewModel.loadApps()
            StuffSafeBoot.consumeNotice(this)?.let { notice ->
                val what = when {
                    notice.fromCrash && notice.tier >= 2 ->
                        "Stuff crashed on start, so the island and render settings were reset."
                    notice.fromCrash ->
                        "Stuff crashed on start, so the island size and position were reset."
                    else ->
                        "Stuff did not finish starting (${notice.exitReason}), so island settings were reset."
                }
                Toast.makeText(this, what, Toast.LENGTH_LONG).show()
            }
        }

        setContent {
            if (safeMode) {
                // Nothing from the shell is composed here: no islands, no glass, no path tracer,
                // no hub state. Plain Material controls only, so this screen cannot inherit the
                // fault that took the home screen down.
                MaterialTheme(
                    colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
                ) {
                    StuffRecoveryScreen(
                        exitReason = exitReason,
                        tier = StuffSafeBoot.tier(activity),
                        crashes = crashes,
                        onResetVisuals = {
                            StuffSafeBoot.clearSafeMode(activity, resetVisuals = true)
                            activity.recreate()
                        },
                        onContinueWithoutIsland = {
                            StuffSafeBoot.clearSafeMode(activity, resetVisuals = false)
                            activity.recreate()
                        }
                    )
                }
                return@setContent
            }

            val hubState by StuffHubPrefs.stateFlow.collectAsState()
            val appContext = applicationContext
            LaunchedEffect(Unit) {
                // Healthy means the shell actually drew, not that a timer elapsed.
                withFrameNanos { }
                withFrameNanos { }
                delay(300)
                StuffSafeBoot.markHealthy(appContext)
            }
            LauncherTheme(
                darkTheme = StuffThemeHelper.isDarkTheme()
            ) {
                if (!hubState.onboardingDone) {
                    StuffOnboardingScreen(
                        onComplete = { StuffHubPrefs.refresh(this) }
                    )
                } else {
                    LauncherApp(
                        viewModel = viewModel,
                        isDefaultLauncher = true,
                        isAccessibilityEnabled = false,
                        isNotificationAccessEnabled = false,
                        onRequestDefault = {}
                    )
                }
            }
        }

        if (!safeMode) {
            // Composition runs on the frame loop, after onCreate has already returned, so this
            // fires where a try/catch around onCreate would never see it.
            window.decorView.post { StuffChannels.current.onStartupStage(StuffStartupStage.SHELL_COMPOSE) }
        }
    }

    override fun onResume() {
        super.onResume()
        StuffHubPrefs.refresh(this)
        com.yilai.stuff.core.StuffChannels.current.onReturnFromApp(this)
    }

    override fun onStart() {
        super.onStart()
        AppWidgetBridge.startListening(this)
    }

    override fun onStop() {
        AppWidgetBridge.stopListening(this)
        super.onStop()
    }
}
