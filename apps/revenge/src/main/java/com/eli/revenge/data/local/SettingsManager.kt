package com.eli.revenge.data.local

import android.content.Context
import android.os.Build
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.dataStore by preferencesDataStore(name = "revenge_settings")

data class UserSettings(
    val primaryUsername: String = "",
    val primaryToken: String = "",
    val deviceId: String = "",
    val deviceName: String = "",
    val pollIntervalMs: Long = 5000L,
    val notificationFrequencyMs: Long = 5000L,
    val lastRemoteData: String = "{}"
) {
    val isLoggedIn: Boolean get() = primaryUsername.isNotBlank() && primaryToken.isNotBlank()
}

class SettingsManager(private val context: Context) {
    companion object {
        val PRIMARY_USERNAME = stringPreferencesKey("primary_username")
        val PRIMARY_TOKEN = stringPreferencesKey("primary_token")
        val DEVICE_ID = stringPreferencesKey("device_id")
        val DEVICE_NAME = stringPreferencesKey("device_name")
        val POLL_INTERVAL = longPreferencesKey("poll_interval")
        val NOTIF_FREQUENCY = longPreferencesKey("notif_frequency")
        val LAST_REMOTE_DATA = stringPreferencesKey("last_remote_data")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        val storedId = prefs[DEVICE_ID] ?: ""
        val storedName = prefs[DEVICE_NAME] ?: Build.MODEL ?: "Android Device"
        UserSettings(
            primaryUsername = prefs[PRIMARY_USERNAME] ?: "",
            primaryToken = prefs[PRIMARY_TOKEN] ?: "",
            deviceId = storedId,
            deviceName = storedName,
            pollIntervalMs = prefs[POLL_INTERVAL] ?: 5000L,
            notificationFrequencyMs = prefs[NOTIF_FREQUENCY] ?: 5000L,
            lastRemoteData = prefs[LAST_REMOTE_DATA] ?: "{}"
        )
    }

    suspend fun getOrCreateDeviceId(): String {
        var id = ""
        context.dataStore.edit { prefs ->
            val existing = prefs[DEVICE_ID]
            if (existing.isNullOrBlank() || existing == "unknown") {
                val newId = UUID.randomUUID().toString().replace("-", "").take(12)
                prefs[DEVICE_ID] = newId
                id = newId
            } else {
                id = existing
            }
        }
        return id
    }

    suspend fun getDeviceName(): String {
        val prefs = context.dataStore.data.first()
        val name = prefs[DEVICE_NAME]
        return if (!name.isNullOrBlank()) name else (Build.MODEL ?: "Android Device")
    }

    suspend fun savePrimaryAccount(username: String, token: String) {
        context.dataStore.edit { prefs ->
            prefs[PRIMARY_USERNAME] = username
            prefs[PRIMARY_TOKEN] = token
            if (prefs[DEVICE_ID].isNullOrBlank()) {
                prefs[DEVICE_ID] = UUID.randomUUID().toString().replace("-", "").take(12)
            }
            if (prefs[DEVICE_NAME].isNullOrBlank()) {
                prefs[DEVICE_NAME] = Build.MODEL ?: "Android Device"
            }
        }
    }

    suspend fun clearPrimaryAccount() {
        context.dataStore.edit { prefs ->
            prefs.remove(PRIMARY_USERNAME)
            prefs.remove(PRIMARY_TOKEN)
        }
    }

    suspend fun updateDeviceName(name: String) {
        context.dataStore.edit { prefs ->
            prefs[DEVICE_NAME] = name.trim()
        }
    }

    suspend fun updatePollInterval(ms: Long) {
        context.dataStore.edit { prefs ->
            prefs[POLL_INTERVAL] = ms.coerceIn(1000L, 60000L)
        }
    }

    suspend fun updateNotifFrequency(ms: Long) {
        context.dataStore.edit { prefs ->
            prefs[NOTIF_FREQUENCY] = ms.coerceIn(500L, 30000L)
        }
    }

    suspend fun saveRemoteData(json: String) {
        context.dataStore.edit { prefs ->
            prefs[LAST_REMOTE_DATA] = json
        }
    }
}
