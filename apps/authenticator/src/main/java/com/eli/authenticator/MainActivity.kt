package com.eli.authenticator

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.yilai.stuff.core.StuffThemeRoot

open class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        val repo = TotpVaultRepository(applicationContext)
        setContent {
            StuffThemeRoot {
                AuthenticatorScreen(repo)
            }
        }
    }
}
