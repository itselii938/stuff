package com.eli.launcher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.eli.launcher.ui.StuffHubSettingsScreen
import com.eli.launcher.ui.theme.LauncherTheme
import com.yilai.stuff.core.StuffHubPrefs
import com.yilai.stuff.core.StuffThemeHelper

open class StuffSettingsActivity : ComponentActivity() {

    companion object {
        const val EXTRA_CHANNEL = "com.eli.launcher.EXTRA_CHANNEL"
    }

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
        viewModel.loadApps()

        setContent {
            BackHandler {
                moveTaskToBack(true)
            }
            LauncherTheme(darkTheme = StuffThemeHelper.isDarkTheme()) {
                StuffHubSettingsScreen(
                    viewModel = viewModel,
                    onBack = { moveTaskToBack(true) },
                    channel = intent.getStringExtra(EXTRA_CHANNEL)
                        ?: if (packageName.endsWith(".beta")) "beta" else "fdroid"
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        StuffHubPrefs.refresh(this)
    }
}
