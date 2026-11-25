package com.eli.translate

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.mlkit.nl.translate.TranslateLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "translate_settings")

class SettingsManager(private val context: Context) {

    companion object {
        private val SOURCE_LANG_KEY = stringPreferencesKey("source_lang")
        private val TARGET_LANG_KEY = stringPreferencesKey("target_lang")
        private val PINNED_LANGS_KEY = stringSetPreferencesKey("pinned_langs")
    }

    val sourceLang: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[SOURCE_LANG_KEY] ?: TranslateLanguage.ENGLISH
    }

    val targetLang: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[TARGET_LANG_KEY] ?: TranslateLanguage.SPANISH
    }

    val pinnedLanguages: Flow<List<String>> = context.dataStore.data.map { preferences ->
        // DataStore Set doesn't maintain order. 
        // We'll store as a comma-separated list in a String to maintain reordering.
        val listString = preferences[stringPreferencesKey("pinned_langs_list")] ?: ""
        if (listString.isEmpty()) emptyList() else listString.split(",")
    }

    suspend fun saveLanguages(source: String, target: String) {
        context.dataStore.edit { preferences ->
            preferences[SOURCE_LANG_KEY] = source
            preferences[TARGET_LANG_KEY] = target
        }
    }

    suspend fun savePinnedLanguages(languages: List<String>) {
        context.dataStore.edit { preferences ->
            preferences[stringPreferencesKey("pinned_langs_list")] = languages.joinToString(",")
        }
    }
}
