package com.yilai.minios

import android.content.Intent
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.yilai.minios.ui.StuffHubSettingsScreen
import com.yilai.minios.ui.theme.LauncherTheme
import com.yilai.stuff.core.StuffBootGate
import com.yilai.stuff.core.StuffHubPrefs
import com.yilai.stuff.core.StuffMiniOs
import com.yilai.stuff.core.StuffThemeHelper

open class StuffSettingsActivity : FragmentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.yilai.stuff.core.profiles.StuffProfileContext.wrap(newBase, null))
    }


    companion object {
        const val EXTRA_INITIAL_SECTION = "com.yilai.minios.EXTRA_INITIAL_SECTION"
        const val EXTRA_OPEN_MANUAL = "com.yilai.minios.EXTRA_OPEN_MANUAL"
        const val EXTRA_MANUAL_ANCHOR = "com.yilai.minios.EXTRA_MANUAL_ANCHOR"
    }

    private var initialSectionState by mutableStateOf<String?>(null)
    private var openManualState by mutableStateOf(false)
    private var manualAnchorState by mutableStateOf<String?>(null)
    private var intentNonceState by androidx.compose.runtime.mutableIntStateOf(0)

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
        if (StuffBootGate.recoveryOnly(this)) {
            runCatching { startActivity(Intent(this, StuffRecoveryActivity::class.java)) }
            finish()
            return
        }
        StuffProfileSyncBridge.install(this)
        enableEdgeToEdge()
        StuffMiniOs.start(this)
        StuffHubPrefs.refresh(this)
        viewModel.loadApps()
        initialSectionState = intent.getStringExtra(EXTRA_INITIAL_SECTION)
        openManualState = intent.getBooleanExtra(EXTRA_OPEN_MANUAL, false)
        manualAnchorState = intent.getStringExtra(EXTRA_MANUAL_ANCHOR)

        setContent {
            BackHandler {
                com.yilai.stuff.core.profiles.StuffSessionSupervisor.returnToShell(
                    this@StuffSettingsActivity,
                    finishActivity = true,
                )
            }
            LauncherTheme(darkTheme = StuffThemeHelper.isDarkTheme()) {
                StuffHubSettingsScreen(
                    viewModel = viewModel,
                    onBack = {
                        com.yilai.stuff.core.profiles.StuffSessionSupervisor.returnToShell(
                            this@StuffSettingsActivity,
                            finishActivity = true,
                        )
                    },
                    initialSection = initialSectionState,
                    initialManual = openManualState,
                    initialManualAnchor = manualAnchorState,
                    intentNonce = intentNonceState
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        initialSectionState = intent.getStringExtra(EXTRA_INITIAL_SECTION)
        openManualState = intent.getBooleanExtra(EXTRA_OPEN_MANUAL, false)
        manualAnchorState = intent.getStringExtra(EXTRA_MANUAL_ANCHOR)
        intentNonceState++
    }

    override fun onResume() {
        super.onResume()
        StuffHubPrefs.refresh(this)
    }

    override fun onStop() {
        com.yilai.stuff.core.profiles.StuffAdminElevation.clear()
        super.onStop()
    }
}
