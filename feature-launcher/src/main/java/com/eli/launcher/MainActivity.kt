package com.eli.launcher

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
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

        setContent {
            val hubState by StuffHubPrefs.stateFlow.collectAsState()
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
