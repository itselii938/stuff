package com.eli.hotspot

import android.content.Context
import java.security.SecureRandom

/**
 * The friendly hotspot name/password shown between Stuff phones. The real AndroidShare
 * credentials are system-generated and immutable; Stuff swaps the friendly password for the
 * real one under the hood when joining.
 */
object HotspotIdentity {
    private const val PREFS = "stuff_hotspot_identity"
    private const val KEY_NAME = "friendly_name"
    private const val KEY_PASS = "friendly_pass"

    fun name(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_NAME, null)?.takeIf { it.isNotBlank() } ?: "Stuff Hotspot"

    fun password(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_PASS, null)
        if (!existing.isNullOrBlank()) return existing
        val alphabet = "abcdefghjkmnpqrstuvwxyzABCDEFGHJKMNPQRSTUVWXYZ23456789"
        val random = SecureRandom()
        val generated = (1..10).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
        prefs.edit().putString(KEY_PASS, generated).apply()
        return generated
    }

    fun save(context: Context, name: String, password: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_NAME, name.trim().ifBlank { "Stuff Hotspot" })
            .putString(KEY_PASS, password.trim().ifBlank { this.password(context) })
            .apply()
    }
}
