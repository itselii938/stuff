package com.eli.towerdefense.core.model

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Preferences

data class GameSettings(
    val sfxVolume: Float = 0.85f,
    val musicVolume: Float = 0.65f,
    val hapticsEnabled: Boolean = true,
    val panicButtonEnabled: Boolean = false,
    val autoStartWaves: Boolean = false
)

data class MapProgress(
    val beaten: Boolean = false,
    val stars: Int = 0,
    val bestWave: Int = 0,
    val bestLives: Int = 0
)

interface ProgressStore {
    fun loadSettings(): GameSettings
    fun saveSettings(settings: GameSettings)
    fun isMapUnlocked(mapIndex: Int): Boolean
    fun getMapProgress(mapIndex: Int): MapProgress
    fun recordMapAttempt(mapIndex: Int, waveReached: Int, livesRemaining: Int, maxLives: Int, victory: Boolean)
    fun resetAllProgress()
}

class InMemoryProgressStore : ProgressStore {
    private var settings = GameSettings()
    private val progress = mutableMapOf<Int, MapProgress>()

    override fun loadSettings(): GameSettings = settings
    override fun saveSettings(settings: GameSettings) {
        this.settings = settings
    }

    override fun isMapUnlocked(mapIndex: Int): Boolean {
        val map = MapCatalog.MAPS.firstOrNull { it.index == mapIndex } ?: return true
        if (map.isSandbox) return true
        val prevIndex = MapCatalog.previousCampaignMapIndex(mapIndex) ?: return true
        return getMapProgress(prevIndex).beaten
    }

    override fun getMapProgress(mapIndex: Int): MapProgress = progress[mapIndex] ?: MapProgress()

    override fun recordMapAttempt(mapIndex: Int, waveReached: Int, livesRemaining: Int, maxLives: Int, victory: Boolean) {
        val prev = getMapProgress(mapIndex)
        val earnedStars = if (!victory) 0 else when {
            livesRemaining >= maxLives -> 3
            livesRemaining >= maxLives / 2 -> 2
            else -> 1
        }
        progress[mapIndex] = MapProgress(
            beaten = prev.beaten || victory,
            stars = maxOf(prev.stars, earnedStars),
            bestWave = maxOf(prev.bestWave, waveReached),
            bestLives = maxOf(prev.bestLives, if (victory) livesRemaining else 0)
        )
    }

    override fun resetAllProgress() {
        progress.clear()
    }
}

class GdxPreferencesStore : ProgressStore {
    private val prefs: Preferences by lazy { Gdx.app.getPreferences("tower_defense_v3") }
    private val legacyPrefs: Preferences by lazy { Gdx.app.getPreferences("tower_defense_save") }

    init {
        // One-time gentle migration of beaten flags from v2 SharedPreferences
        runCatching {
            if (!prefs.getBoolean("migrated_v2", false)) {
                for (i in 0 until 3) {
                    if (legacyPrefs.getBoolean("map_beaten_$i", false)) {
                        prefs.putBoolean("map_beaten_$i", true)
                        prefs.putInteger("map_stars_$i", maxOf(1, prefs.getInteger("map_stars_$i", 0)))
                    }
                }
                prefs.putBoolean("migrated_v2", true)
                prefs.flush()
            }
        }
    }

    private fun sanitizeVolume(value: Float, default: Float): Float =
        if (value.isFinite()) value.coerceIn(0f, 1f) else default

    override fun loadSettings(): GameSettings = GameSettings(
        sfxVolume = sanitizeVolume(runCatching { prefs.getFloat("set_sfx", 0.85f) }.getOrDefault(0.85f), 0.85f),
        musicVolume = sanitizeVolume(runCatching { prefs.getFloat("set_bgm", 0.65f) }.getOrDefault(0.65f), 0.65f),
        hapticsEnabled = runCatching { prefs.getBoolean("set_haptics", true) }.getOrDefault(true),
        panicButtonEnabled = runCatching { prefs.getBoolean("set_panic", false) }.getOrDefault(false),
        autoStartWaves = runCatching { prefs.getBoolean("set_autowave", false) }.getOrDefault(false)
    )

    override fun saveSettings(settings: GameSettings) {
        prefs.putFloat("set_sfx", sanitizeVolume(settings.sfxVolume, 0.85f))
        prefs.putFloat("set_bgm", sanitizeVolume(settings.musicVolume, 0.65f))
        prefs.putBoolean("set_haptics", settings.hapticsEnabled)
        prefs.putBoolean("set_panic", settings.panicButtonEnabled)
        prefs.putBoolean("set_autowave", settings.autoStartWaves)
        prefs.flush()
    }

    override fun isMapUnlocked(mapIndex: Int): Boolean {
        val map = MapCatalog.MAPS.firstOrNull { it.index == mapIndex } ?: return true
        if (map.isSandbox) return true
        val prevIndex = MapCatalog.previousCampaignMapIndex(mapIndex) ?: return true
        return getMapProgress(prevIndex).beaten
    }

    override fun getMapProgress(mapIndex: Int): MapProgress = MapProgress(
        beaten = runCatching { prefs.getBoolean("map_beaten_$mapIndex", false) }.getOrDefault(false),
        stars = runCatching { prefs.getInteger("map_stars_$mapIndex", 0) }.getOrDefault(0),
        bestWave = runCatching { prefs.getInteger("map_best_wave_$mapIndex", 0) }.getOrDefault(0),
        bestLives = runCatching { prefs.getInteger("map_best_lives_$mapIndex", 0) }.getOrDefault(0)
    )

    override fun recordMapAttempt(mapIndex: Int, waveReached: Int, livesRemaining: Int, maxLives: Int, victory: Boolean) {
        val prev = getMapProgress(mapIndex)
        val earnedStars = if (!victory) 0 else when {
            livesRemaining >= maxLives -> 3
            livesRemaining >= maxLives / 2 -> 2
            else -> 1
        }
        prefs.putBoolean("map_beaten_$mapIndex", prev.beaten || victory)
        prefs.putInteger("map_stars_$mapIndex", maxOf(prev.stars, earnedStars))
        prefs.putInteger("map_best_wave_$mapIndex", maxOf(prev.bestWave, waveReached))
        if (victory) {
            prefs.putInteger("map_best_lives_$mapIndex", maxOf(prev.bestLives, livesRemaining))
        }
        prefs.flush()
    }

    override fun resetAllProgress() {
        val savedSettings = loadSettings()
        prefs.clear()
        prefs.putBoolean("migrated_v2", true)
        saveSettings(savedSettings)
    }
}
