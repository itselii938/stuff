package com.yilai.minios

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.yilai.stuff.core.StuffAppHealth
import com.yilai.stuff.core.StuffBootGate
import com.yilai.stuff.core.StuffBootRecovery
import com.yilai.stuff.core.StuffChannels
import com.yilai.stuff.core.StuffMiniOs
import com.yilai.stuff.core.StuffStartupStage
import kotlinx.coroutines.delay
import com.yilai.minios.ui.LauncherApp
import com.yilai.minios.ui.StuffOnboardingScreen
import com.yilai.minios.ui.theme.LauncherTheme
import com.yilai.stuff.core.StuffHubPrefs
import com.yilai.stuff.core.StuffThemeHelper
import com.yilai.stuff.core.profiles.StuffInactivityAction
import com.yilai.stuff.core.profiles.StuffInactivityPolicy
import com.yilai.stuff.core.profiles.StuffInactivityScope
import com.yilai.stuff.core.profiles.StuffProfileRegistry
import com.yilai.stuff.core.profiles.StuffSessionKeyService
import com.yilai.stuff.core.profiles.StuffSessionStore
import com.yilai.stuff.core.profiles.StuffSessionSupervisor

open class MainActivity : FragmentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.yilai.stuff.core.profiles.StuffProfileContext.wrap(newBase, null))
    }


    private var homeResetNonce by androidx.compose.runtime.mutableIntStateOf(0)

    private val viewModel: LauncherViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return LauncherViewModel(applicationContext) as T
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val activeProfileId = StuffSessionStore.activeProfileId(this)
        if (activeProfileId == null || StuffSessionStore.isLocked(this)) {
            super.onCreate(savedInstanceState)
            StuffSessionSupervisor.launchBoot(
                this,
                mode = if (StuffSessionStore.isLocked(this)) StuffSessionSupervisor.MODE_LOCK else StuffSessionSupervisor.MODE_BOOT
            )
            finish()
            return
        }

        // Before anything can throw: from here until the shell has drawn, a death is a launch
        // crash and the gate is allowed to hide it. After that, a crash is a crash.
        if (!StuffBootGate.recoveryOnly(this, activeProfileId)) StuffBootGate.noteLaunch()
        super.onCreate(savedInstanceState)

        // The BIOS gets the first word, and the only thing it can ask for here is the recovery screen.
        // Nothing below this line runs when it does: no miniOS state, no shell, no theme.
        if (StuffBootGate.recoveryOnly(this, activeProfileId)) {
            StuffBootGate.launchRecovery(this, scope = StuffBootGate.SCOPE_PROFILE, profileId = activeProfileId)
            finish()
            return
        }

        StuffSessionKeyService.fetchIntoProcess(this, activeProfileId)
        enableEdgeToEdge()

        // Nothing catches this. If the build has an injector armed for the shell, start-up dies
        // here the same way a real fault in the shell would.
        StuffChannels.current.onStartupStage(StuffStartupStage.SHELL_ONCREATE)

        // Whatever the gate decided miniOS has to live without, applied before anything reads state
        // or composes a pixel. This is the whole reason the gate exists.
        StuffBootRecovery.apply(this, StuffBootGate.overrides(this))

        StuffHubPrefs.refresh(this)
        // miniOS starts here, after the gate and after the overrides, not in Application.onCreate.
        // A throw inside any of its slices is caught there and costs one subsystem, not the launch.
        StuffMiniOs.start(this)
        StuffProfileSyncBridge.install(this)
        viewModel.loadApps()
        StuffBootGate.consumeNotice(this)?.let { notice ->
            val what = when {
                notice.fromCrash && notice.tier >= StuffBootGate.TIER_MAX ->
                    "Stuff crashed on start. Settings are back to defaults."
                notice.fromCrash && notice.tier >= 3 ->
                    "Stuff crashed on start. Settings were rebuilt; extras are off."
                notice.fromCrash && notice.tier >= 2 ->
                    "Stuff crashed on start. Island and heavy effects are off."
                notice.fromCrash ->
                    "Stuff crashed on start. Island size is back to default."
                else ->
                    "Stuff didn't finish starting (${notice.exitReason}). Island size is back to default."
            }
            Toast.makeText(this, what, Toast.LENGTH_LONG).show()
        }

        // A mini-app that died in its own process left no trace of itself: the shell is back and
        // the app simply is not there. One line, once, while the reason is still on screen.
        StuffAppHealth.takeClosed(this)?.let { name ->
            Toast.makeText(this, "$name closed because it crashed", Toast.LENGTH_LONG).show()
        }

        setContent {
            val hubState by StuffHubPrefs.stateFlow.collectAsState()
            val appContext = applicationContext
            LaunchedEffect(Unit) {
                // Healthy means the shell actually drew, not that a timer elapsed.
                withFrameNanos { }
                withFrameNanos { }
                delay(300)
                StuffBootGate.markHealthy(appContext, activeProfileId)
            }
            // Foreground inactivity watcher for profiles configured with ANY_IDLE scope.
            LaunchedEffect(activeProfileId) {
                while (true) {
                    delay(15_000)
                    val prof = StuffProfileRegistry.activeProfile(appContext) ?: continue
                    if (prof.inactivityScope != StuffInactivityScope.ANY_IDLE) continue
                    val action = StuffInactivityPolicy.evaluate(
                        profile = prof,
                        session = StuffSessionStore.read(appContext),
                        isAnyForeground = true,
                        nowMs = System.currentTimeMillis(),
                    )
                    when (action) {
                        StuffInactivityAction.LOCK -> StuffSessionSupervisor.lockActiveSession(this@MainActivity)
                        StuffInactivityAction.LOG_OUT -> StuffSessionSupervisor.requestLogout(this@MainActivity)
                        StuffInactivityAction.OFF -> Unit
                    }
                }
            }
            LauncherTheme(
                darkTheme = StuffThemeHelper.isDarkTheme()
            ) {
                val versionInfo = androidx.compose.runtime.remember {
                    runCatching {
                        packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
                    }.getOrDefault("")
                }
                val currentMinor = androidx.compose.runtime.remember(versionInfo) {
                    com.yilai.stuff.core.StuffVersionUtil.minorKey(versionInfo)
                }
                val showWhatsNew = com.yilai.stuff.core.StuffChannels.current.showsWhatsNew &&
                    currentMinor.isNotBlank() &&
                    hubState.lastSeenMinor != currentMinor
                if (!hubState.onboardingDone) {
                    StuffOnboardingScreen(
                        onComplete = { StuffHubPrefs.refresh(this) }
                    )
                } else if (showWhatsNew) {
                    com.yilai.minios.ui.StuffWhatsNewScreen(
                        versionName = versionInfo,
                        onContinue = {
                            StuffHubPrefs.setLastSeenMinor(appContext, currentMinor)
                            StuffHubPrefs.refresh(this)
                        }
                    )
                } else {
                    LauncherApp(
                        viewModel = viewModel,
                        isDefaultLauncher = true,
                        isAccessibilityEnabled = false,
                        isNotificationAccessEnabled = false,
                        onRequestDefault = {},
                        homeNonce = homeResetNonce
                    )
                }
            }
        }

        // Composition runs on the frame loop, after onCreate has already returned, so this fires
        // where a try/catch around onCreate would never see it.
        window.decorView.post { StuffChannels.current.onStartupStage(StuffStartupStage.SHELL_COMPOSE) }

        // After the shell exists, not before: a dialog offered while the window is still being
        // built is a dialog some devices drop on the floor.
        window.decorView.post { offerToUndoRecovery() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        homeResetNonce++
    }

    override fun onResume() {
        super.onResume()
        if (StuffSessionSupervisor.checkInactivityOnResume(this)) {
            return
        }
        StuffHubPrefs.refresh(this)
        viewModel.refreshApps()
        com.yilai.stuff.core.StuffChannels.current.onReturnFromApp(this)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        StuffSessionStore.recordInteraction(this)
    }

    override fun onStart() {
        super.onStart()
        if (!StuffBootGate.overrides(this).widgetsOff) AppWidgetBridge.startListening(this)
    }

    override fun onStop() {
        AppWidgetBridge.stopListening(this)
        super.onStop()
    }

    /**
     * The recovery switched settings off to get here, and it says so in a toast nobody can act on.
     * This is the part where it can be put back, while the reason is still on screen.
     */
    private fun offerToUndoRecovery() {
        if (!runCatching { StuffBootRecovery.undoAvailable(this) }.getOrDefault(false)) return
        val what = runCatching { StuffBootRecovery.undoSummary(this) }.getOrDefault("")
        if (what.isBlank()) return
        runCatching {
            android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Turn settings back on?")
                .setMessage("Recovery turned off: $what.")
                .setPositiveButton("Turn back on") { _, _ ->
                    StuffBootRecovery.undo(this)
                    StuffHubPrefs.refresh(this)
                }
                .setNegativeButton("Leave off") { _, _ -> StuffBootRecovery.forget(this) }
                // Not dismissible by tapping outside: the offer lives until it is answered, and a
                // recovery that quietly changed the user's settings should not be able to fade.
                .setCancelable(false)
                .show()
        }
    }
}
