package com.yilai.stuff

import android.app.Activity
import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

/**
 * Beta builds can live next to the stable package. Android only lets one app handle SMS, so ask
 * once instead of letting both copies fight over it. This only exists in the beta source set, so
 * the stable app has no way to ask at all.
 */
object BetaChannelPrompt {

    private const val STABLE_PACKAGE = "com.yilai.stuff"
    private const val PREFS = "stuff_beta_channel"
    private const val KEY_PROMPTED = "stable_sms_prompted"

    /** The dialog that is up, if any, so it can be taken down with the activity that owns it. */
    private var shown: AlertDialog? = null

    fun maybeShow(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        if (!isPackageInstalled(activity, STABLE_PACKAGE)) return
        if (isDefaultSms(activity, activity.packageName)) return

        val prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_PROMPTED, false)) return

        val dialog = AlertDialog.Builder(activity)
            .setTitle("Stuff stable is installed")
            .setMessage(
                "Only one app can handle SMS at a time. Use Stuff Beta for SMS, " +
                    "or let the stable copy keep it."
            )
            .setPositiveButton("Use Stuff Beta") { _, _ ->
                prefs.edit().putBoolean(KEY_PROMPTED, true).apply()
                requestSmsRole(activity)
            }
            .setNegativeButton("Keep stable") { _, _ ->
                prefs.edit().putBoolean(KEY_PROMPTED, true).apply()
            }
            .setOnCancelListener {
                prefs.edit().putBoolean(KEY_PROMPTED, true).apply()
            }
            .create()
        shown?.dismiss()
        shown = dialog
        // The launch screen is destroyed far more often than this question gets answered: a crash
        // and its relaunch, a recovery restart, the user backing out. A dialog window that outlives
        // its activity is the leak the system reports as WindowLeaked, and the stale token is what
        // makes the next dialog on that screen fail.
        (activity as? LifecycleOwner)?.lifecycle?.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                runCatching { dialog.dismiss() }
                if (shown === dialog) shown = null
            }
        })
        dialog.show()
    }

    fun requestSmsRole(activity: Activity) {
        runCatching {
            val roleManager = activity.getSystemService(RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_SMS)) {
                if (!roleManager.isRoleHeld(RoleManager.ROLE_SMS)) {
                    @Suppress("DEPRECATION")
                    activity.startActivityForResult(
                        roleManager.createRequestRoleIntent(RoleManager.ROLE_SMS),
                        SMS_ROLE_REQUEST
                    )
                }
                return
            }
            val intent = Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT)
                .putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, activity.packageName)
            activity.startActivity(intent)
        }
    }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean =
        runCatching { context.packageManager.getPackageInfo(packageName, 0) }.isSuccess

    private fun isDefaultSms(context: Context, packageName: String): Boolean =
        Telephony.Sms.getDefaultSmsPackage(context) == packageName

    private const val SMS_ROLE_REQUEST = 4102
}
