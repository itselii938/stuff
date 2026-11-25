package com.eli.towerdefense.core

import com.badlogic.gdx.Game
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.eli.towerdefense.core.audio.BgmMode
import com.eli.towerdefense.core.audio.LibGdxAudioController
import com.eli.towerdefense.core.model.GameSettings
import com.eli.towerdefense.core.model.GdxPreferencesStore
import com.eli.towerdefense.core.model.MapCatalog
import com.eli.towerdefense.core.model.ProgressStore
import com.eli.towerdefense.core.platform.NoOpPlatformBridge
import com.eli.towerdefense.core.platform.PlatformBridge
import com.eli.towerdefense.core.render.AssetBank
import com.eli.towerdefense.core.screen.*
import space.earlygrey.shapedrawer.ShapeDrawer

class TowerDefenseGame(
    val platform: PlatformBridge = NoOpPlatformBridge
) : Game() {
    lateinit var assets: AssetBank
        private set
    lateinit var batch: SpriteBatch
        private set
    lateinit var shapeDrawer: ShapeDrawer
        private set
    lateinit var audio: LibGdxAudioController
        private set
    lateinit var progressStore: ProgressStore
        private set
    var settings: GameSettings = GameSettings()
        private set

    override fun create() {
        Gdx.input.setCatchKey(Input.Keys.BACK, true)

        progressStore = GdxPreferencesStore()
        settings = progressStore.loadSettings()
        platform.setPanicButtonEnabled(settings.panicButtonEnabled)

        assets = AssetBank()
        batch = SpriteBatch()
        shapeDrawer = assets.createShapeDrawer(batch)
        audio = LibGdxAudioController(settings.sfxVolume, settings.musicVolume).apply {
            loadAll()
            setBgmMode(BgmMode.PREP)
        }

        showMainMenu()
    }

    fun updateSettings(newSettings: GameSettings) {
        settings = newSettings
        progressStore.saveSettings(newSettings)
        audio.setVolumes(newSettings.sfxVolume, newSettings.musicVolume)
        platform.setPanicButtonEnabled(newSettings.panicButtonEnabled)
    }

    override fun render() {
        audio.update(Gdx.graphics.deltaTime)
        super.render()
    }

    fun showMainMenu() {
        audio.setBgmMode(BgmMode.PREP)
        switchScreen(MainMenuScreen(this))
    }

    fun showMapSelect(sandboxTab: Boolean = false) {
        audio.setBgmMode(BgmMode.PREP)
        switchScreen(MapSelectScreen(this, initialSandboxTab = sandboxTab))
    }

    fun showFieldManual() {
        switchScreen(FieldManualScreen(this))
    }

    fun showSettings() {
        switchScreen(SettingsScreen(this))
    }

    fun startOperation(mapIndex: Int) {
        val safeIdx = mapIndex.coerceIn(0, MapCatalog.MAPS.lastIndex)
        switchScreen(GameScreen(this, MapCatalog.MAPS[safeIdx]))
    }

    private fun switchScreen(next: com.badlogic.gdx.Screen) {
        val old = getScreen()
        setScreen(next)
        old?.dispose()
    }

    override fun dispose() {
        getScreen()?.dispose()
        audio.dispose()
        batch.dispose()
        assets.dispose()
    }
}
