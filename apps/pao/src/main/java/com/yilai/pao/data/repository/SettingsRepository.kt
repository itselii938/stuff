package com.yilai.pao.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "pao_settings")

class SettingsRepository(private val context: Context) {

    companion object {
        private val KEY_DEEPSEEK_API_KEY = stringPreferencesKey("deepseek_api_key")
        private val KEY_DEEPSEEK_MODEL = stringPreferencesKey("deepseek_model")
        private val KEY_UNIT_SYSTEM = stringPreferencesKey("unit_system") // "METRIC" or "IMPERIAL"
        private val KEY_VOICE_COACHING = booleanPreferencesKey("voice_coaching_enabled")
        private val KEY_WEEKLY_GOAL = intPreferencesKey("weekly_mileage_goal")
        private val KEY_AI_COACH_TONE = stringPreferencesKey("ai_coach_tone")
        private val KEY_AUTO_PAUSE = booleanPreferencesKey("auto_pause_enabled")
        private val KEY_AUTO_TRIM = booleanPreferencesKey("auto_trim_enabled")
    }

    val deepSeekApiKeyFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[KEY_DEEPSEEK_API_KEY] ?: ""
    }

    val deepSeekModelFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[KEY_DEEPSEEK_MODEL] ?: "deepseek-chat"
    }

    val unitSystemFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[KEY_UNIT_SYSTEM] ?: "METRIC"
    }

    val voiceCoachingFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[KEY_VOICE_COACHING] ?: true
    }

    val weeklyGoalFlow: Flow<Int> = context.dataStore.data.map { preferences ->
        preferences[KEY_WEEKLY_GOAL] ?: 25
    }

    val aiCoachToneFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[KEY_AI_COACH_TONE] ?: "Encouraging"
    }

    val autoPauseFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[KEY_AUTO_PAUSE] ?: true
    }

    val autoTrimFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[KEY_AUTO_TRIM] ?: true
    }

    suspend fun setDeepSeekApiKey(apiKey: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_DEEPSEEK_API_KEY] = apiKey.trim()
        }
    }

    suspend fun setDeepSeekModel(model: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_DEEPSEEK_MODEL] = model
        }
    }

    suspend fun setUnitSystem(unitSystem: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_UNIT_SYSTEM] = unitSystem
        }
    }

    suspend fun setVoiceCoaching(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_VOICE_COACHING] = enabled
        }
    }

    suspend fun setWeeklyGoal(goalKm: Int) {
        context.dataStore.edit { preferences ->
            preferences[KEY_WEEKLY_GOAL] = goalKm
        }
    }

    suspend fun setAiCoachTone(tone: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_AI_COACH_TONE] = tone
        }
    }

    suspend fun setAutoPause(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_AUTO_PAUSE] = enabled
        }
    }

    suspend fun setAutoTrim(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_AUTO_TRIM] = enabled
        }
    }
}
