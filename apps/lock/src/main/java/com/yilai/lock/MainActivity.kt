package com.yilai.lock

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.yilai.lock.data.LockPreferences
import com.yilai.lock.ui.main.LockSettingsScreen
import com.yilai.lock.ui.theme.LockTheme

open class MainActivity : FragmentActivity() {

    private lateinit var preferences: LockPreferences
    private lateinit var biometricPrompt: BiometricPrompt
    private lateinit var promptInfo: BiometricPrompt.PromptInfo

    private var isSettingsUnlocked by mutableStateOf(false)
    private var authStatusMessage by mutableStateOf("Authenticate to manage app locks")
    private var hasPromptedThisResume = false
    private var expectingExternalSettingsReturn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        preferences = LockPreferences.getInstance(this)
        setupBiometricPrompt()

        isSettingsUnlocked = !requiresAuthGate()

        setContent {
            LockTheme {
                if (isSettingsUnlocked) {
                    LockSettingsScreen(
                        preferences = preferences,
                        onBeforeExternalSettingsLaunch = {
                            expectingExternalSettingsReturn = true
                        }
                    )
                } else {
                    SettingsAuthGate(
                        statusMessage = authStatusMessage,
                        onUnlockClick = { triggerBiometricGate() }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        expectingExternalSettingsReturn = false
        if (!requiresAuthGate()) {
            isSettingsUnlocked = true
            return
        }
        if (!isSettingsUnlocked && !hasPromptedThisResume) {
            hasPromptedThisResume = true
            window.decorView.post {
                triggerBiometricGate()
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !expectingExternalSettingsReturn && requiresAuthGate()) {
            isSettingsUnlocked = false
            hasPromptedThisResume = false
        }
    }

    private fun requiresAuthGate(): Boolean {
        if (!preferences.protectSettings.value) return false
        // Nothing is locked yet, so there is nothing to protect the settings screen from.
        // Gating an empty config was how the lock screen could trap the user out of Lock
        // itself before they ever protected an app.
        if (preferences.lockedPackages.value.isEmpty()) return false
        val biometricManager = BiometricManager.from(this)
        return biometricManager.canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }

    private fun setupBiometricPrompt() {
        val executor = ContextCompat.getMainExecutor(this)
        biometricPrompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    isSettingsUnlocked = true
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    if (
                        errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON
                    ) {
                        finish()
                    } else {
                        authStatusMessage = errString.toString().ifBlank {
                            "Authentication error. Tap Unlock to retry."
                        }
                    }
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                    authStatusMessage = "Not recognized. Try again."
                }
            }
        )

        promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Lock Settings")
            .setSubtitle("Verify your identity to configure protected apps")
            .setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
            .setConfirmationRequired(false)
            .build()
    }

    private fun triggerBiometricGate() {
        if (isSettingsUnlocked || isFinishing || isDestroyed) return
        if (!requiresAuthGate()) {
            isSettingsUnlocked = true
            return
        }
        authStatusMessage = "Authenticate to manage app locks"
        biometricPrompt.authenticate(promptInfo)
    }
}

@Composable
private fun SettingsAuthGate(
    statusMessage: String,
    onUnlockClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = "Lock Settings Protected",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = statusMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(onClick = onUnlockClick) {
                Icon(
                    imageVector = Icons.Rounded.Fingerprint,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Unlock")
            }
        }
    }
}
