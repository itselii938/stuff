package com.eli.towerdefense.core.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.math.Rectangle
import com.eli.towerdefense.core.TowerDefenseGame
import com.eli.towerdefense.core.audio.SoundId
import com.eli.towerdefense.core.model.*
import com.eli.towerdefense.core.render.TacticalShapes
import com.eli.towerdefense.core.render.UiText

class MapSelectScreen(
    game: TowerDefenseGame,
    initialSandboxTab: Boolean = false
) : BaseScreen(game) {
    private var showSandboxTab = initialSandboxTab
    private var campaignPage = 0
    private val theatreTitles = listOf(
        "THEATRE I: FRONTIER",
        "THEATRE II: IRON FRONT",
        "THEATRE III: OMEGA COMMAND"
    )
    private val btnBack = Rectangle(54f, 976f, 180f, 64f)
    private val btnCampaignTab = Rectangle(520f, 976f, 360f, 64f)
    private val btnSandboxTab = Rectangle(900f, 976f, 360f, 64f)
    private val btnPrevPage = Rectangle(1360f, 976f, 160f, 64f)
    private val btnNextPage = Rectangle(1700f, 976f, 160f, 64f)

    private data class CardEntry(val map: MapDefinition, val bounds: Rectangle, val follower: PathFollower)
    private val campaignPages: List<List<CardEntry>>
    private val sandboxCards: List<CardEntry>

    init {
        val pages = mutableListOf<List<CardEntry>>()
        val sCards = mutableListOf<CardEntry>()
        val campaignMaps = MapCatalog.CAMPAIGN_MAPS
        val cardW = 556f
        val cardH = 385f
        val gapX = 40f
        val gapY = 38f
        val startX = 86f
        val topRowY = 515f
        campaignMaps.chunked(6).forEach { chunk ->
            val list = mutableListOf<CardEntry>()
            chunk.forEachIndexed { idx, map ->
                val col = idx % 3
                val row = idx / 3
                val cx = startX + col * (cardW + gapX)
                val cy = topRowY - row * (cardH + gapY)
                list += CardEntry(map, Rectangle(cx, cy, cardW, cardH), PathFollower(map.lanes.first()))
            }
            pages += list
        }

        val sbMaps = MapCatalog.SANDBOX_MAPS
        sbMaps.forEachIndexed { idx, map ->
            val cx = 140f + idx * 840f
            val cy = 200f
            sCards += CardEntry(map, Rectangle(cx, cy, 780f, 650f), PathFollower(map.lanes.first()))
        }
        campaignPages = pages
        sandboxCards = sCards
    }

    override fun render(delta: Float) {
        clearScreen(0.05f, 0.08f, 0.11f)
        beginDraw()

        // Top Bar
        game.shapeDrawer.filledRectangle(0f, 945f, WorldMetrics.WORLD_WIDTH, 135f, Color(0.07f, 0.10f, 0.14f, 1f))
        game.shapeDrawer.filledRectangle(0f, 943f, WorldMetrics.WORLD_WIDTH, 3f, Color(0.28f, 0.72f, 0.88f, 0.55f))

        TacticalShapes.drawButton(game.batch, game.assets, btnBack.x, btnBack.y, btnBack.width, btnBack.height)
        UiText.drawCentered(game.batch, game.assets.bodyFont, "BACK", btnBack.x + btnBack.width * 0.5f, btnBack.y + btnBack.height * 0.5f)

        TacticalShapes.drawButton(game.batch, game.assets, btnCampaignTab.x, btnCampaignTab.y, btnCampaignTab.width, btnCampaignTab.height, active = !showSandboxTab)
        UiText.drawCentered(game.batch, game.assets.bodyFont, "CAMPAIGN OPERATIONS", btnCampaignTab.x + btnCampaignTab.width * 0.5f, btnCampaignTab.y + btnCampaignTab.height * 0.5f)

        TacticalShapes.drawButton(game.batch, game.assets, btnSandboxTab.x, btnSandboxTab.y, btnSandboxTab.width, btnSandboxTab.height, active = showSandboxTab)
        UiText.drawCentered(game.batch, game.assets.bodyFont, "GENERAL'S SANDBOX", btnSandboxTab.x + btnSandboxTab.width * 0.5f, btnSandboxTab.y + btnSandboxTab.height * 0.5f)

        if (!showSandboxTab && campaignPages.size > 1) {
            TacticalShapes.drawButton(game.batch, game.assets, btnPrevPage.x, btnPrevPage.y, btnPrevPage.width, btnPrevPage.height, active = campaignPage > 0)
            UiText.drawCentered(game.batch, game.assets.bodyFont, "< PREV", btnPrevPage.x + btnPrevPage.width * 0.5f, btnPrevPage.y + btnPrevPage.height * 0.5f)

            UiText.drawCentered(
                game.batch,
                game.assets.monoSmallFont,
                "${campaignPage + 1} / ${campaignPages.size}",
                (btnPrevPage.x + btnPrevPage.width + btnNextPage.x) * 0.5f,
                btnPrevPage.y + btnPrevPage.height * 0.5f,
                Color(0.65f, 0.90f, 1f, 1f)
            )

            TacticalShapes.drawButton(game.batch, game.assets, btnNextPage.x, btnNextPage.y, btnNextPage.width, btnNextPage.height, active = campaignPage < campaignPages.lastIndex)
            UiText.drawCentered(game.batch, game.assets.bodyFont, "NEXT >", btnNextPage.x + btnNextPage.width * 0.5f, btnNextPage.y + btnNextPage.height * 0.5f)

            val theatreTitle = theatreTitles.getOrElse(campaignPage) { "THEATRE ${campaignPage + 1}" }
            UiText.drawLeft(game.batch, game.assets.monoSmallFont, theatreTitle, 86f, 922f, Color(0.55f, 0.88f, 0.98f, 0.95f))
        }

        val activeList = if (showSandboxTab) sandboxCards else campaignPages.getOrElse(campaignPage) { emptyList() }
        for (entry in activeList) {
            drawMapCard(entry)
        }

        endDraw()
    }

    private fun drawMapCard(entry: CardEntry) {
        val map = entry.map
        val r = entry.bounds
        val unlocked = game.progressStore.isMapUnlocked(map.index)
        val prog = game.progressStore.getMapProgress(map.index)

        TacticalShapes.drawPanel(
            game.batch, game.assets, r.x, r.y, r.width, r.height,
            active = unlocked && prog.beaten,
            tint = if (unlocked) Color.WHITE else Color(0.55f, 0.55f, 0.60f, 0.85f)
        )

        // Mini-map radar preview box inside card
        val previewW = r.width - 48f
        val previewH = if (map.isSandbox) 310f else 168f
        val previewX = r.x + 24f
        val previewY = r.y + r.height - previewH - 76f
        val theme = map.theme
        game.shapeDrawer.filledRectangle(
            previewX, previewY, previewW, previewH,
            Color(theme.bgR * 0.55f, theme.bgG * 0.55f, theme.bgB * 0.55f, 1f)
        )
        game.shapeDrawer.rectangle(previewX, previewY, previewW, previewH, Color(0.35f, 0.68f, 0.82f, 0.55f), 2f)

        // Draw smooth mini lanes + pad dots
        val scaleX = previewW / WorldMetrics.PLAYABLE_WIDTH
        val scaleY = previewH / WorldMetrics.PLAYABLE_HEIGHT
        for (lane in map.lanes) {
            val f = PathFollower(lane)
            val pts = f.smoothPoints
            for (i in 0 until pts.size - 1) {
                game.shapeDrawer.line(
                    previewX + pts[i].x * scaleX,
                    previewY + pts[i].y * scaleY,
                    previewX + pts[i + 1].x * scaleX,
                    previewY + pts[i + 1].y * scaleY,
                    Color(theme.roadR + 0.18f, theme.roadG + 0.18f, theme.roadB + 0.18f, 0.95f),
                    8f
                )
            }
        }
        for (pad in map.pads) {
            val dotColor = when {
                pad.obstacleKind != null -> Color(0.9f, 0.48f, 0.32f, 0.85f)
                pad.isHighGround -> Color(0.96f, 0.82f, 0.30f, 0.95f)
                else -> Color(0.45f, 0.85f, 1f, 0.80f)
            }
            game.shapeDrawer.filledCircle(previewX + pad.x * scaleX, previewY + pad.y * scaleY, 4.2f, dotColor)
        }

        // Card header & footer
        val opNum = MapCatalog.campaignOpNumber(map.index)
        val opTag = if (map.isSandbox) "SANDBOX" else "OP-${opNum.toString().padStart(2, '0')}"
        UiText.drawLeft(game.batch, game.assets.monoSmallFont, "$opTag // ${map.theme.label.uppercase()}", r.x + 24f, r.y + r.height - 28f, Color(0.45f, 0.88f, 1f, 1f))
        UiText.drawLeft(game.batch, game.assets.headingFont, map.name, r.x + 24f, r.y + r.height - 56f, if (unlocked) Color.WHITE else Color.LIGHT_GRAY)

        if (!unlocked) {
            game.shapeDrawer.filledRectangle(previewX, previewY, previewW, previewH, Color(0f, 0f, 0f, 0.62f))
            UiText.drawCentered(game.batch, game.assets.headingFont, "LOCKED", previewX + previewW * 0.5f, previewY + previewH * 0.5f + 12f, Color(0.95f, 0.42f, 0.38f, 1f))
            val prevOp = (opNum - 1).coerceAtLeast(1).toString().padStart(2, '0')
            UiText.drawCentered(game.batch, game.assets.smallFont, "Clear OP-$prevOp to unlock", previewX + previewW * 0.5f, previewY + previewH * 0.5f - 22f, Color.LIGHT_GRAY)
        }

        UiText.drawWrapped(game.batch, game.assets.smallFont, map.subtitle, r.x + 24f, previewY - 14f, r.width - 48f, Color(0.78f, 0.84f, 0.90f, 1f))

        if (!map.isSandbox) {
            for (s in 1..3) {
                TacticalShapes.drawStar(
                    game.shapeDrawer,
                    r.x + 36f + (s - 1) * 32f,
                    r.y + 34f,
                    12f,
                    filled = s <= prog.stars
                )
            }
            val info = if (prog.beaten) "CLEARED (${map.waves.size}W)" else "${map.waves.size} WAVES  |  DIFF ${map.difficulty}/5"
            UiText.drawRight(game.batch, game.assets.monoSmallFont, info, r.x + r.width - 24f, r.y + 34f, Color(0.65f, 0.88f, 0.96f, 1f))
        } else if (unlocked) {
            UiText.drawCentered(game.batch, game.assets.bodyFont, "TAP TO LAUNCH SANDBOX", r.x + r.width * 0.5f, r.y + 42f, Color(0.45f, 0.95f, 0.72f, 1f))
        }
    }

    override fun onTouchDown(wx: Float, wy: Float): Boolean {
        if (btnBack.contains(wx, wy)) {
            game.audio.playSfx(SoundId.UI_CLICK)
            game.showMainMenu()
            return true
        }
        if (btnCampaignTab.contains(wx, wy)) {
            showSandboxTab = false
            game.audio.playSfx(SoundId.UI_CLICK)
            return true
        }
        if (btnSandboxTab.contains(wx, wy)) {
            showSandboxTab = true
            game.audio.playSfx(SoundId.UI_CLICK)
            return true
        }
        if (!showSandboxTab && campaignPages.size > 1) {
            if (btnPrevPage.contains(wx, wy) && campaignPage > 0) {
                campaignPage--
                game.audio.playSfx(SoundId.UI_CLICK)
                return true
            }
            if (btnNextPage.contains(wx, wy) && campaignPage < campaignPages.lastIndex) {
                campaignPage++
                game.audio.playSfx(SoundId.UI_CLICK)
                return true
            }
        }
        val activeList = if (showSandboxTab) sandboxCards else campaignPages.getOrElse(campaignPage) { emptyList() }
        for (entry in activeList) {
            if (entry.bounds.contains(wx, wy)) {
                if (game.progressStore.isMapUnlocked(entry.map.index)) {
                    game.audio.playSfx(SoundId.UI_CLICK)
                    game.startOperation(entry.map.index)
                } else {
                    game.audio.playSfx(SoundId.UI_DENY)
                }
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
