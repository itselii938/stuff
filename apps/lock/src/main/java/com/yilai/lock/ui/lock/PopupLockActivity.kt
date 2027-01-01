package com.yilai.lock.ui.lock

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.biometric.BiometricPrompt
import androidx.fragment.app.FragmentActivity
import com.yilai.lock.data.UnlockSessionManager
import com.yilai.lock.service.AppLockAccessibilityService
import com.yilai.lock.service.OverlayShieldManager
import com.yilai.stuff.core.StuffChromeSuppression

/**
 * Translucent, window-less biometric host used when locking an app inside a pop-up or
 * split-screen window so the full-screen app behind stays visible and undisturbed.
 */
class PopupLockActivity : FragmentActivity() {

    private var targetPackage: String = ""
    private var hasPromptedCurrentSession = false
    private var unlockedSuccessfully = false
    private var shellChromeHeld = false

    private lateinit var biometricPrompt: BiometricPrompt
    private lateinit var promptInfo: BiometricPrompt.PromptInfo

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        holdShellChrome()
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }

        // Empty transparent view so SystemUI's BiometricPrompt floats cleanly without
        // replacing any full-screen or sibling pop-up window underneath.
        setContentView(FrameLayout(this))

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    dismissWithoutUnlock()
                }
            }
        )

        setupBiometricPrompt()
        applyIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        val pkg = targetPackage
        val km = getSystemService(KeyguardManager::class.java)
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
        val appLabel = LockPromptHelper.resolveAppLabel(this, pkg)
        promptInfo = LockPromptHelper.buildPromptInfo(appLabel)
    }

    private fun setupBiometricPrompt() {
        biometricPrompt = LockPromptHelper.createBiometricPrompt(
            activity = this,
            onSucceeded = {
                unlockedSuccessfully = true
                if (targetPackage.isNotBlank()) {
                    UnlockSessionManager.markUnlocked(targetPackage)
                    OverlayShieldManager.hidePopupShield(targetPackage)
                    AppLockAccessibilityService.onPopupUnlocked(targetPackage)
                }
                releaseShellChrome()
                finishWithoutAnimation()
            },
            onCanceled = { dismissWithoutUnlock() },
            onRecoverableError = { msg ->
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                dismissWithoutUnlock()
            },
            onFailedAttempt = {}
        )
    }

    private fun triggerBiometricAuth() {
        if (unlockedSuccessfully || isFinishing || isDestroyed) return
        LockPromptHelper.authenticateIfEnrolled(
            activity = this,
            prompt = biometricPrompt,
            promptInfo = promptInfo,
            onSuccessReady = {},
            onNoneEnrolled = {
                Toast.makeText(this, "No screen lock or biometric enrolled", Toast.LENGTH_SHORT).show()
                dismissWithoutUnlock()
            },
            onUnavailable = { msg ->
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                dismissWithoutUnlock()
            }
        )
    }

    /** Same contract as LockActivity: one hold per visible screen, released in onDestroy. */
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

    private fun dismissWithoutUnlock() {
        if (targetPackage.isNotBlank()) {
            AppLockAccessibilityService.onPopupPromptDismissed(targetPackage)
            UnlockSessionManager.onLockUiHidden(targetPackage)
        }
        finishWithoutAnimation()
    }

    companion object {
        private const val EXTRA_TARGET_PACKAGE = "extra_target_package"

        fun createIntent(context: Context, packageName: String): Intent {
            return Intent(context, PopupLockActivity::class.java).apply {
                putExtra(EXTRA_TARGET_PACKAGE, packageName)
            }
        }
    }
}
