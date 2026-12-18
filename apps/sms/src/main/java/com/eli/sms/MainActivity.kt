package com.eli.sms

import android.content.Intent
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModelProvider
import com.eli.sms.ui.SmsAppRoot
import com.eli.sms.ui.theme.SmsTheme

open class MainActivity : FragmentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.yilai.stuff.core.profiles.StuffProfileContext.wrap(newBase, "sms"))
    }


    private lateinit var smsViewModel: SmsViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        smsViewModel = ViewModelProvider(
            this,
            SmsViewModelFactory(application)
        )[SmsViewModel::class.java]

        if (savedInstanceState == null) {
            smsViewModel.handleIntent(intent, isInitialLaunch = true)
        }

        setContent {
            val uiState by smsViewModel.uiState.collectAsState()
            val darkTheme = when (uiState.settings.themeMode) {
                SmsThemeMode.SYSTEM -> isSystemInDarkTheme()
                SmsThemeMode.LIGHT -> false
                SmsThemeMode.DARK -> true
            }
            SmsTheme(
                darkTheme = darkTheme,
                accentColorKey = uiState.settings.accentColor,
                oledBlackMode = uiState.settings.oledBlackMode
            ) {
                SmsAppRoot(viewModel = smsViewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        smsViewModel.handleIntent(intent, isInitialLaunch = false)
    }
}
