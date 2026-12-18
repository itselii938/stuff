package com.eli.passwords

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import com.yilai.stuff.core.StuffThemeRoot
import com.yilai.stuff.vault.VaultBiometricGate

open class MainActivity : FragmentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.yilai.stuff.core.profiles.StuffProfileContext.wrap(newBase, "passwords"))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        val repo = PasswordVaultRepository(applicationContext)
        setContent {
            StuffThemeRoot {
                VaultBiometricGate(
                    activity = this,
                    title = "Passwords",
                    subtitle = "Unlock your encrypted password vault"
                ) {
                    PasswordsScreen(repo = repo)
                }
            }
        }
    }
}
