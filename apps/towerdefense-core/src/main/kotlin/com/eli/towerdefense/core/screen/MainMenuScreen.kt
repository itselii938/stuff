package com.eli.towerdefense.core.screen

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.math.Rectangle
import com.eli.towerdefense.core.TowerDefenseGame
import com.eli.towerdefense.core.audio.NoOpAudioController
import com.eli.towerdefense.core.audio.SoundId
import com.eli.towerdefense.core.model.*
import com.eli.towerdefense.core.platform.NoOpPlatformBridge
import com.eli.towerdefense.core.render.TacticalShapes
import com.eli.towerdefense.core.render.UiText
import com.eli.towerdefense.core.render.WorldRenderer
import com.eli.towerdefense.core.sim.SimulationWorld

class MainMenuScreen(game: TowerDefenseGame) : BaseScreen(game) {
    private val dioramaWorld = SimulationWorld(
        map = MapCatalog.MAPS[0],
        progressStore = InMemoryProgressStore(),
        audio = NoOpAudioController,
        platform = NoOpPlatformBridge
    ).apply {
        sandboxInfiniteCash = true
        // Place showcase towers for live menu diorama
        placeTower(pads[1].id, TowerId.SENTRY)?.let { upgradeTower(it); upgradeTower(it) }
        placeTower(pads[3].id, TowerId.HOWITZER)?.let { upgradeTower(it) }
        placeTower(pads[8].id, TowerId.SAM)?.let { upgradeTower(it) }
        placeTower(pads[9].id, TowerId.RADAR)
        spawnDemoPack()
    }

    private val renderer = WorldRenderer(game.assets)
    private var demoTimer = 0f

    private val btnOps = Rectangle(140f, 540f, 430f, 92f)
    private val btnSandbox = Rectangle(140f, 425f, 430f, 78f)
    private val btnManual = Rectangle(140f, 325f, 430f, 78f)
    private val btnSettings = Rectangle(140f, 225f, 430f, 78f)

    private fun SimulationWorld.spawnDemoPack() {
        spawnEnemy(EnemyId.BUGGY, 0, hpMultiplier = 1.2f)
        spawnEnemy(EnemyId.TANK, 0, hpMultiplier = 1.4f, startDist = 180f)
        spawnEnemy(EnemyId.INFANTRY, 0, hpMultiplier = 1.1f, startDist = 360f)
        spawnEnemy(EnemyId.CHOPPER, 0, hpMultiplier = 1.1f, startDist = 80f)
    }

    override fun render(delta: Float) {
        clearScreen()
        demoTimer += delta
        if (demoTimer >= 4.2f) {
            demoTimer = 0f
            if (dioramaWorld.enemies.size < 10) dioramaWorld.spawnDemoPack()
        }
        dioramaWorld.stepSimulation(delta.coerceAtMost(0.05f))

        beginDraw()
        renderer.render(
            game.batch, game.shapeDrawer, dioramaWorld,
            selectedTower = null, selectedObstaclePad = null,
            placementTowerId = null, ghostX = 0f, ghostY = 0f, ghostPad = null, ghostActive = false
        )

        // Left gradient scrim for clean readable command menu
        game.shapeDrawer.filledRectangle(0f, 0f, 780f, WorldMetrics.WORLD_HEIGHT, Color(0.04f, 0.06f, 0.09f, 0.84f))
        game.shapeDrawer.filledRectangle(780f, 0f, 4f, WorldMetrics.WORLD_HEIGHT, Color(0.32f, 0.82f, 0.96f, 0.65f))

        // Header
        UiText.drawLeft(game.batch, game.assets.monoSmallFont, "TACTICAL DEFENSE COMMAND // V3.0", 140f, 895f, Color(0.45f, 0.88f, 1f, 0.95f))
        UiText.drawLeft(game.batch, game.assets.titleFont, "TOWER", 140f, 815f, Color.WHITE)
        UiText.drawLeft(game.batch, game.assets.titleFont, "DEFENSE", 140f, 735f, Color(0.42f, 0.90f, 1f, 1f))

        // Campaign Star Count Badge
        val totalStars = MapCatalog.CAMPAIGN_MAPS.sumOf { game.progressStore.getMapProgress(it.index).stars }
        val maxStars = MapCatalog.CAMPAIGN_COUNT * 3
        TacticalShapes.drawPanel(game.batch, game.assets, 140f, 654f, 260f, 44f)
        UiText.drawCentered(game.batch, game.assets.monoSmallFont, "CAMPAIGN STARS: $totalStars / $maxStars", 270f, 676f, Color(1f, 0.85f, 0.32f, 1f))

        // Menu Buttons
        TacticalShapes.drawButton(game.batch, game.assets, btnOps.x, btnOps.y, btnOps.width, btnOps.height, active = true)
        UiText.drawCentered(game.batch, game.assets.headingFont, "OPERATIONS", btnOps.x + btnOps.width * 0.5f, btnOps.y + btnOps.height * 0.5f, Color.WHITE)

        TacticalShapes.drawButton(game.batch, game.assets, btnSandbox.x, btnSandbox.y, btnSandbox.width, btnSandbox.height)
        UiText.drawCentered(game.batch, game.assets.bodyFont, "GENERAL'S SANDBOX", btnSandbox.x + btnSandbox.width * 0.5f, btnSandbox.y + btnSandbox.height * 0.5f, Color(0.88f, 0.94f, 1f, 1f))

        TacticalShapes.drawButton(game.batch, game.assets, btnManual.x, btnManual.y, btnManual.width, btnManual.height)
        UiText.drawCentered(game.batch, game.assets.bodyFont, "FIELD MANUAL", btnManual.x + btnManual.width * 0.5f, btnManual.y + btnManual.height * 0.5f, Color(0.88f, 0.94f, 1f, 1f))

        TacticalShapes.drawButton(game.batch, game.assets, btnSettings.x, btnSettings.y, btnSettings.width, btnSettings.height)
        UiText.drawCentered(game.batch, game.assets.bodyFont, "SETTINGS", btnSettings.x + btnSettings.width * 0.5f, btnSettings.y + btnSettings.height * 0.5f, Color(0.88f, 0.94f, 1f, 1f))

        UiText.drawLeft(game.batch, game.assets.smallFont, "${MapCatalog.CAMPAIGN_COUNT} Operations  |  6 Towers + 12 Specializations  |  11 Unit & Boss Classes", 140f, 110f, Color(0.70f, 0.78f, 0.86f, 0.9f))
        endDraw()
    }

    override fun onTouchDown(wx: Float, wy: Float): Boolean {
        when {
            btnOps.contains(wx, wy) -> {
                game.audio.playSfx(SoundId.UI_CLICK)
                game.showMapSelect(sandboxTab = false)
            }
            btnSandbox.contains(wx, wy) -> {
                game.audio.playSfx(SoundId.UI_CLICK)
                game.showMapSelect(sandboxTab = true)
            }
            btnManual.contains(wx, wy) -> {
                game.audio.playSfx(SoundId.UI_CLICK)
                game.showFieldManual()
            }
            btnSettings.contains(wx, wy) -> {
                game.audio.playSfx(SoundId.UI_CLICK)
                game.showSettings()
            }
        }
        return true
    }

    override fun onBackPressed(): Boolean {
        Gdx.app.exit()
        return true
    }
}
