package com.yilai.lock.ui.lock

import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.lang.ref.WeakReference

internal object LockUiRegistry {
    private var activeRef: WeakReference<Activity>? = null

    fun register(activity: Activity) {
        activeRef = WeakReference(activity)
    }

    fun unregister(activity: Activity) {
        if (activeRef?.get() === activity) {
            activeRef = null
        }
    }

    fun dismissActive() {
        val activity = activeRef?.get() ?: return
        activeRef = null
        if (!activity.isFinishing && !activity.isDestroyed) {
            activity.runOnUiThread {
                activity.finishWithoutAnimation()
            }
        }
    }
}

internal fun Activity.finishWithoutAnimation() {
    finish()
    if (Build.VERSION.SDK_INT >= 34) {
        overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
    } else {
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}

internal object LockPromptHelper {

    fun resolveAppLabel(context: Context, packageName: String): String {
        if (packageName.isBlank()) return "Protected App"
        return runCatching {
            val info = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(info).toString().ifBlank { packageName }
        }.getOrDefault(packageName)
    }

    fun buildPromptInfo(appLabel: String): BiometricPrompt.PromptInfo {
        return BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock $appLabel")
            .setSubtitle("Authenticate with biometrics or device credential")
            .setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
            .setConfirmationRequired(false)
            .build()
    }

    fun createBiometricPrompt(
        activity: FragmentActivity,
        onSucceeded: () -> Unit,
        onCanceled: () -> Unit,
        onRecoverableError: (String) -> Unit,
        onFailedAttempt: () -> Unit
    ): BiometricPrompt {
        val executor = ContextCompat.getMainExecutor(activity)
        return BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    onSucceeded()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    when (errorCode) {
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_CANCELED,
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON -> onCanceled()
                        else -> onRecoverableError(
                            errString.toString().ifBlank { "Authentication error. Tap Unlock to try again." }
                        )
                    }
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                    onFailedAttempt()
                }
            }
        )
    }

    fun authenticateIfEnrolled(
        activity: FragmentActivity,
        prompt: BiometricPrompt,
        promptInfo: BiometricPrompt.PromptInfo,
        onSuccessReady: () -> Unit,
        onNoneEnrolled: () -> Unit,
        onUnavailable: (String) -> Unit
    ) {
        when (BiometricManager.from(activity).canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)) {
            BiometricManager.BIOMETRIC_SUCCESS -> {
                onSuccessReady()
                prompt.authenticate(promptInfo)
            }
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> onNoneEnrolled()
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
                onUnavailable("Biometric hardware is temporarily unavailable. Try again.")
            else -> onUnavailable("Authentication is unavailable right now.")
        }
    }
}
