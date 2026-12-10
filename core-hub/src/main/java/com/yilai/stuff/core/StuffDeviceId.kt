package com.yilai.stuff.core

import android.content.Context
import android.provider.Settings
import com.yilai.stuff.core.telemetry.StuffTelemetry
import java.security.MessageDigest
import java.util.UUID

/**
 * Stable identity for the account device list.
 *
 * A fresh random id per install meant every reinstall left another "unknown Android" row behind.
 * ANDROID_ID survives reinstalls for the same app signing key, so hashing it gives one row per
 * physical phone that stays put until a factory reset.
 */
object StuffDeviceId {

    private const val KNOWN_BAD_ANDROID_ID = "9774d56d682e549c"

    suspend fun get(context: Context): String {
        val fallback = runCatching { StuffTelemetry.installId(context) }
            .getOrElse { UUID.randomUUID().toString() }
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()
        if (androidId.isNullOrBlank() || androidId.equals(KNOWN_BAD_ANDROID_ID, ignoreCase = true)) {
            return fallback
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("${context.packageName}:$androidId".toByteArray())
        val suffix = digest.take(8).joinToString("") { "%02x".format(it.toInt() and 0xFF) }
        return "dev-$suffix"
    }
}
