package com.eli.lan

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "lan_settings")

enum class SearchEngine(
    val displayName: String,
    val baseUrl: String,
    val suggestionUrl: String? = null
) {
    GOOGLE(
        "Google",
        "https://www.google.com/search?q=",
        "https://suggestqueries.google.com/complete/search?client=firefox&q="
    ),
    DUCKDUCKGO(
        "DuckDuckGo",
        "https://duckduckgo.com/?q=",
        "https://duckduckgo.com/ac/?type=list&q="
    ),
    BRAVE(
        "Brave",
        "https://search.brave.com/search?q=",
        "https://search.brave.com/api/suggest?q="
    ),
    BING(
        "Bing",
        "https://www.bing.com/search?q=",
        "https://api.bing.com/osjson.aspx?query="
    ),
    BAIDU(
        "Baidu",
        "https://www.baidu.com/s?wd=",
        "https://suggestion.baidu.com/su?action=opensearch&wd="
    ),
    ECOSIA(
        "Ecosia",
        "https://www.ecosia.org/search?q=",
        "https://ac.ecosia.org/?q="
    )
}

class SettingsManager(private val context: Context) {
    companion object {
        val SEARCH_ENGINE_KEY = stringPreferencesKey("search_engine")
        val LAST_URL_KEY = stringPreferencesKey("last_url")
        val LAST_ARCHIVE_PATH_KEY = stringPreferencesKey("last_archive_path")
        val HOMEPAGE_URL_KEY = stringPreferencesKey("homepage_url")
        val FORCE_DARK_MODE_KEY = booleanPreferencesKey("force_dark_mode")
        val USER_AGENT_TYPE_KEY = stringPreferencesKey("user_agent_type")
        val MAX_TABS_IN_MEMORY_KEY = intPreferencesKey("max_tabs_in_memory")
        val AD_BLOCK_ENABLED_KEY = booleanPreferencesKey("ad_block_enabled")
        val AD_BLOCK_COUNT_KEY = longPreferencesKey("ad_block_count")
        val JAVASCRIPT_ENABLED_KEY = booleanPreferencesKey("javascript_enabled")
        val DO_NOT_TRACK_KEY = booleanPreferencesKey("do_not_track")
        val HTTPS_ONLY_KEY = booleanPreferencesKey("https_only")
        val CLEAR_ON_EXIT_KEY = booleanPreferencesKey("clear_on_exit")
        val SEARCH_SUGGESTIONS_KEY = booleanPreferencesKey("search_suggestions")
        val READER_THEME_KEY = stringPreferencesKey("reader_theme")
        val READER_FONT_SIZE_KEY = intPreferencesKey("reader_font_size")
    }

    val searchEngineFlow: Flow<SearchEngine> = context.dataStore.data
        .map { preferences ->
            val engineName = preferences[SEARCH_ENGINE_KEY] ?: SearchEngine.GOOGLE.name
            try {
                SearchEngine.valueOf(engineName)
            } catch (e: Exception) {
                SearchEngine.GOOGLE
            }
        }

    val lastUrlFlow: Flow<String?> = context.dataStore.data
        .map { preferences -> preferences[LAST_URL_KEY] }

    val lastArchivePathFlow: Flow<String?> = context.dataStore.data
        .map { preferences -> preferences[LAST_ARCHIVE_PATH_KEY] }

    val homepageUrlFlow: Flow<String> = context.dataStore.data
        .map { preferences -> preferences[HOMEPAGE_URL_KEY] ?: "lan://home" }

    val forceDarkModeFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences -> preferences[FORCE_DARK_MODE_KEY] ?: false }

    val userAgentTypeFlow: Flow<String> = context.dataStore.data
        .map { preferences -> preferences[USER_AGENT_TYPE_KEY] ?: "Mobile" }

    val maxTabsInMemoryFlow: Flow<Int> = context.dataStore.data
        .map { preferences -> preferences[MAX_TABS_IN_MEMORY_KEY] ?: 5 }

    val adBlockEnabledFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences -> preferences[AD_BLOCK_ENABLED_KEY] ?: true }

    val adBlockCountFlow: Flow<Long> = context.dataStore.data
        .map { preferences -> preferences[AD_BLOCK_COUNT_KEY] ?: 0L }

    val javascriptEnabledFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences -> preferences[JAVASCRIPT_ENABLED_KEY] ?: true }

    val doNotTrackFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences -> preferences[DO_NOT_TRACK_KEY] ?: true }

    val httpsOnlyFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences -> preferences[HTTPS_ONLY_KEY] ?: false }

    val clearOnExitFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences -> preferences[CLEAR_ON_EXIT_KEY] ?: false }

    val searchSuggestionsFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences -> preferences[SEARCH_SUGGESTIONS_KEY] ?: true }

    val readerThemeFlow: Flow<String> = context.dataStore.data
        .map { preferences -> preferences[READER_THEME_KEY] ?: "Sepia" }

    val readerFontSizeFlow: Flow<Int> = context.dataStore.data
        .map { preferences -> preferences[READER_FONT_SIZE_KEY] ?: 18 }

    suspend fun saveSearchEngine(searchEngine: SearchEngine) {
        context.dataStore.edit { preferences ->
            preferences[SEARCH_ENGINE_KEY] = searchEngine.name
        }
    }

    suspend fun saveLastUrl(url: String) {
        context.dataStore.edit { preferences ->
            preferences[LAST_URL_KEY] = url
        }
    }

    suspend fun saveLastArchivePath(path: String) {
        context.dataStore.edit { preferences ->
            preferences[LAST_ARCHIVE_PATH_KEY] = path
        }
    }

    suspend fun saveHomepageUrl(url: String) {
        context.dataStore.edit { preferences ->
            preferences[HOMEPAGE_URL_KEY] = url
        }
    }

    suspend fun saveForceDarkMode(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[FORCE_DARK_MODE_KEY] = enabled
        }
    }

    suspend fun saveUserAgentType(type: String) {
        context.dataStore.edit { preferences ->
            preferences[USER_AGENT_TYPE_KEY] = type
        }
    }

    suspend fun saveMaxTabsInMemory(limit: Int) {
        context.dataStore.edit { preferences ->
            preferences[MAX_TABS_IN_MEMORY_KEY] = limit
        }
    }

    suspend fun saveAdBlockEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[AD_BLOCK_ENABLED_KEY] = enabled
        }
    }

    suspend fun incrementAdBlockCount(amount: Long = 1L) {
        context.dataStore.edit { preferences ->
            val current = preferences[AD_BLOCK_COUNT_KEY] ?: 0L
            preferences[AD_BLOCK_COUNT_KEY] = current + amount
        }
    }

    suspend fun saveJavascriptEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[JAVASCRIPT_ENABLED_KEY] = enabled
        }
    }

    suspend fun saveDoNotTrack(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[DO_NOT_TRACK_KEY] = enabled
        }
    }

    suspend fun saveHttpsOnly(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[HTTPS_ONLY_KEY] = enabled
        }
    }

    suspend fun saveClearOnExit(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[CLEAR_ON_EXIT_KEY] = enabled
        }
    }

    suspend fun saveSearchSuggestions(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[SEARCH_SUGGESTIONS_KEY] = enabled
        }
    }

    suspend fun saveReaderTheme(theme: String) {
        context.dataStore.edit { preferences ->
            preferences[READER_THEME_KEY] = theme
        }
    }

    suspend fun saveReaderFontSize(size: Int) {
        context.dataStore.edit { preferences ->
            preferences[READER_FONT_SIZE_KEY] = size
        }
    }

    suspend fun clearAllPreferences() {
        context.dataStore.edit { it.clear() }
    }
}
