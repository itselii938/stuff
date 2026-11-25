package com.eli.towerdefense.core.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.math.Rectangle
import com.eli.towerdefense.core.TowerDefenseGame
import com.eli.towerdefense.core.audio.SoundId
import com.eli.towerdefense.core.model.*
import com.eli.towerdefense.core.render.TacticalShapes
import com.eli.towerdefense.core.render.UiText

class FieldManualScreen(game: TowerDefenseGame) : BaseScreen(game) {
    private var tabTowers = true
    private var selectedTowerIdx = 0
    private var selectedEnemyIdx = 0

    private val btnBack = Rectangle(54f, 976f, 180f, 64f)
    private val btnTabTowers = Rectangle(560f, 976f, 340f, 64f)
    private val btnTabEnemies = Rectangle(925f, 976f, 340f, 64f)

    private val listRects = mutableListOf<Rectangle>()

    override fun render(delta: Float) {
        clearScreen(0.05f, 0.08f, 0.11f)
        beginDraw()

        game.shapeDrawer.filledRectangle(0f, 945f, WorldMetrics.WORLD_WIDTH, 135f, Color(0.07f, 0.10f, 0.14f, 1f))
        game.shapeDrawer.filledRectangle(0f, 943f, WorldMetrics.WORLD_WIDTH, 3f, Color(0.28f, 0.72f, 0.88f, 0.55f))

        TacticalShapes.drawButton(game.batch, game.assets, btnBack.x, btnBack.y, btnBack.width, btnBack.height)
        UiText.drawCentered(game.batch, game.assets.bodyFont, "BACK", btnBack.x + btnBack.width * 0.5f, btnBack.y + btnBack.height * 0.5f)

        TacticalShapes.drawButton(game.batch, game.assets, btnTabTowers.x, btnTabTowers.y, btnTabTowers.width, btnTabTowers.height, active = tabTowers)
        UiText.drawCentered(game.batch, game.assets.bodyFont, "TOWERS (6)", btnTabTowers.x + btnTabTowers.width * 0.5f, btnTabTowers.y + btnTabTowers.height * 0.5f)

        TacticalShapes.drawButton(game.batch, game.assets, btnTabEnemies.x, btnTabEnemies.y, btnTabEnemies.width, btnTabEnemies.height, active = !tabTowers)
        UiText.drawCentered(game.batch, game.assets.bodyFont, "HOSTILES (11)", btnTabEnemies.x + btnTabEnemies.width * 0.5f, btnTabEnemies.y + btnTabEnemies.height * 0.5f)

        listRects.clear()
        if (tabTowers) renderTowersTab() else renderEnemiesTab()

        endDraw()
    }

    private fun renderTowersTab() {
        val list = TowerCatalog.ORDERED
        list.forEachIndexed { idx, def ->
            val rect = Rectangle(70f, 800f - idx * 124f, 520f, 108f)
            listRects += rect
            TacticalShapes.drawButton(game.batch, game.assets, rect.x, rect.y, rect.width, rect.height, active = idx == selectedTowerIdx)
            TacticalShapes.drawSpriteCentered(game.batch, game.assets.region(def.baseSprite), rect.x + 58f, rect.y + 54f, 70f, 70f)
            TacticalShapes.drawSpriteCentered(game.batch, game.assets.region(def.tiers[0].turretSprite), rect.x + 58f, rect.y + 54f, 70f, 70f)
            UiText.drawLeft(game.batch, game.assets.headingFont, def.id.displayName, rect.x + 114f, rect.y + 68f)
            UiText.drawLeft(game.batch, game.assets.monoSmallFont, "${def.id.tag}  |  BASE $${def.baseCost}", rect.x + 114f, rect.y + 34f, Color(0.55f, 0.88f, 1f, 1f))
        }

        val sel = list[selectedTowerIdx]
        val detail = Rectangle(630f, 96f, 1220f, 812f)
        TacticalShapes.drawPanel(game.batch, game.assets, detail.x, detail.y, detail.width, detail.height)

        TacticalShapes.drawSpriteCentered(game.batch, game.assets.region(sel.baseSprite), detail.x + 110f, detail.y + 700f, 120f, 120f)
        TacticalShapes.drawSpriteCentered(game.batch, game.assets.region(sel.tiers[2].turretSprite), detail.x + 110f, detail.y + 700f, 120f, 120f)
        UiText.drawLeft(game.batch, game.assets.titleFont, sel.id.displayName, detail.x + 195f, detail.y + 725f)
        UiText.drawWrapped(game.batch, game.assets.bodyFont, sel.description, detail.x + 195f, detail.y + 680f, 980f, Color(0.84f, 0.90f, 0.95f, 1f))

        // Base Tiers 1..3
        val t1 = sel.tiers[0]
        val t3 = sel.tiers[2]
        UiText.drawLeft(game.batch, game.assets.monoFont, "TIER 1 -> TIER 3 SCALING", detail.x + 48f, detail.y + 555f, Color(0.45f, 0.90f, 1f, 1f))
        val statLine = "DMG: ${t1.damage.toInt()} -> ${t3.damage.toInt()}   |   ROF: ${t1.fireRateSec}s -> ${t3.fireRateSec}s   |   RNG: ${t1.range.toInt()} -> ${t3.range.toInt()}   |   AIR: ${if (t1.canHitAir) "YES" else "NO"}"
        UiText.drawLeft(game.batch, game.assets.monoSmallFont, statLine, detail.x + 48f, detail.y + 515f, Color.WHITE)

        // Branch A & Branch B Cards
        drawBranchCard(detail.x + 48f, detail.y + 52f, 540f, 388f, "TIER 4 SPECIALIZATION A", sel.baseSprite, sel.branchA)
        drawBranchCard(detail.x + 628f, detail.y + 52f, 540f, 388f, "TIER 4 SPECIALIZATION B", sel.baseSprite, sel.branchB)
    }

    private fun drawBranchCard(x: Float, y: Float, w: Float, h: Float, tag: String, baseSprite: String, spec: TowerLevelSpec) {
        TacticalShapes.drawPanel(game.batch, game.assets, x, y, w, h, active = true)
        UiText.drawLeft(game.batch, game.assets.monoSmallFont, tag, x + 26f, y + h - 30f, Color(0.45f, 0.92f, 1f, 1f))
        TacticalShapes.drawSpriteCentered(game.batch, game.assets.region(baseSprite), x + 80f, y + h - 108f, 92f, 92f)
        TacticalShapes.drawSpriteCentered(game.batch, game.assets.region(spec.turretSprite), x + 80f, y + h - 108f, 92f, 92f)
        UiText.drawLeft(game.batch, game.assets.headingFont, spec.branch.displayName, x + 148f, y + h - 86f)
        UiText.drawLeft(game.batch, game.assets.monoFont, "UPGRADE: $${spec.upgradeCost}", x + 148f, y + h - 124f, Color(1f, 0.85f, 0.35f, 1f))
        UiText.drawWrapped(game.batch, game.assets.bodyFont, spec.branch.shortSummary, x + 28f, y + h - 186f, w - 56f, Color(0.88f, 0.93f, 0.98f, 1f))
        val detailLine = buildString {
            if (spec.damage > 0f) append("DMG ${spec.damage.toInt()}  |  ")
            if (spec.splashRadius > 0f) append("SPLASH ${spec.splashRadius.toInt()}  |  ")
            if (spec.armorPierce > 0f) append("AP ${(spec.armorPierce * 100).toInt()}%  |  ")
            append("RNG ${spec.range.toInt()}")
        }
        UiText.drawLeft(game.batch, game.assets.monoSmallFont, detailLine, x + 28f, y + 40f, Color(0.62f, 0.90f, 0.78f, 1f))
    }

    private fun renderEnemiesTab() {
        val list = EnemyCatalog.ORDERED
        list.forEachIndexed { idx, def ->
            val col = idx / 6
            val row = idx % 6
            val rect = Rectangle(60f + col * 316f, 790f - row * 124f, 304f, 108f)
            listRects += rect
            TacticalShapes.drawButton(game.batch, game.assets, rect.x, rect.y, rect.width, rect.height, active = idx == selectedEnemyIdx)
            TacticalShapes.drawSpriteCentered(game.batch, game.assets.region(def.spriteName), rect.x + 42f, rect.y + 54f, 58f, 58f)
            UiText.drawLeft(game.batch, game.assets.smallFont, def.id.displayName, rect.x + 82f, rect.y + 66f, Color.WHITE)
            val tag = if (def.isBoss) "BOSS" else if (def.isAir) "AIR" else if (def.isStealth) "STEALTH" else "GROUND"
            UiText.drawLeft(game.batch, game.assets.monoSmallFont, "$tag | ${def.maxHp.toInt()} HP", rect.x + 82f, rect.y + 34f, Color(0.98f, 0.78f, 0.38f, 1f))
        }

        val sel = list[selectedEnemyIdx]
        val detail = Rectangle(708f, 96f, 1142f, 812f)
        TacticalShapes.drawPanel(game.batch, game.assets, detail.x, detail.y, detail.width, detail.height)

        TacticalShapes.drawSpriteCentered(game.batch, game.assets.region(sel.spriteName), detail.x + 125f, detail.y + 680f, 145f, 145f)
        sel.rotorSpriteName?.let {
            TacticalShapes.drawSpriteCentered(game.batch, game.assets.region(it), detail.x + 125f, detail.y + 680f, 160f, 160f)
        }

        UiText.drawLeft(game.batch, game.assets.titleFont, sel.id.displayName, detail.x + 230f, detail.y + 715f)
        val badges = buildList {
            if (sel.isBoss) add("BOSS")
            add(if (sel.isAir) "AIRBORNE" else "GROUND")
            if (sel.isStealth) add("STEALTH")
            if (sel.armor > 0f) add("ARMOR ${(sel.armor * 100).toInt()}%")
            if (sel.shieldHp > 0f) add("SHIELD ${sel.shieldHp.toInt()}")
        }.joinToString("  //  ")
        UiText.drawLeft(game.batch, game.assets.monoFont, badges, detail.x + 230f, detail.y + 650f, Color(0.45f, 0.90f, 1f, 1f))

        UiText.drawLeft(
            game.batch, game.assets.monoFont,
            "HP: ${sel.maxHp.toInt()}    SPEED: ${sel.speed.toInt()}    REWARD: $${sel.reward}    HQ COST: -${sel.livesCost}",
            detail.x + 48f, detail.y + 520f, Color(1f, 0.88f, 0.45f, 1f)
        )
        UiText.drawWrapped(game.batch, game.assets.headingFont, sel.summary, detail.x + 48f, detail.y + 445f, detail.width - 96f, Color(0.88f, 0.93f, 0.98f, 1f))
    }

    override fun onTouchDown(wx: Float, wy: Float): Boolean {
        if (btnBack.contains(wx, wy)) {
            game.audio.playSfx(SoundId.UI_CLICK)
            game.showMainMenu()
            return true
        }
        if (btnTabTowers.contains(wx, wy)) {
            tabTowers = true
            game.audio.playSfx(SoundId.UI_CLICK)
            return true
        }
        if (btnTabEnemies.contains(wx, wy)) {
            tabTowers = false
            game.audio.playSfx(SoundId.UI_CLICK)
            return true
        }
        listRects.forEachIndexed { idx, rect ->
            if (rect.contains(wx, wy)) {
                if (tabTowers) selectedTowerIdx = idx else selectedEnemyIdx = idx
                game.audio.playSfx(SoundId.UI_CLICK)
                return true
            }
        }
        return true
    }

    override fun onBackPressed(): Boolean {
        game.showMainMenu()
        return true
    }
}
