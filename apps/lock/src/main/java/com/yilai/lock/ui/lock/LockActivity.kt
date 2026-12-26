package com.yilai.lock.ui.lock

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.yilai.lock.data.UnlockSessionManager
import com.yilai.lock.service.AppLockAccessibilityService
import com.yilai.lock.service.OverlayShieldManager
import com.yilai.lock.ui.components.AppIconImage
import com.yilai.lock.ui.theme.LockTheme
import com.yilai.stuff.core.StuffChromeSuppression

class LockActivity : FragmentActivity() {

    private var targetPackage by mutableStateOf("")
    private var targetAppLabel by mutableStateOf("Protected App")
    private var statusMessage by mutableStateOf("Verify your identity to open this app")
    private var needsCredentialEnrollment by mutableStateOf(false)

    private var hasPromptedCurrentSession = false
    private var unlockedSuccessfully = false
    private var shellChromeHeld = false

    private lateinit var biometricPrompt: BiometricPrompt
    private lateinit var promptInfo: BiometricPrompt.PromptInfo

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Held before setContent, so the shell chrome is never composed on this screen for even
        // one frame. LockTheme is StuffThemeRoot underneath, which is how the handle got here.
        holdShellChrome()
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    bounceToHome()
                }
            }
        )

        setupBiometricPrompt()
        applyIntent(intent)

        setContent {
            LockTheme(darkTheme = true) {
                LockScreenContent(
                    packageName = targetPackage,
                    appLabel = targetAppLabel,
                    statusMessage = statusMessage,
                    needsCredentialEnrollment = needsCredentialEnrollment,
                    onUnlockClick = { triggerBiometricAuth() },
                    onEnrollClick = {
                        runCatching {
                            startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                        }
                    },
                    onGoHomeClick = { bounceToHome() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        val pkg = targetPackage
        val km = getSystemService(android.app.KeyguardManager::class.java)
        if (pkg.isBlank() || km?.isKeyguardLocked == true) {
            finishWithoutAnimation()
            return
        }
        LockUiRegistry.register(this)
        UnlockSessionManager.onLockUiVisible(pkg)
        if (!hasPromptedCurrentSession && !unlockedSuccessfully) {
            hasPromptedCurrentSession = true
            triggerBiometricAuth()
        }
        OverlayShieldManager.hide()
    }

    override fun onStop() {
        super.onStop()
        LockUiRegistry.unregister(this)
        if (!unlockedSuccessfully && targetPackage.isNotBlank()) {
            UnlockSessionManager.onLockUiHidden(targetPackage)
            hasPromptedCurrentSession = false
        }
    }

    override fun onDestroy() {
        LockUiRegistry.unregister(this)
        OverlayShieldManager.hide()
        releaseShellChrome()
        if (!unlockedSuccessfully && targetPackage.isNotBlank()) {
            UnlockSessionManager.onLockUiHidden(targetPackage)
        }
        super.onDestroy()
    }

    private fun applyIntent(intent: Intent?) {
        val pkg = intent?.getStringExtra(EXTRA_TARGET_PACKAGE).orEmpty()
        if (pkg != targetPackage) {
            hasPromptedCurrentSession = false
            unlockedSuccessfully = false
        }
        targetPackage = pkg
        targetAppLabel = LockPromptHelper.resolveAppLabel(this, pkg)
        statusMessage = "Verify your identity to open $targetAppLabel"
        needsCredentialEnrollment = false
        promptInfo = LockPromptHelper.buildPromptInfo(targetAppLabel)
    }

    private fun setupBiometricPrompt() {
        biometricPrompt = LockPromptHelper.createBiometricPrompt(
            activity = this,
            onSucceeded = {
                unlockedSuccessfully = true
                if (targetPackage.isNotBlank()) {
                    UnlockSessionManager.markUnlocked(targetPackage)
                }
                OverlayShieldManager.hide()
                releaseShellChrome()
                finishWithoutAnimation()
            },
            onCanceled = { bounceToHome() },
            onRecoverableError = { msg -> statusMessage = msg },
            onFailedAttempt = { statusMessage = "Not recognised. Try again." }
        )
        promptInfo = LockPromptHelper.buildPromptInfo(targetAppLabel)
    }

    private fun triggerBiometricAuth() {
        if (unlockedSuccessfully || isFinishing || isDestroyed) return
        LockPromptHelper.authenticateIfEnrolled(
            activity = this,
            prompt = biometricPrompt,
            promptInfo = promptInfo,
            onSuccessReady = {
                needsCredentialEnrollment = false
                statusMessage = "Verify your identity to open $targetAppLabel"
            },
            onNoneEnrolled = {
                needsCredentialEnrollment = true
                statusMessage = "No screen lock or biometric is enrolled on this device."
            },
            onUnavailable = { msg ->
                statusMessage = msg
            }
        )
    }

    /**
     * The shell behind this screen draws no SuperHub handle, shade, island, or banner while it is
     * up. One hold for the life of the screen: the flag is what keeps a second call from holding
     * twice and leaving the chrome off after the screen is gone.
     */
    private fun holdShellChrome() {
        if (shellChromeHeld) return
        shellChromeHeld = true
        StuffChromeSuppression.show()
    }

    private fun releaseShellChrome() {
        if (!shellChromeHeld) return
        shellChromeHeld = false
        StuffChromeSuppression.hide()
    }

    private fun bounceToHome() {
        OverlayShieldManager.hide()
        if (targetPackage.isNotBlank()) {
            UnlockSessionManager.onLockUiHidden(targetPackage)
        }
        val wentHome = AppLockAccessibilityService.navigateHome()
        if (!wentHome) {
            val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { startActivity(homeIntent) }
        }
        finishWithoutAnimation()
    }

    companion object {
        private const val EXTRA_TARGET_PACKAGE = "extra_target_package"

        fun createIntent(context: Context, packageName: String): Intent {
            return Intent(context, LockActivity::class.java).apply {
                putExtra(EXTRA_TARGET_PACKAGE, packageName)
            }
        }
    }
}

@Composable
private fun LockScreenContent(
    packageName: String,
    appLabel: String,
    statusMessage: String,
    needsCredentialEnrollment: Boolean,
    onUnlockClick: () -> Unit,
    onEnrollClick: () -> Unit,
    onGoHomeClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color.Black
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp, vertical = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(modifier = Modifier.height(24.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    if (packageName.isNotBlank()) {
                        AppIconImage(
                            packageName = packageName,
                            contentDescription = appLabel,
                            modifier = Modifier.size(84.dp)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(84.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(40.dp),
                                tint = Color.White
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                Text(
                    text = appLabel,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.72f),
                    textAlign = TextAlign.Center
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onGoHomeClick,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Home,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Go Home")
                }

                if (needsCredentialEnrollment) {
                    Button(
                        onClick = onEnrollClick,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Security Settings")
                    }
                } else {
                    Button(
                        onClick = onUnlockClick,
                        modifier = Modifier.weight(1f)
                    ) {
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
    }
}
