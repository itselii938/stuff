package com.eli.towerdefense.core.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.math.Rectangle
import com.eli.towerdefense.core.TowerDefenseGame
import com.eli.towerdefense.core.audio.BgmMode
import com.eli.towerdefense.core.audio.SoundId
import com.eli.towerdefense.core.model.*
import com.eli.towerdefense.core.render.TacticalShapes
import com.eli.towerdefense.core.render.UiText
import com.eli.towerdefense.core.render.WorldRenderer
import com.eli.towerdefense.core.sim.PadState
import com.eli.towerdefense.core.sim.SimulationWorld
import com.eli.towerdefense.core.sim.TowerEntity
import kotlin.random.Random

class GameScreen(
    game: TowerDefenseGame,
    private val mapDef: MapDefinition
) : BaseScreen(game) {

    private var world = createWorld()
    private val renderer = WorldRenderer(game.assets)

    // Selection & Placement State
    private var selectedTower: TowerEntity? = null
    private var selectedObstaclePad: PadState? = null
    private var placementTowerId: TowerId? = null
    private var draggingFromDock = false
    private var ghostX = 0f
    private var ghostY = 0f
    private var ghostPad: PadState? = null
    private var ghostActive = false

    // Sandbox UI state
    private var sandboxDrawerOpen = mapDef.isSandbox

    // Top HUD hitboxes
    private val btnSpeed = Rectangle(1694f, 1004f, 92f, 62f)
    private val btnPause = Rectangle(1798f, 1004f, 92f, 62f)
    private val btnWaveAction = Rectangle(730f, 1004f, 240f, 62f)

    // Dock hitboxes
    private val dockCards: List<Pair<TowerId, Rectangle>> = TowerCatalog.ORDERED.mapIndexed { idx, def ->
        val cardW = 196f
        val cardH = 148f
        val x = WorldMetrics.PLAYABLE_WIDTH + 14f
        val y = WorldMetrics.PLAYABLE_HEIGHT - 160f - idx * 160f
        def.id to Rectangle(x, y, cardW, cardH)
    }

    // Dynamic contextual hitboxes
    private val inspPanelRect = Rectangle()
    private val inspClose = Rectangle()
    private val inspPriority = Rectangle()
    private val inspUpgradeA = Rectangle()
    private val inspUpgradeB = Rectangle()
    private val inspSell = Rectangle()

    private val obsPanelRect = Rectangle()
    private val obsClearBtn = Rectangle()
    private val obsCancelBtn = Rectangle()

    // Pause / End overlay buttons
    private val modalBtn1 = Rectangle(760f, 540f, 400f, 84f)
    private val modalBtn2 = Rectangle(760f, 435f, 400f, 84f)
    private val modalBtn3 = Rectangle(760f, 330f, 400f, 84f)

    // Sandbox controls
    private val sbPanelRect = Rectangle(14f, 536f, 340f, 374f)
    private val sbToggleBtn = Rectangle(14f, 922f, 250f, 52f)
    private val sbEnemyBtn = Rectangle(28f, 840f, 312f, 56f)
    private val sbCountDown = Rectangle(28f, 772f, 72f, 54f)
    private val sbCountUp = Rectangle(268f, 772f, 72f, 54f)
    private val sbGapDown = Rectangle(28f, 704f, 72f, 54f)
    private val sbGapUp = Rectangle(268f, 704f, 72f, 54f)
    private val sbCashToggle = Rectangle(28f, 636f, 312f, 54f)
    private val sbSpawnBtn = Rectangle(28f, 554f, 312f, 62f)

    private fun createWorld(): SimulationWorld = SimulationWorld(
        map = mapDef,
        progressStore = game.progressStore,
        audio = game.audio,
        platform = game.platform,
        autoStartWaves = game.settings.autoStartWaves
    )

    override fun show() {
        super.show()
        game.audio.setBgmMode(BgmMode.PREP)
    }

    override fun pause() {
        if (!world.isWin && !world.isLose) {
            world.isPaused = true
        }
    }

    override fun render(delta: Float) {
        clearScreen(0.04f, 0.06f, 0.08f)
        world.update(delta)

        // Apply subtle screen shake only to battlefield camera
        val shake = world.screenShake
        if (shake > 0.1f) {
            camera.position.set(
                WorldMetrics.WORLD_WIDTH * 0.5f + (Random.nextFloat() * 2f - 1f) * shake,
                WorldMetrics.WORLD_HEIGHT * 0.5f + (Random.nextFloat() * 2f - 1f) * shake,
                0f
            )
        } else {
            camera.position.set(WorldMetrics.WORLD_WIDTH * 0.5f, WorldMetrics.WORLD_HEIGHT * 0.5f, 0f)
        }

        beginDraw()
        renderer.render(
            game.batch, game.shapeDrawer, world,
            selectedTower, selectedObstaclePad,
            placementTowerId, ghostX, ghostY, ghostPad, ghostActive
        )

        // Reset camera position so HUD stays crisp and unshaken
        if (shake > 0.1f) {
            camera.position.set(WorldMetrics.WORLD_WIDTH * 0.5f, WorldMetrics.WORLD_HEIGHT * 0.5f, 0f)
            camera.update()
            game.batch.projectionMatrix = camera.combined
        }

        renderHud()
        endDraw()
    }

    private fun renderHud() {
        // 1. Top Status Bar
        game.shapeDrawer.filledRectangle(0f, WorldMetrics.PLAYABLE_HEIGHT, WorldMetrics.WORLD_WIDTH, WorldMetrics.HUD_TOP_HEIGHT, Color(0.06f, 0.08f, 0.11f, 0.96f))
        game.shapeDrawer.filledRectangle(0f, WorldMetrics.PLAYABLE_HEIGHT, WorldMetrics.WORLD_WIDTH, 3f, Color(0.28f, 0.72f, 0.88f, 0.65f))

        val cashStr = if (world.sandboxInfiniteCash) "$ INF" else "$${world.cash}"
        UiText.drawLeft(game.batch, game.assets.monoFont, cashStr, 28f, 1036f, Color(1f, 0.85f, 0.30f, 1f))

        val livesStr = if (mapDef.isSandbox) "LEAKS: ${world.leakCount}" else "HQ: ${world.lives}/${mapDef.startingLives}"
        val livesColor = if (!mapDef.isSandbox && world.lives <= 5) Color(1f, 0.35f, 0.30f, 1f) else Color(0.48f, 0.96f, 0.65f, 1f)
        UiText.drawLeft(game.batch, game.assets.monoFont, livesStr, 235f, 1036f, livesColor)

        val waveStr = if (mapDef.isSandbox) "WAVE ${world.currentWave}" else "WAVE ${world.currentWave}/${mapDef.waves.size}"
        UiText.drawLeft(game.batch, game.assets.monoFont, waveStr, 465f, 1036f, Color.WHITE)

        // Wave Start / Early Call Button
        if (mapDef.isSandbox || (!world.isWaveActive && world.currentWave < mapDef.waves.size) || world.isCountdownActive) {
            val isEarly = world.isCountdownActive && !mapDef.isSandbox
            val label = when {
                isEarly -> "CALL (${world.countdownTimer.toInt() + 1}s) +$${(15 + world.countdownTimer * 5f).toInt()}"
                mapDef.isSandbox -> "SPAWN WAVE"
                else -> "START WAVE"
            }
            TacticalShapes.drawButton(game.batch, game.assets, btnWaveAction.x, btnWaveAction.y, btnWaveAction.width, btnWaveAction.height, active = true)
            UiText.drawCentered(game.batch, game.assets.monoSmallFont, label, btnWaveAction.x + btnWaveAction.width * 0.5f, btnWaveAction.y + btnWaveAction.height * 0.5f, Color.WHITE)
        } else if (world.isWaveActive) {
            TacticalShapes.drawPanel(game.batch, game.assets, btnWaveAction.x, btnWaveAction.y, btnWaveAction.width, btnWaveAction.height)
            UiText.drawCentered(game.batch, game.assets.monoSmallFont, "HOSTILES: ${world.enemies.size}", btnWaveAction.x + btnWaveAction.width * 0.5f, btnWaveAction.y + btnWaveAction.height * 0.5f, Color(1f, 0.65f, 0.35f, 1f))
        }

        // Next Wave Intel Preview
        val preview = world.nextWavePreview()
        if (preview.isNotEmpty()) {
            val summary = preview.joinToString("  ") { (id, cnt) ->
                val short = when (id) {
                    EnemyId.INFANTRY -> "INF"
                    EnemyId.RIOT -> "RIOT"
                    EnemyId.BUGGY -> "BUG"
                    EnemyId.APC -> "APC"
                    EnemyId.TANK -> "TANK"
                    EnemyId.STEALTH -> "STLTH"
                    EnemyId.CHOPPER -> "AIR"
                    EnemyId.MEDIC -> "MED"
                    else -> "BOSS"
                }
                "${cnt}x$short"
            }
            UiText.drawLeft(game.batch, game.assets.monoSmallFont, "NEXT: $summary", 992f, 1036f, Color(0.68f, 0.86f, 0.98f, 0.95f))
        }

        // Speed & Pause Buttons
        TacticalShapes.drawButton(game.batch, game.assets, btnSpeed.x, btnSpeed.y, btnSpeed.width, btnSpeed.height, active = world.gameSpeed > 1f)
        UiText.drawCentered(game.batch, game.assets.monoFont, "${world.gameSpeed.toInt()}X", btnSpeed.x + btnSpeed.width * 0.5f, btnSpeed.y + btnSpeed.height * 0.5f)

        TacticalShapes.drawButton(game.batch, game.assets, btnPause.x, btnPause.y, btnPause.width, btnPause.height, active = world.isPaused)
        UiText.drawCentered(game.batch, game.assets.monoSmallFont, "MENU", btnPause.x + btnPause.width * 0.5f, btnPause.y + btnPause.height * 0.5f)

        // 2. Right Build Dock
        game.shapeDrawer.filledRectangle(WorldMetrics.PLAYABLE_WIDTH, 0f, WorldMetrics.BUILD_DOCK_WIDTH, WorldMetrics.PLAYABLE_HEIGHT, Color(0.06f, 0.08f, 0.11f, 0.96f))
        game.shapeDrawer.filledRectangle(WorldMetrics.PLAYABLE_WIDTH, 0f, 3f, WorldMetrics.PLAYABLE_HEIGHT, Color(0.28f, 0.72f, 0.88f, 0.55f))

        for ((id, rect) in dockCards) {
            val def = TowerCatalog.ALL.getValue(id)
            val affordable = world.sandboxInfiniteCash || world.cash >= def.baseCost
            val selected = placementTowerId == id
            TacticalShapes.drawButton(game.batch, game.assets, rect.x, rect.y, rect.width, rect.height, active = selected, enabled = affordable)

            val tint = if (affordable) Color.WHITE else Color(0.55f, 0.55f, 0.58f, 0.75f)
            TacticalShapes.drawSpriteCentered(game.batch, game.assets.region(def.baseSprite), rect.x + 40f, rect.y + 88f, 56f, 56f, tint = tint)
            TacticalShapes.drawSpriteCentered(game.batch, game.assets.region(def.tiers[0].turretSprite), rect.x + 40f, rect.y + 88f, 56f, 56f, tint = tint)

            UiText.drawLeft(game.batch, game.assets.smallFont, def.id.displayName, rect.x + 12f, rect.y + 32f, if (affordable) Color.WHITE else Color.GRAY)
            UiText.drawRight(game.batch, game.assets.monoFont, "$${def.baseCost}", rect.x + rect.width - 12f, rect.y + 114f, if (affordable) Color(1f, 0.85f, 0.32f, 1f) else Color(0.85f, 0.35f, 0.35f, 1f))
            UiText.drawRight(game.batch, game.assets.monoSmallFont, def.id.tag, rect.x + rect.width - 12f, rect.y + 72f, Color(0.55f, 0.86f, 0.98f, 0.9f))
        }

        // 3. Wave Alert Banner
        world.waveBannerText?.let { banner ->
            val bw = 720f
            val bx = (WorldMetrics.PLAYABLE_WIDTH - bw) * 0.5f
            TacticalShapes.drawPanel(game.batch, game.assets, bx, 892f, bw, 66f, active = true)
            UiText.drawCentered(game.batch, game.assets.headingFont, banner, bx + bw * 0.5f, 925f, Color(1f, 0.82f, 0.32f, 1f))
        }

        // 4. Sandbox Drawer
        if (mapDef.isSandbox) renderSandboxDrawer()

        // 5. Contextual Tower Inspector or Obstacle Prompt
        selectedTower?.let { renderTowerInspector(it) }
        selectedObstaclePad?.let { renderObstaclePrompt(it) }

        // 6. Pause / Victory / Defeat Modals
        when {
            world.isWin -> renderEndModal(victory = true)
            world.isLose -> renderEndModal(victory = false)
            world.isPaused -> renderPauseModal()
        }
    }

    private fun renderTowerInspector(tower: TowerEntity) {
        val spec = tower.currentSpec()
        val w = 780f
        val h = 228f
        // Place opposite the tower vertically so it never obscures the inspected tower,
        // and shift right when the sandbox drawer is visible so they never overlap.
        val isTopPosition = tower.y < 340f
        val x = if (mapDef.isSandbox && isTopPosition) {
            if (sandboxDrawerOpen) sbPanelRect.x + sbPanelRect.width + 18f else sbToggleBtn.x + sbToggleBtn.width + 18f
        } else {
            24f
        }
        val y = if (isTopPosition) WorldMetrics.PLAYABLE_HEIGHT - h - 22f else 24f
        inspPanelRect.set(x, y, w, h)

        TacticalShapes.drawPanel(game.batch, game.assets, x, y, w, h)

        val title = if (tower.tier == 4) "${tower.branch.displayName} (MAX)" else "${tower.def.id.displayName}  [TIER ${tower.tier}]"
        UiText.drawLeft(game.batch, game.assets.headingFont, title, x + 22f, y + h - 30f, Color.WHITE)

        val badges = buildList {
            if (tower.isHighGround) add("HG +15%")
            if (tower.auraRateBoost > 0f) add("RADAR")
            if (tower.effectiveRevealsStealth()) add("DETECT")
        }.joinToString(" | ")
        if (badges.isNotEmpty()) {
            UiText.drawRight(game.batch, game.assets.monoSmallFont, badges, x + w - 74f, y + h - 30f, Color(0.45f, 0.92f, 0.78f, 1f))
        }

        inspClose.set(x + w - 58f, y + h - 54f, 44f, 40f)
        TacticalShapes.drawButton(game.batch, game.assets, inspClose.x, inspClose.y, inspClose.width, inspClose.height)
        UiText.drawCentered(game.batch, game.assets.bodyFont, "X", inspClose.x + 22f, inspClose.y + 20f)

        val statsText = "DMG ${spec.damage.toInt()}   ROF ${spec.fireRateSec}s   RNG ${tower.effectiveRange().toInt()}   KILLS ${tower.kills}   TOTAL ${tower.totalDamageDealt.toInt()}"
        UiText.drawLeft(game.batch, game.assets.monoSmallFont, statsText, x + 22f, y + h - 72f, Color(0.75f, 0.88f, 0.96f, 1f))

        // Priority button + Sell button
        inspPriority.set(x + 22f, y + 18f, 195f, 56f)
        TacticalShapes.drawButton(game.batch, game.assets, inspPriority.x, inspPriority.y, inspPriority.width, inspPriority.height)
        UiText.drawCentered(game.batch, game.assets.monoSmallFont, "TGT: ${tower.priority.label}", inspPriority.x + inspPriority.width * 0.5f, inspPriority.y + 28f)

        val refund = tower.sellRefund()
        inspSell.set(x + 22f, y + 84f, 195f, 54f)
        TacticalShapes.drawButton(game.batch, game.assets, inspSell.x, inspSell.y, inspSell.width, inspSell.height)
        UiText.drawCentered(game.batch, game.assets.monoSmallFont, "SELL +$$refund", inspSell.x + inspSell.width * 0.5f, inspSell.y + 27f, Color(1f, 0.65f, 0.40f, 1f))

        // Upgrade / Branch Buttons
        if (tower.tier < 3) {
            val cost = tower.nextUpgradeCost()!!
            val canAfford = world.sandboxInfiniteCash || world.cash >= cost
            inspUpgradeA.set(x + 238f, y + 18f, 520f, 120f)
            inspUpgradeB.set(0f, 0f, 0f, 0f)
            TacticalShapes.drawButton(game.batch, game.assets, inspUpgradeA.x, inspUpgradeA.y, inspUpgradeA.width, inspUpgradeA.height, active = true, enabled = canAfford)
            UiText.drawCentered(game.batch, game.assets.headingFont, "UPGRADE TO TIER ${tower.tier + 1}  |  $$cost", inspUpgradeA.x + 260f, inspUpgradeA.y + 74f, if (canAfford) Color(1f, 0.88f, 0.35f, 1f) else Color.LIGHT_GRAY)
            UiText.drawCentered(game.batch, game.assets.smallFont, "Increases damage, firing speed & effective range", inspUpgradeA.x + 260f, inspUpgradeA.y + 38f)
        } else if (tower.tier == 3) {
            val bA = tower.def.branchA
            val bB = tower.def.branchB
            val costA = tower.nextUpgradeCost(bA.branch)!!
            val costB = tower.nextUpgradeCost(bB.branch)!!
            val okA = world.sandboxInfiniteCash || world.cash >= costA
            val okB = world.sandboxInfiniteCash || world.cash >= costB

            inspUpgradeA.set(x + 236f, y + 18f, 254f, 120f)
            inspUpgradeB.set(x + 504f, y + 18f, 254f, 120f)

            TacticalShapes.drawButton(game.batch, game.assets, inspUpgradeA.x, inspUpgradeA.y, inspUpgradeA.width, inspUpgradeA.height, active = true, enabled = okA)
            UiText.drawCentered(game.batch, game.assets.smallFont, "${bA.branch.displayName} ($$costA)", inspUpgradeA.x + 127f, inspUpgradeA.y + 92f, if (okA) Color(0.55f, 0.95f, 1f, 1f) else Color.LIGHT_GRAY)
            UiText.drawWrapped(game.batch, game.assets.smallFont, bA.branch.shortSummary, inspUpgradeA.x + 14f, inspUpgradeA.y + 66f, 226f, Color(0.88f, 0.92f, 0.96f, 1f))

            TacticalShapes.drawButton(game.batch, game.assets, inspUpgradeB.x, inspUpgradeB.y, inspUpgradeB.width, inspUpgradeB.height, active = true, enabled = okB)
            UiText.drawCentered(game.batch, game.assets.smallFont, "${bB.branch.displayName} ($$costB)", inspUpgradeB.x + 127f, inspUpgradeB.y + 92f, if (okB) Color(1f, 0.85f, 0.40f, 1f) else Color.LIGHT_GRAY)
            UiText.drawWrapped(game.batch, game.assets.smallFont, bB.branch.shortSummary, inspUpgradeB.x + 14f, inspUpgradeB.y + 66f, 226f, Color(0.88f, 0.92f, 0.96f, 1f))
        } else {
            inspUpgradeA.set(0f, 0f, 0f, 0f)
            inspUpgradeB.set(0f, 0f, 0f, 0f)
            TacticalShapes.drawPanel(game.batch, game.assets, x + 238f, y + 18f, 520f, 120f)
            UiText.drawCentered(game.batch, game.assets.headingFont, "SPECIALIZATION COMPLETE", x + 498f, y + 90f, Color(0.45f, 0.92f, 1f, 1f))
            UiText.drawCentered(game.batch, game.assets.smallFont, tower.branch.shortSummary, x + 498f, y + 52f)
        }
    }

    private fun renderObstaclePrompt(pad: PadState) {
        val kind = pad.spec.obstacleKind ?: return
        val cost = pad.spec.clearCost
        val canAfford = world.sandboxInfiniteCash || world.cash >= cost
        val w = 520f
        val h = 152f
        val x = 24f
        val y = 24f
        obsPanelRect.set(x, y, w, h)

        TacticalShapes.drawPanel(game.batch, game.assets, x, y, w, h)
        val bonus = if (pad.isHighGround) " (Reveals +15% High Ground Pad)" else " (Opens Build Pad)"
        UiText.drawLeft(game.batch, game.assets.headingFont, "Clear ${kind.label}", x + 24f, y + h - 34f)
        UiText.drawLeft(game.batch, game.assets.smallFont, "Demolish obstruction$bonus", x + 24f, y + h - 70f, Color(0.78f, 0.85f, 0.92f, 1f))

        obsClearBtn.set(x + 24f, y + 18f, 280f, 52f)
        obsCancelBtn.set(x + 320f, y + 18f, 176f, 52f)
        TacticalShapes.drawButton(game.batch, game.assets, obsClearBtn.x, obsClearBtn.y, obsClearBtn.width, obsClearBtn.height, active = true, enabled = canAfford)
        UiText.drawCentered(game.batch, game.assets.monoFont, "CLEAR ($$cost)", obsClearBtn.x + 140f, obsClearBtn.y + 26f, if (canAfford) Color(1f, 0.88f, 0.35f, 1f) else Color.LIGHT_GRAY)
        TacticalShapes.drawButton(game.batch, game.assets, obsCancelBtn.x, obsCancelBtn.y, obsCancelBtn.width, obsCancelBtn.height)
        UiText.drawCentered(game.batch, game.assets.bodyFont, "CANCEL", obsCancelBtn.x + 88f, obsCancelBtn.y + 26f)
    }

    private fun renderSandboxDrawer() {
        TacticalShapes.drawButton(game.batch, game.assets, sbToggleBtn.x, sbToggleBtn.y, sbToggleBtn.width, sbToggleBtn.height, active = sandboxDrawerOpen)
        UiText.drawCentered(game.batch, game.assets.monoSmallFont, if (sandboxDrawerOpen) "SANDBOX TOOLS [-]" else "SANDBOX TOOLS [+]", sbToggleBtn.x + sbToggleBtn.width * 0.5f, sbToggleBtn.y + sbToggleBtn.height * 0.5f)

        if (!sandboxDrawerOpen) return

        TacticalShapes.drawPanel(game.batch, game.assets, sbPanelRect.x, sbPanelRect.y, sbPanelRect.width, sbPanelRect.height)

        TacticalShapes.drawButton(game.batch, game.assets, sbEnemyBtn.x, sbEnemyBtn.y, sbEnemyBtn.width, sbEnemyBtn.height)
        UiText.drawCentered(game.batch, game.assets.smallFont, "UNIT: ${world.sandboxEnemyId.displayName}", sbEnemyBtn.x + sbEnemyBtn.width * 0.5f, sbEnemyBtn.y + sbEnemyBtn.height * 0.5f)

        TacticalShapes.drawButton(game.batch, game.assets, sbCountDown.x, sbCountDown.y, sbCountDown.width, sbCountDown.height)
        TacticalShapes.drawButton(game.batch, game.assets, sbCountUp.x, sbCountUp.y, sbCountUp.width, sbCountUp.height)
        UiText.drawCentered(game.batch, game.assets.headingFont, "-", sbCountDown.x + sbCountDown.width * 0.5f, sbCountDown.y + sbCountDown.height * 0.5f)
        UiText.drawCentered(game.batch, game.assets.headingFont, "+", sbCountUp.x + sbCountUp.width * 0.5f, sbCountUp.y + sbCountUp.height * 0.5f)
        UiText.drawCentered(game.batch, game.assets.monoSmallFont, "COUNT: ${world.sandboxSpawnCount}", sbPanelRect.x + sbPanelRect.width * 0.5f, sbCountDown.y + sbCountDown.height * 0.5f)

        TacticalShapes.drawButton(game.batch, game.assets, sbGapDown.x, sbGapDown.y, sbGapDown.width, sbGapDown.height)
        TacticalShapes.drawButton(game.batch, game.assets, sbGapUp.x, sbGapUp.y, sbGapUp.width, sbGapUp.height)
        UiText.drawCentered(game.batch, game.assets.headingFont, "-", sbGapDown.x + sbGapDown.width * 0.5f, sbGapDown.y + sbGapDown.height * 0.5f)
        UiText.drawCentered(game.batch, game.assets.headingFont, "+", sbGapUp.x + sbGapUp.width * 0.5f, sbGapUp.y + sbGapUp.height * 0.5f)
        UiText.drawCentered(game.batch, game.assets.monoSmallFont, "GAP: ${String.format("%.2f", world.sandboxSpawnGapSec)}s", sbPanelRect.x + sbPanelRect.width * 0.5f, sbGapDown.y + sbGapDown.height * 0.5f)

        TacticalShapes.drawButton(game.batch, game.assets, sbCashToggle.x, sbCashToggle.y, sbCashToggle.width, sbCashToggle.height, active = world.sandboxInfiniteCash)
        UiText.drawCentered(game.batch, game.assets.monoSmallFont, "INF CASH: ${if (world.sandboxInfiniteCash) "ON" else "OFF"}", sbCashToggle.x + sbCashToggle.width * 0.5f, sbCashToggle.y + sbCashToggle.height * 0.5f)

        TacticalShapes.drawButton(game.batch, game.assets, sbSpawnBtn.x, sbSpawnBtn.y, sbSpawnBtn.width, sbSpawnBtn.height, active = true)
        UiText.drawCentered(game.batch, game.assets.bodyFont, "DEPLOY PACK", sbSpawnBtn.x + sbSpawnBtn.width * 0.5f, sbSpawnBtn.y + sbSpawnBtn.height * 0.5f, Color(0.55f, 1f, 0.78f, 1f))
    }

    private fun renderPauseModal() {
        game.shapeDrawer.filledRectangle(0f, 0f, WorldMetrics.WORLD_WIDTH, WorldMetrics.WORLD_HEIGHT, Color(0f, 0f, 0f, 0.72f))
        TacticalShapes.drawPanel(game.batch, game.assets, 660f, 260f, 600f, 520f)
        UiText.drawCentered(game.batch, game.assets.titleFont, "PAUSED", 960f, 700f)

        TacticalShapes.drawButton(game.batch, game.assets, modalBtn1.x, modalBtn1.y, modalBtn1.width, modalBtn1.height, active = true)
        UiText.drawCentered(game.batch, game.assets.headingFont, "RESUME", 960f, modalBtn1.y + 42f)

        TacticalShapes.drawButton(game.batch, game.assets, modalBtn2.x, modalBtn2.y, modalBtn2.width, modalBtn2.height)
        UiText.drawCentered(game.batch, game.assets.headingFont, "RESTART OP", 960f, modalBtn2.y + 42f)

        TacticalShapes.drawButton(game.batch, game.assets, modalBtn3.x, modalBtn3.y, modalBtn3.width, modalBtn3.height)
        UiText.drawCentered(game.batch, game.assets.headingFont, "OPERATIONS", 960f, modalBtn3.y + 42f)
    }

    private fun renderEndModal(victory: Boolean) {
        game.shapeDrawer.filledRectangle(0f, 0f, WorldMetrics.WORLD_WIDTH, WorldMetrics.WORLD_HEIGHT, Color(0f, 0f, 0f, 0.76f))
        TacticalShapes.drawPanel(game.batch, game.assets, 610f, 220f, 700f, 610f, active = victory)

        val title = if (victory) "OPERATION COMPLETE" else "HQ OVERRUN"
        val titleColor = if (victory) Color(0.45f, 0.96f, 0.65f, 1f) else Color(1f, 0.38f, 0.35f, 1f)
        UiText.drawCentered(game.batch, game.assets.headingFont, title, 960f, 765f, titleColor)

        if (victory) {
            val stars = when {
                world.lives >= mapDef.startingLives -> 3
                world.lives >= mapDef.startingLives / 2 -> 2
                else -> 1
            }
            for (s in 1..3) {
                TacticalShapes.drawStar(
                    game.shapeDrawer,
                    904f + (s - 1) * 56f,
                    694f,
                    22f,
                    filled = s <= stars
                )
            }
        }

        val statsLine = "WAVES: ${world.currentWave}/${mapDef.waves.size}   |   KILLS: ${world.totalKills}   |   DMG: ${world.totalDamageDealt.toInt()}"
        UiText.drawCentered(game.batch, game.assets.monoSmallFont, statsLine, 960f, 636f, Color(0.80f, 0.90f, 0.96f, 1f))

        val hasNextOp = victory && MapCatalog.nextCampaignMapIndex(mapDef.index) != null
        TacticalShapes.drawButton(game.batch, game.assets, modalBtn1.x, modalBtn1.y, modalBtn1.width, modalBtn1.height, active = true)
        UiText.drawCentered(game.batch, game.assets.headingFont, if (hasNextOp) "NEXT OPERATION" else "RETRY OP", 960f, modalBtn1.y + 42f)

        TacticalShapes.drawButton(game.batch, game.assets, modalBtn2.x, modalBtn2.y, modalBtn2.width, modalBtn2.height)
        UiText.drawCentered(game.batch, game.assets.headingFont, if (hasNextOp) "REPLAY OP" else "OPERATIONS", 960f, modalBtn2.y + 42f)

        TacticalShapes.drawButton(game.batch, game.assets, modalBtn3.x, modalBtn3.y, modalBtn3.width, modalBtn3.height)
        UiText.drawCentered(game.batch, game.assets.headingFont, if (hasNextOp) "OPERATIONS" else "MAIN MENU", 960f, modalBtn3.y + 42f)
    }

    override fun onTouchDown(wx: Float, wy: Float): Boolean {
        // 1. Modals intercept everything
        if (world.isWin || world.isLose) return handleEndModalTouch(wx, wy)
        if (world.isPaused) return handlePauseModalTouch(wx, wy)

        // 2. Top HUD Bar
        if (wy >= WorldMetrics.PLAYABLE_HEIGHT) {
            when {
                btnPause.contains(wx, wy) -> {
                    world.isPaused = true
                    game.audio.playSfx(SoundId.UI_CLICK)
                }
                btnSpeed.contains(wx, wy) -> {
                    world.gameSpeed = when (world.gameSpeed) {
                        1f -> 2f
                        2f -> 3f
                        else -> 1f
                    }
                    game.audio.playSfx(SoundId.UI_CLICK)
                }
                btnWaveAction.contains(wx, wy) -> {
                    world.startNextWave(earlyCall = true)
                }
            }
            return true
        }

        // 3. Sandbox Drawer
        if (mapDef.isSandbox && handleSandboxTouch(wx, wy)) return true

        // 4. Contextual Inspector & Obstacle Clear prompts
        selectedTower?.let { tower ->
            if (inspClose.contains(wx, wy)) {
                selectedTower = null
                game.audio.playSfx(SoundId.UI_CLICK)
                return true
            }
            if (inspPriority.contains(wx, wy)) {
                world.cycleTargetPriority(tower)
                return true
            }
            if (inspSell.contains(wx, wy)) {
                world.sellTower(tower)
                selectedTower = null
                return true
            }
            if (inspUpgradeA.contains(wx, wy)) {
                val branch = if (tower.tier == 3) tower.def.branchA.branch else BranchId.NONE
                world.upgradeTower(tower, branch)
                return true
            }
            if (inspUpgradeB.contains(wx, wy)) {
                world.upgradeTower(tower, tower.def.branchB.branch)
                return true
            }
            if (inspPanelRect.contains(wx, wy)) return true
        }

        selectedObstaclePad?.let { obsPad ->
            if (obsClearBtn.contains(wx, wy)) {
                if (world.clearObstacle(obsPad.id)) selectedObstaclePad = null
                return true
            }
            if (obsCancelBtn.contains(wx, wy)) {
                selectedObstaclePad = null
                game.audio.playSfx(SoundId.UI_CLICK)
                return true
            }
            if (obsPanelRect.contains(wx, wy)) return true
        }

        // 5. Right Build Dock (tap or start drag)
        if (wx >= WorldMetrics.PLAYABLE_WIDTH) {
            for ((id, rect) in dockCards) {
                if (rect.contains(wx, wy)) {
                    selectedTower = null
                    selectedObstaclePad = null
                    placementTowerId = if (placementTowerId == id) null else id
                    draggingFromDock = placementTowerId != null
                    updateGhost(wx, wy)
                    game.audio.playSfx(SoundId.UI_CLICK)
                    return true
                }
            }
            return true
        }

        // 6. Battlefield Interaction
        val pad = world.findPadAt(wx, wy)
        val activePlacement = placementTowerId
        if (activePlacement != null) {
            if (pad != null && pad.isFreeToBuild) {
                val placed = world.placeTower(pad.id, activePlacement)
                if (placed != null) {
                    placementTowerId = null
                    ghostActive = false
                    selectedTower = placed
                }
            } else if (pad != null && pad.tower != null) {
                placementTowerId = null
                ghostActive = false
                selectedTower = pad.tower
                game.audio.playSfx(SoundId.UI_CLICK)
            } else {
                placementTowerId = null
                ghostActive = false
            }
            return true
        }

        if (pad != null) {
            if (pad.tower != null) {
                selectedTower = pad.tower
                selectedObstaclePad = null
                game.audio.playSfx(SoundId.UI_CLICK)
            } else if (pad.hasObstacle) {
                selectedObstaclePad = pad
                selectedTower = null
                game.audio.playSfx(SoundId.UI_CLICK)
            } else {
                selectedTower = null
                selectedObstaclePad = null
            }
        } else {
            selectedTower = null
            selectedObstaclePad = null
        }
        return true
    }

    override fun onTouchDragged(wx: Float, wy: Float): Boolean {
        if (placementTowerId != null && (draggingFromDock || wx < WorldMetrics.PLAYABLE_WIDTH)) {
            updateGhost(wx, wy)
        }
        return true
    }

    override fun onTouchUp(wx: Float, wy: Float): Boolean {
        if (draggingFromDock && placementTowerId != null) {
            draggingFromDock = false
            if (wx < WorldMetrics.PLAYABLE_WIDTH) {
                val pad = world.findPadAt(wx, wy)
                if (pad != null && pad.isFreeToBuild) {
                    val placed = world.placeTower(pad.id, placementTowerId!!)
                    if (placed != null) {
                        placementTowerId = null
                        selectedTower = placed
                    }
                }
            }
            ghostActive = false
        }
        return true
    }

    private fun updateGhost(wx: Float, wy: Float) {
        ghostX = wx
        ghostY = wy
        ghostPad = if (wx < WorldMetrics.PLAYABLE_WIDTH) world.findPadAt(wx, wy) else null
        ghostActive = wx < WorldMetrics.PLAYABLE_WIDTH
    }

    private fun handleSandboxTouch(wx: Float, wy: Float): Boolean {
        if (sbToggleBtn.contains(wx, wy)) {
            sandboxDrawerOpen = !sandboxDrawerOpen
            game.audio.playSfx(SoundId.UI_CLICK)
            return true
        }
        if (!sandboxDrawerOpen) return false
        return when {
            sbEnemyBtn.contains(wx, wy) -> {
                val all = EnemyId.entries
                world.sandboxEnemyId = all[(all.indexOf(world.sandboxEnemyId) + 1) % all.size]
                game.audio.playSfx(SoundId.UI_CLICK)
                true
            }
            sbCountDown.contains(wx, wy) -> {
                world.sandboxSpawnCount = (world.sandboxSpawnCount - 3).coerceAtLeast(1)
                game.audio.playSfx(SoundId.UI_CLICK)
                true
            }
            sbCountUp.contains(wx, wy) -> {
                world.sandboxSpawnCount = (world.sandboxSpawnCount + 3).coerceAtMost(80)
                game.audio.playSfx(SoundId.UI_CLICK)
                true
            }
            sbGapDown.contains(wx, wy) -> {
                world.sandboxSpawnGapSec = (world.sandboxSpawnGapSec - 0.15f).coerceAtLeast(0.10f)
                game.audio.playSfx(SoundId.UI_CLICK)
                true
            }
            sbGapUp.contains(wx, wy) -> {
                world.sandboxSpawnGapSec = (world.sandboxSpawnGapSec + 0.15f).coerceAtMost(2.50f)
                game.audio.playSfx(SoundId.UI_CLICK)
                true
            }
            sbCashToggle.contains(wx, wy) -> {
                world.sandboxInfiniteCash = !world.sandboxInfiniteCash
                game.audio.playSfx(SoundId.UI_CLICK)
                true
            }
            sbSpawnBtn.contains(wx, wy) -> {
                world.startNextWave()
                true
            }
            sbPanelRect.contains(wx, wy) -> true
            else -> false
        }
    }

    private fun handlePauseModalTouch(wx: Float, wy: Float): Boolean {
        when {
            modalBtn1.contains(wx, wy) -> {
                world.isPaused = false
                game.audio.playSfx(SoundId.UI_CLICK)
            }
            modalBtn2.contains(wx, wy) -> {
                restartOperation()
                game.audio.playSfx(SoundId.UI_CLICK)
            }
            modalBtn3.contains(wx, wy) -> {
                game.audio.playSfx(SoundId.UI_CLICK)
                game.showMapSelect(sandboxTab = mapDef.isSandbox)
            }
        }
        return true
    }

    private fun handleEndModalTouch(wx: Float, wy: Float): Boolean {
        val nextMapIndex = if (world.isWin) MapCatalog.nextCampaignMapIndex(mapDef.index) else null
        val hasNextOp = nextMapIndex != null
        when {
            modalBtn1.contains(wx, wy) -> {
                game.audio.playSfx(SoundId.UI_CLICK)
                if (nextMapIndex != null) game.startOperation(nextMapIndex) else restartOperation()
            }
            modalBtn2.contains(wx, wy) -> {
                game.audio.playSfx(SoundId.UI_CLICK)
                if (hasNextOp) restartOperation() else game.showMapSelect(sandboxTab = mapDef.isSandbox)
            }
            modalBtn3.contains(wx, wy) -> {
                game.audio.playSfx(SoundId.UI_CLICK)
                if (hasNextOp) game.showMapSelect(sandboxTab = false) else game.showMainMenu()
            }
        }
        return true
    }

    private fun restartOperation() {
        world = createWorld()
        selectedTower = null
        selectedObstaclePad = null
        placementTowerId = null
        ghostActive = false
    }

    override fun onBackPressed(): Boolean {
        if (!world.isWin && !world.isLose && world.isPaused) {
            world.isPaused = false
            return true
        }
        if (placementTowerId != null || selectedTower != null || selectedObstaclePad != null || ghostActive) {
            placementTowerId = null
            selectedTower = null
            selectedObstaclePad = null
            draggingFromDock = false
            ghostActive = false
            return true
        }
        if (!world.isWin && !world.isLose) {
            world.isPaused = true
        } else {
            game.showMapSelect(sandboxTab = mapDef.isSandbox)
        }
        return true
    }
}
