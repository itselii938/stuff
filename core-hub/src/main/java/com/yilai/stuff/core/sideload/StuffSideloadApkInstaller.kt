package com.yilai.stuff.core.sideload

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import java.io.File

/**
 * Installs Stuff's own copy of a wrapped or imported APK through a [PackageInstaller] session.
 *
 * Android cannot run an APK out of app-private storage, so the copy inside Stuff's storage is the
 * thing Stuff manages and the system install is only the runnable form of it. Removing the system
 * install leaves the copy behind, and the next launch installs it again from here.
 */
object StuffSideloadApkInstaller {

    const val ACTION_INSTALL_RESULT = "com.yilai.stuff.action.SIDELOAD_APK_RESULT"
    const val EXTRA_STATUS = "com.yilai.stuff.extra.SIDELOAD_APK_STATUS"
    const val EXTRA_MESSAGE = "com.yilai.stuff.extra.SIDELOAD_APK_MESSAGE"

    /** False when the user has not allowed Stuff to install unknown apps. */
    fun canInstall(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        } else {
            true
        }

    fun install(context: Context, apk: File, packageName: String): Result<Unit> {
        if (!apk.isFile) return Result.failure(IllegalStateException("APK copy is missing"))
        val installer = context.packageManager.packageInstaller
        return runCatching {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(packageName)
                setSize(apk.length())
            }
            val sessionId = installer.createSession(params)
            val session = installer.openSession(sessionId)
            try {
                session.openWrite("base.apk", 0L, apk.length()).use { out ->
                    apk.inputStream().use { input -> input.copyTo(out) }
                    session.fsync(out)
                }
                val result = Intent(ACTION_INSTALL_RESULT).setPackage(context.packageName)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val pending = PendingIntent.getBroadcast(context, sessionId, result, flags)
                session.commit(pending.intentSender)
            } catch (e: Exception) {
                runCatching { session.abandon() }
                throw e
            } finally {
                runCatching { session.close() }
            }
        }
    }
}
