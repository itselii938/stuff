package com.eli.launcher

import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.yilai.stuff.core.StuffSafeBoot
import kotlinx.coroutines.delay
import com.eli.launcher.ui.LauncherApp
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

        StuffHubPrefs.refresh(this)
        StuffProfileSyncBridge.install(this)
        viewModel.loadApps()
        if (StuffSafeBoot.consumeNotice(this)) {
            Toast.makeText(
                this,
                "Stuff recovered from repeated crashes. Island and render settings were reset.",
                Toast.LENGTH_LONG
            ).show()
        }

        setContent {
            val hubState by StuffHubPrefs.stateFlow.collectAsState()
            val appContext = applicationContext
            LaunchedEffect(Unit) {
                delay(2500)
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
    }

    override fun onResume() {
        super.onResume()
        StuffHubPrefs.refresh(this)
        com.yilai.stuff.core.telemetry.StuffTelemetry.recordReturnFromApp(this)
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
