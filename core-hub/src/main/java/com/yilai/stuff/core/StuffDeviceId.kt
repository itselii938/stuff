package com.yilai.stuff.core

import android.content.Context
import android.provider.Settings
import java.security.MessageDigest
import java.util.UUID

/**
 * Stable identity for the account device list.
 *
 * A fresh random id per install meant every reinstall left another "unknown Android" row behind.
 * ANDROID_ID survives reinstalls for the same app signing key, so hashing it gives one row per
 * physical phone that stays put until a factory reset.
 *
 * This is identity, not analytics. The stable app has no usage reporting at all and still needs
 * this, so the fallback id lives here rather than inside the telemetry module.
 */
object StuffDeviceId {

    private const val KNOWN_BAD_ANDROID_ID = "9774d56d682e549c"
    private const val PREFS = "stuff_device"
    private const val KEY_FALLBACK = "fallback_id"

    suspend fun get(context: Context): String {
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()
        if (androidId.isNullOrBlank() || androidId.equals(KNOWN_BAD_ANDROID_ID, ignoreCase = true)) {
            return fallbackId(context)
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("${context.packageName}:$androidId".toByteArray())
        val suffix = digest.take(8).joinToString("") { "%02x".format(it.toInt() and 0xFF) }
        return "dev-$suffix"
    }

    private fun fallbackId(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString(KEY_FALLBACK, null)?.let { return it }
        val fresh = "dev-" + UUID.randomUUID().toString().replace("-", "").take(16)
        prefs.edit().putString(KEY_FALLBACK, fresh).apply()
        return fresh
    }
}
