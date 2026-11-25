package com.eli.towerdefense.core.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.math.Rectangle
import com.eli.towerdefense.core.TowerDefenseGame
import com.eli.towerdefense.core.audio.SoundId
import com.eli.towerdefense.core.model.WorldMetrics
import com.eli.towerdefense.core.platform.HapticKind
import com.eli.towerdefense.core.render.TacticalShapes
import com.eli.towerdefense.core.render.UiText

class SettingsScreen(game: TowerDefenseGame) : BaseScreen(game) {
    private val btnBack = Rectangle(54f, 976f, 180f, 64f)
    private val sfxDown = Rectangle(1120f, 770f, 80f, 64f)
    private val sfxUp = Rectangle(1490f, 770f, 80f, 64f)
    private val bgmDown = Rectangle(1120f, 660f, 80f, 64f)
    private val bgmUp = Rectangle(1490f, 660f, 80f, 64f)
    private val btnHaptics = Rectangle(1120f, 545f, 450f, 68f)
    private val btnPanic = Rectangle(1120f, 435f, 450f, 68f)
    private val btnAutoWave = Rectangle(1120f, 325f, 450f, 68f)
    private val btnReset = Rectangle(640f, 145f, 640f, 76f)

    private var confirmReset = false

    override fun render(delta: Float) {
        clearScreen(0.05f, 0.08f, 0.11f)
        beginDraw()

        game.shapeDrawer.filledRectangle(0f, 945f, WorldMetrics.WORLD_WIDTH, 135f, Color(0.07f, 0.10f, 0.14f, 1f))
        game.shapeDrawer.filledRectangle(0f, 943f, WorldMetrics.WORLD_WIDTH, 3f, Color(0.28f, 0.72f, 0.88f, 0.55f))
        TacticalShapes.drawButton(game.batch, game.assets, btnBack.x, btnBack.y, btnBack.width, btnBack.height)
        UiText.drawCentered(game.batch, game.assets.bodyFont, "BACK", btnBack.x + btnBack.width * 0.5f, btnBack.y + btnBack.height * 0.5f)
        UiText.drawCentered(game.batch, game.assets.headingFont, "COMMAND SETTINGS", WorldMetrics.WORLD_WIDTH * 0.5f, 1008f)

        TacticalShapes.drawPanel(game.batch, game.assets, 280f, 265f, 1360f, 620f)
        val s = game.settings

        drawStepperRow("Sound Effects Volume", "${(s.sfxVolume * 100).toInt()}%", sfxDown, sfxUp)
        drawStepperRow("Adaptive Music Volume", "${(s.musicVolume * 100).toInt()}%", bgmDown, bgmUp)
        drawToggleRow("Haptic Feedback (Vibration)", if (s.hapticsEnabled) "ENABLED" else "DISABLED", s.hapticsEnabled, btnHaptics)
        drawToggleRow("Volume-Down Quick Hide (Panic Button)", if (s.panicButtonEnabled) "ENABLED" else "DISABLED", s.panicButtonEnabled, btnPanic)
        drawToggleRow("Auto-Start Next Wave Faster", if (s.autoStartWaves) "ENABLED" else "DISABLED", s.autoStartWaves, btnAutoWave)

        TacticalShapes.drawButton(game.batch, game.assets, btnReset.x, btnReset.y, btnReset.width, btnReset.height, active = confirmReset)
        val resetLabel = if (confirmReset) "TAP AGAIN TO WIPE CAMPAIGN STARS & PROGRESS" else "RESET CAMPAIGN PROGRESS"
        UiText.drawCentered(game.batch, game.assets.bodyFont, resetLabel, btnReset.x + btnReset.width * 0.5f, btnReset.y + btnReset.height * 0.5f, if (confirmReset) Color(1f, 0.4f, 0.35f, 1f) else Color.WHITE)

        endDraw()
    }

    private fun drawStepperRow(label: String, valueText: String, down: Rectangle, up: Rectangle) {
        val cy = down.y + down.height * 0.5f
        UiText.drawLeft(game.batch, game.assets.headingFont, label, 340f, cy)
        TacticalShapes.drawButton(game.batch, game.assets, down.x, down.y, down.width, down.height)
        UiText.drawCentered(game.batch, game.assets.headingFont, "-", down.x + down.width * 0.5f, cy)
        TacticalShapes.drawPanel(game.batch, game.assets, down.x + down.width + 16f, down.y, up.x - (down.x + down.width) - 32f, down.height)
        UiText.drawCentered(game.batch, game.assets.monoFont, valueText, (down.x + down.width + up.x) * 0.5f, cy, Color(0.45f, 0.90f, 1f, 1f))
        TacticalShapes.drawButton(game.batch, game.assets, up.x, up.y, up.width, up.height)
        UiText.drawCentered(game.batch, game.assets.headingFont, "+", up.x + up.width * 0.5f, cy)
    }

    private fun drawToggleRow(label: String, stateText: String, active: Boolean, btn: Rectangle) {
        val cy = btn.y + btn.height * 0.5f
        UiText.drawLeft(game.batch, game.assets.headingFont, label, 340f, cy)
        TacticalShapes.drawButton(game.batch, game.assets, btn.x, btn.y, btn.width, btn.height, active = active)
        UiText.drawCentered(game.batch, game.assets.bodyFont, stateText, btn.x + btn.width * 0.5f, cy, if (active) Color(0.55f, 1f, 0.78f, 1f) else Color.LIGHT_GRAY)
    }

    override fun onTouchDown(wx: Float, wy: Float): Boolean {
        val s = game.settings
        when {
            btnBack.contains(wx, wy) -> {
                game.audio.playSfx(SoundId.UI_CLICK)
                game.showMainMenu()
            }
            sfxDown.contains(wx, wy) -> {
                game.updateSettings(s.copy(sfxVolume = (s.sfxVolume - 0.1f).coerceIn(0f, 1f)))
                game.audio.playSfx(SoundId.UI_CLICK)
            }
            sfxUp.contains(wx, wy) -> {
                game.updateSettings(s.copy(sfxVolume = (s.sfxVolume + 0.1f).coerceIn(0f, 1f)))
                game.audio.playSfx(SoundId.UI_CLICK)
            }
            bgmDown.contains(wx, wy) -> {
                game.updateSettings(s.copy(musicVolume = (s.musicVolume - 0.1f).coerceIn(0f, 1f)))
                game.audio.playSfx(SoundId.UI_CLICK)
            }
            bgmUp.contains(wx, wy) -> {
                game.updateSettings(s.copy(musicVolume = (s.musicVolume + 0.1f).coerceIn(0f, 1f)))
                game.audio.playSfx(SoundId.UI_CLICK)
            }
            btnHaptics.contains(wx, wy) -> {
                val next = !s.hapticsEnabled
                game.updateSettings(s.copy(hapticsEnabled = next))
                game.audio.playSfx(SoundId.UI_CLICK)
                if (next) game.platform.triggerHaptic(HapticKind.MEDIUM)
            }
            btnPanic.contains(wx, wy) -> {
                game.updateSettings(s.copy(panicButtonEnabled = !s.panicButtonEnabled))
                game.audio.playSfx(SoundId.UI_CLICK)
            }
            btnAutoWave.contains(wx, wy) -> {
                game.updateSettings(s.copy(autoStartWaves = !s.autoStartWaves))
                game.audio.playSfx(SoundId.UI_CLICK)
            }
            btnReset.contains(wx, wy) -> {
                if (!confirmReset) {
                    confirmReset = true
                    game.audio.playSfx(SoundId.UI_CLICK)
                } else {
                    confirmReset = false
                    game.progressStore.resetAllProgress()
                    game.audio.playSfx(SoundId.SELL)
                }
            }
            else -> confirmReset = false
        }
        return true
    }

    override fun onBackPressed(): Boolean {
        game.showMainMenu()
        return true
    }
}
