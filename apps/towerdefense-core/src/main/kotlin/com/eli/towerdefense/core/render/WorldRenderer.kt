package com.eli.towerdefense.core.render

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.eli.towerdefense.core.model.*
import com.eli.towerdefense.core.sim.*
import space.earlygrey.shapedrawer.ShapeDrawer
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class WorldRenderer(private val assets: AssetBank) {
    private val tmpColor = Color()
    private val roadOuterColor = Color()
    private val roadInnerColor = Color()
    private val roadLineColor = Color(1f, 1f, 1f, 0.22f)
    private val gridColor = Color(1f, 1f, 1f, 0.045f)
    private val detailColor = Color()
    private val shadowColor = Color(0f, 0f, 0f, 0.34f)
    private val stealthTint = Color(0.75f, 0.55f, 1f, 0.36f)
    private val frostTint = Color(0.55f, 0.90f, 1f, 1f)
    private val burnTint = Color(1f, 0.58f, 0.35f, 1f)
    private val hitFlashTint = Color(1f, 1f, 1f, 1f)
    private val rangeFillOk = Color(0.28f, 0.88f, 0.95f, 0.09f)
    private val rangeStrokeOk = Color(0.40f, 0.92f, 1f, 0.65f)
    private val rangeFillBad = Color(1f, 0.28f, 0.28f, 0.12f)
    private val rangeStrokeBad = Color(1f, 0.35f, 0.35f, 0.78f)
    private val radarAuraColor = Color(0.32f, 0.95f, 0.68f, 0.22f)
    private val empOuterColor = Color(0.25f, 0.85f, 1f, 0.75f)
    private val empCoreColor = Color(0.92f, 0.99f, 1f, 0.98f)
    private val hpBgColor = Color(0.12f, 0.08f, 0.08f, 0.88f)
    private val hpFillColor = Color(0.26f, 0.92f, 0.42f, 0.95f)
    private val hpLowColor = Color(0.96f, 0.32f, 0.24f, 0.95f)
    private val shieldFillColor = Color(0.30f, 0.86f, 1f, 0.96f)
    private val highGroundLabelColor = Color(0.98f, 0.82f, 0.32f, 0.9f)

    private data class TerrainProp(
        val regionName: String,
        val x: Float,
        val y: Float,
        val size: Float,
        val rotationDeg: Float,
        val alpha: Float
    )

    private var cachedMapIndex = -1
    private val terrainDecor = mutableListOf<TerrainProp>()

    private fun distToSegmentSq(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val lenSq = dx * dx + dy * dy
        if (lenSq <= 0.0001f) return (px - ax) * (px - ax) + (py - ay) * (py - ay)
        val t = (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0f, 1f)
        val cx = ax + t * dx
        val cy = ay + t * dy
        return (px - cx) * (px - cx) + (py - cy) * (py - cy)
    }

    private fun ensureTerrainDecor(map: MapDefinition) {
        if (cachedMapIndex == map.index) return
        cachedMapIndex = map.index
        terrainDecor.clear()
        val rng = Random(map.index * 7331 + 17)
        val propPool = when (map.theme) {
            BiomeTheme.FOREST -> listOf("prop_tree_1", "prop_bush_1", "prop_bush_2", "prop_rock_1")
            BiomeTheme.DESERT -> listOf("prop_rock_1", "prop_rock_2", "prop_crater_1", "prop_bush_2")
            BiomeTheme.MOUNTAIN -> listOf("prop_rock_1", "prop_rock_2", "prop_tree_1")
            BiomeTheme.ARCTIC -> listOf("prop_rock_1", "prop_rock_2", "prop_bush_2")
            BiomeTheme.URBAN -> listOf("prop_crater_1", "prop_rock_2", "prop_bush_2")
            BiomeTheme.HARBOR -> listOf("prop_rock_1", "prop_bush_1", "prop_crater_1")
        }
        var attempts = 0
        while (terrainDecor.size < 42 && attempts < 360) {
            attempts++
            val px = 48f + rng.nextFloat() * (WorldMetrics.PLAYABLE_WIDTH - 96f)
            val py = 48f + rng.nextFloat() * (WorldMetrics.PLAYABLE_HEIGHT - 96f)
            if (map.theme == BiomeTheme.HARBOR && py < 120f) continue
            val nearRoad = map.lanes.any { lane ->
                (0 until lane.size - 1).any { i ->
                    distToSegmentSq(px, py, lane[i].x, lane[i].y, lane[i + 1].x, lane[i + 1].y) < 76f * 76f
                }
            }
            if (nearRoad) continue
            val nearPad = map.pads.any { p ->
                val dx = px - p.x
                val dy = py - p.y
                dx * dx + dy * dy < 72f * 72f
            }
            if (nearPad) continue

            val region = propPool[rng.nextInt(propPool.size)]
            val size = 34f + rng.nextFloat() * 26f
            terrainDecor += TerrainProp(
                regionName = region,
                x = px,
                y = py,
                size = size,
                rotationDeg = rng.nextFloat() * 360f,
                alpha = if (region == "prop_crater_1") 0.55f else 0.88f
            )
        }
    }

    fun render(
        batch: SpriteBatch,
        sd: ShapeDrawer,
        world: SimulationWorld,
        selectedTower: TowerEntity?,
        selectedObstaclePad: PadState?,
        placementTowerId: TowerId?,
        ghostX: Float,
        ghostY: Float,
        ghostPad: PadState?,
        ghostActive: Boolean
    ) {
        val map = world.map
        val theme = map.theme
        ensureTerrainDecor(map)

        // Pass 1: Tiled Kenney terrain ground + biome tint + off-road props
        sd.filledRectangle(0f, 0f, WorldMetrics.WORLD_WIDTH, WorldMetrics.WORLD_HEIGHT, tmpColor.set(theme.bgR, theme.bgG, theme.bgB, 1f))

        val (tileA, tileB, tileTint) = when (theme) {
            BiomeTheme.FOREST -> Triple("tile_grass_1", "tile_grass_2", tmpColor.set(0.62f, 0.72f, 0.56f, 0.42f))
            BiomeTheme.DESERT -> Triple("tile_sand_1", "tile_sand_2", tmpColor.set(0.84f, 0.72f, 0.56f, 0.45f))
            BiomeTheme.MOUNTAIN -> Triple("tile_stone_1", "tile_grass_2", tmpColor.set(0.64f, 0.70f, 0.78f, 0.42f))
            BiomeTheme.ARCTIC -> Triple("tile_stone_1", "tile_sand_2", tmpColor.set(0.75f, 0.86f, 0.96f, 0.45f))
            BiomeTheme.URBAN -> Triple("tile_stone_1", "tile_stone_1", tmpColor.set(0.55f, 0.58f, 0.65f, 0.45f))
            BiomeTheme.HARBOR -> Triple("tile_stone_1", "tile_sand_2", tmpColor.set(0.58f, 0.68f, 0.76f, 0.44f))
        }
        val tileRegA = assets.region(tileA)
        val tileRegB = assets.region(tileB)
        batch.color = tileTint
        val tileSize = 128f
        var tx = 0f
        var colIdx = 0
        while (tx < WorldMetrics.PLAYABLE_WIDTH) {
            var ty = 0f
            var rowIdx = 0
            while (ty < WorldMetrics.PLAYABLE_HEIGHT) {
                val useB = ((colIdx * 7 + rowIdx * 13 + map.index) % 5 == 0)
                batch.draw(if (useB) tileRegB else tileRegA, tx, ty, tileSize, tileSize)
                ty += tileSize
                rowIdx++
            }
            tx += tileSize
            colIdx++
        }

        // Off-road Kenney props (trees, bushes, rocks, craters)
        for (prop in terrainDecor) {
            val reg = assets.region(prop.regionName)
            batch.setColor(1f, 1f, 1f, prop.alpha)
            val half = prop.size * 0.5f
            batch.draw(reg, prop.x - half, prop.y - half, half, half, prop.size, prop.size, 1f, 1f, prop.rotationDeg)
        }
        batch.setColor(1f, 1f, 1f, 1f)

        // Subtle tactical grid
        sd.setColor(gridColor)
        var gx = 0f
        while (gx <= WorldMetrics.PLAYABLE_WIDTH) {
            sd.line(gx, 0f, gx, WorldMetrics.PLAYABLE_HEIGHT, 1.5f)
            gx += 96f
        }
        var gy = 0f
        while (gy <= WorldMetrics.PLAYABLE_HEIGHT) {
            sd.line(0f, gy, WorldMetrics.PLAYABLE_WIDTH, gy, 1.5f)
            gy += 96f
        }

        // Harbor water strip along bottom edge if HARBOR biome
        if (theme == BiomeTheme.HARBOR) {
            sd.filledRectangle(0f, 0f, WorldMetrics.PLAYABLE_WIDTH, 88f, tmpColor.set(0.08f, 0.22f, 0.36f, 0.85f))
            sd.filledRectangle(0f, 84f, WorldMetrics.PLAYABLE_WIDTH, 8f, tmpColor.set(0.55f, 0.68f, 0.78f, 0.45f))
        }

        // Roads (beveled border + inner asphalt/dirt + dashed lane line)
        roadOuterColor.set(theme.borderR, theme.borderG, theme.borderB, 1f)
        roadInnerColor.set(theme.roadR, theme.roadG, theme.roadB, 1f)
        sd.setColor(roadOuterColor)
        for (lane in world.laneFollowers) {
            val pts = lane.smoothPoints
            for (i in 0 until pts.size - 1) {
                sd.line(pts[i].x, pts[i].y, pts[i + 1].x, pts[i + 1].y, WorldMetrics.ROAD_WIDTH + 16f)
            }
            for (p in pts) sd.filledCircle(p.x, p.y, (WorldMetrics.ROAD_WIDTH + 16f) * 0.5f, roadOuterColor)
        }
        for (lane in world.laneFollowers) {
            val pts = lane.smoothPoints
            sd.setColor(roadInnerColor)
            for (i in 0 until pts.size - 1) {
                sd.line(pts[i].x, pts[i].y, pts[i + 1].x, pts[i + 1].y, WorldMetrics.ROAD_WIDTH)
            }
            for (p in pts) sd.filledCircle(p.x, p.y, WorldMetrics.ROAD_WIDTH * 0.5f, roadInnerColor)
        }
        // Center tactical dashes
        for (lane in world.laneFollowers) {
            var d = 24f
            while (d < lane.totalLength - 28f) {
                val a = lane.sampleAt(d)
                val b = lane.sampleAt((d + 22f).coerceAtMost(lane.totalLength))
                sd.line(a.x, a.y, b.x, b.y, roadLineColor, 3.5f)
                d += 46f
            }
        }

        // Spawn Portals & HQ Base
        val portalTex = assets.region("portal_spawn")
        val hqTex = assets.region("hq_base")
        val hqPt = world.laneFollowers.first().endPoint()
        val drawnPortals = mutableSetOf<Pair<Int, Int>>()
        for (lane in world.laneFollowers) {
            val sp = lane.startPoint()
            val key = sp.x.toInt() to sp.y.toInt()
            if (drawnPortals.add(key)) {
                TacticalShapes.drawSpriteCentered(batch, portalTex, sp.x, sp.y, 108f, 108f)
            }
        }
        TacticalShapes.drawSpriteCentered(batch, hqTex, hqPt.x, hqPt.y, 126f, 126f)

        // Build Pads & Obstacles
        val padReg = assets.region("pad_build")
        val highPadReg = assets.region("pad_highground")
        for (pad in world.pads) {
            val reg = if (pad.isHighGround) highPadReg else padReg
            val tint = if (placementTowerId != null && pad.isFreeToBuild) {
                tmpColor.set(0.82f, 1f, 0.90f, 1f)
            } else Color.WHITE
            TacticalShapes.drawSpriteCentered(batch, reg, pad.x, pad.y, 92f, 92f, tint = tint)
            if (pad.isHighGround && pad.isFreeToBuild) {
                sd.filledRectangle(pad.x - 28f, pad.y - 44f, 56f, 20f, Color(0.08f, 0.09f, 0.11f, 0.85f))
                UiText.drawCentered(batch, assets.monoSmallFont, "+15%", pad.x, pad.y - 34f, highGroundLabelColor)
            }
            if (pad.hasObstacle) {
                val obsKind = pad.spec.obstacleKind!!
                // Shadow under obstacle
                TacticalShapes.drawSpriteCentered(batch, assets.region("soft_circle"), pad.x + 5f, pad.y - 6f, 84f, 84f, tint = shadowColor)
                TacticalShapes.drawSpriteCentered(batch, assets.region(obsKind.spriteName), pad.x, pad.y, 84f, 84f)
                if (selectedObstaclePad?.id == pad.id) {
                    TacticalShapes.drawDashedCircle(sd, pad.x, pad.y, 52f, Color.GOLD, 28, 3f)
                }
            }
        }

        // Pass 2: Treads, Scorches, Burn Pools & Proximity Mines
        val softCircle = assets.region("soft_circle")
        for (tread in world.treads) {
            val alpha = (tread.life / tread.maxLife) * 0.25f
            sd.setColor(0.08f, 0.08f, 0.08f, alpha)
            val rad = Math.toRadians(tread.angleDeg.toDouble())
            val nx = -sin(rad).toFloat() * 16f
            val ny = cos(rad).toFloat() * 16f
            val fx = cos(rad).toFloat() * 7f
            val fy = sin(rad).toFloat() * 7f
            sd.line(tread.x + nx - fx, tread.y + ny - fy, tread.x + nx + fx, tread.y + ny + fy, 6f)
            sd.line(tread.x - nx - fx, tread.y - ny - fy, tread.x - nx + fx, tread.y - ny + fy, 6f)
        }
        for (scorch in world.scorches) {
            val a = (scorch.life / scorch.maxLife).coerceIn(0f, 1f) * 0.55f
            tmpColor.set(0.07f, 0.06f, 0.05f, a)
            TacticalShapes.drawSpriteCentered(batch, softCircle, scorch.x, scorch.y, scorch.radius * 2f, scorch.radius * 2f, tint = tmpColor)
        }
        for (bz in world.burnZones) {
            val pulse = 0.85f + 0.15f * sin(world.elapsedSimTime * 9f)
            tmpColor.set(1f, 0.42f, 0.12f, (bz.remainingTime / 4f).coerceIn(0.25f, 0.55f))
            TacticalShapes.drawSpriteCentered(batch, softCircle, bz.x, bz.y, bz.radius * 2f * pulse, bz.radius * 2f * pulse, tint = tmpColor)
        }
        val mineReg = assets.region("mine_proximity")
        for (m in world.mines) {
            val blink = if (m.armTimer > 0f) 0.5f else 0.78f + 0.22f * sin(world.elapsedSimTime * 8f)
            tmpColor.set(1f, blink, blink, 1f)
            TacticalShapes.drawSpriteCentered(batch, mineReg, m.x, m.y, 34f, 34f, tint = tmpColor)
        }

        // Pass 3: Selected tower aura / range & Drop Shadows
        if (selectedTower != null) {
            val r = selectedTower.effectiveRange()
            sd.filledCircle(selectedTower.x, selectedTower.y, r, rangeFillOk)
            TacticalShapes.drawDashedCircle(sd, selectedTower.x, selectedTower.y, r, rangeStrokeOk, 56, 3f)
        }
        for (tower in world.towers) {
            if (tower.def.id == TowerId.RADAR) {
                sd.filledCircle(tower.x, tower.y, tower.effectiveRange(), tmpColor.set(0.32f, 0.95f, 0.68f, 0.04f))
                TacticalShapes.drawDashedCircle(sd, tower.x, tower.y, tower.effectiveRange(), radarAuraColor, 48, 2f)
            }
            TacticalShapes.drawSpriteCentered(batch, softCircle, tower.x + 6f, tower.y - 7f, 92f, 92f, tint = shadowColor)
        }
        for (e in world.enemies) {
            val shadowOffset = if (e.def.isAir) 36f else 6f
            val shadowScale = if (e.def.isAir) e.def.radius * 2.1f else e.def.radius * 2.4f
            TacticalShapes.drawSpriteCentered(batch, softCircle, e.x + shadowOffset * 0.45f, e.y - shadowOffset, shadowScale, shadowScale, tint = shadowColor)
        }

        // Pass 4: Towers & Ground Enemies, then Air Enemies
        for (tower in world.towers) {
            val spec = tower.currentSpec()
            TacticalShapes.drawSpriteCentered(batch, assets.region(tower.def.baseSprite), tower.x, tower.y, 88f, 88f)
            val turReg = assets.region(spec.turretSprite)
            val rot = if (tower.def.id == TowerId.RADAR) tower.radarSpinDeg else tower.angleDeg
            val rad = Math.toRadians(rot.toDouble())
            val rx = tower.x - cos(rad).toFloat() * tower.recoilOffset
            val ry = tower.y - sin(rad).toFloat() * tower.recoilOffset
            TacticalShapes.drawSpriteCentered(batch, turReg, rx, ry, 88f, 88f, rotationDeg = rot)

            // Tier pips
            for (p in 0 until tower.tier) {
                val px = tower.x - 18f + p * 12f
                val py = tower.y - 38f
                val pipColor = if (tower.tier == 4 && p == 3) Color.CYAN else Color.GOLD
                sd.filledCircle(px, py, 3.8f, pipColor)
            }
        }

        // Ground Enemies
        for (e in world.enemies) {
            if (!e.def.isAir) drawEnemy(batch, sd, e)
        }
        // Air Enemies drawn above ground towers
        for (e in world.enemies) {
            if (e.def.isAir) drawEnemy(batch, sd, e)
        }

        // Pass 5: Projectiles, Lightning, Muzzle Flashes, Shockwaves, Particles, Floating Text & Placement Ghost
        for (p in world.projectiles) {
            drawProjectile(batch, sd, p)
        }
        for (arc in world.lightningArcs) {
            val a = (arc.life / arc.maxLife).coerceIn(0f, 1f)
            empOuterColor.a = a * 0.7f
            empCoreColor.a = a
            for (i in 0 until arc.points.size - 1) {
                val p1 = arc.points[i]
                val p2 = arc.points[i + 1]
                val mx = (p1.x + p2.x) * 0.5f + sin((i * 19 + world.elapsedSimTime * 55f).toDouble()).toFloat() * 14f
                val my = (p1.y + p2.y) * 0.5f + cos((i * 23 + world.elapsedSimTime * 55f).toDouble()).toFloat() * 14f
                sd.line(p1.x, p1.y, mx, my, empOuterColor, 8f)
                sd.line(mx, my, p2.x, p2.y, empOuterColor, 8f)
                sd.line(p1.x, p1.y, mx, my, empCoreColor, 3f)
                sd.line(mx, my, p2.x, p2.y, empCoreColor, 3f)
            }
        }
        val sparkReg = assets.region("spark_streak")
        for (mf in world.muzzleFlashes) {
            val alpha = (mf.life / 0.06f).coerceIn(0f, 1f)
            tmpColor.set(1f, 0.90f, 0.45f, alpha)
            TacticalShapes.drawSpriteCentered(batch, sparkReg, mf.x, mf.y, mf.size * 1.8f, mf.size * 0.8f, mf.angleDeg, tmpColor)
        }
        val ringReg = assets.region("ring_glow")
        for (sw in world.shockwaves) {
            val progress = 1f - (sw.life / sw.maxLife).coerceIn(0f, 1f)
            val rad = sw.maxRadius * (0.25f + 0.75f * progress)
            tmpColor.set(sw.r, sw.g, sw.b, (1f - progress) * 0.85f)
            TacticalShapes.drawSpriteCentered(batch, ringReg, sw.x, sw.y, rad * 2f, rad * 2f, tint = tmpColor)
        }
        val smokeReg = assets.region("smoke_puff")
        val frostReg = assets.region("frost_shard")
        for (pt in world.particles) {
            val a = (pt.life / pt.maxLife).coerceIn(0f, 1f)
            tmpColor.set(pt.r, pt.g, pt.b, a)
            val reg = when (pt.kind) {
                ParticleKind.SMOKE -> smokeReg
                ParticleKind.FROST -> frostReg
                ParticleKind.SPARK -> sparkReg
                else -> softCircle
            }
            TacticalShapes.drawSpriteCentered(batch, reg, pt.x, pt.y, pt.size * (0.6f + 0.6f * (1f - a)), pt.size * (0.6f + 0.6f * (1f - a)), tint = tmpColor)
        }

        // Placement Ghost Preview
        if (placementTowerId != null && ghostActive) {
            val def = TowerCatalog.ALL.getValue(placementTowerId)
            val snapX = ghostPad?.x ?: ghostX
            val snapY = ghostPad?.y ?: ghostY
            val validPad = ghostPad != null && ghostPad.isFreeToBuild
            val canAfford = world.sandboxInfiniteCash || world.cash >= def.baseCost
            val valid = validPad && canAfford
            val range = def.tiers[0].range * (if (ghostPad?.isHighGround == true) 1.15f else 1f)

            sd.filledCircle(snapX, snapY, range, if (valid) rangeFillOk else rangeFillBad)
            TacticalShapes.drawDashedCircle(sd, snapX, snapY, range, if (valid) rangeStrokeOk else rangeStrokeBad, 52, 3f)

            tmpColor.set(if (valid) 0.7f else 1f, if (valid) 1f else 0.45f, if (valid) 0.8f else 0.45f, 0.80f)
            TacticalShapes.drawSpriteCentered(batch, assets.region(def.baseSprite), snapX, snapY, 88f, 88f, tint = tmpColor)
            TacticalShapes.drawSpriteCentered(batch, assets.region(def.tiers[0].turretSprite), snapX, snapY, 88f, 88f, tint = tmpColor)
        }

        // Floating combat & cash popups
        for (ft in world.floatingTexts) {
            val a = (ft.life / ft.maxLife).coerceIn(0f, 1f)
            tmpColor.set(ft.r, ft.g, ft.b, a)
            assets.monoSmallFont.data.setScale(ft.scale)
            UiText.drawCentered(batch, assets.monoSmallFont, ft.text, ft.x, ft.y, tmpColor)
            assets.monoSmallFont.data.setScale(1f)
        }
    }

    private fun drawEnemy(batch: SpriteBatch, sd: ShapeDrawer, e: EnemyEntity) {
        val reg = assets.region(e.def.spriteName)
        val drawSize = e.def.radius * 2.35f
        val tint = when {
            e.hitFlashTimer > 0f -> hitFlashTint
            e.def.isStealth && !e.isCurrentlyVisibleTo(false) -> stealthTint
            e.slowTimer > 0f -> frostTint
            e.burnTimer > 0f -> burnTint
            else -> Color.WHITE
        }
        val drawY = e.y + if (e.def.id == EnemyId.INFANTRY) sin((e.id * 1.7 + e.pathDistance * 0.12)).toFloat() * 2.5f else 0f
        TacticalShapes.drawSpriteCentered(batch, reg, e.x, drawY, drawSize, drawSize, rotationDeg = e.angleDeg, tint = tint)

        e.def.rotorSpriteName?.let { rName ->
            TacticalShapes.drawSpriteCentered(batch, assets.region(rName), e.x, drawY, drawSize * 1.15f, drawSize * 1.15f, rotationDeg = e.rotorAngleDeg)
        }

        if (e.stunTimer > 0f) {
            TacticalShapes.drawDashedCircle(sd, e.x, drawY, e.def.radius + 7f, Color.CYAN, 16, 2.5f)
        }
        if (e.def.isStealth && e.isCurrentlyVisibleTo(false)) {
            TacticalShapes.drawDashedCircle(sd, e.x, drawY, e.def.radius + 5f, Color.VIOLET, 16, 2f)
        }

        // HP & Shield bars
        val barW = if (e.def.isBoss) 96f else maxOf(42f, e.def.radius * 1.75f)
        val barH = if (e.def.isBoss) 10f else 6.5f
        val bx = e.x - barW * 0.5f
        val by = drawY + e.def.radius + 10f

        sd.filledRectangle(bx - 1f, by - 1f, barW + 2f, barH + 2f, hpBgColor)
        val hpFrac = (e.hp / e.maxHp).coerceIn(0f, 1f)
        sd.filledRectangle(bx, by, barW * hpFrac, barH, if (hpFrac < 0.3f) hpLowColor else hpFillColor)

        if (e.maxShieldHp > 0f && e.shieldHp > 0f) {
            val sFrac = (e.shieldHp / e.maxShieldHp).coerceIn(0f, 1f)
            sd.filledRectangle(bx, by + barH + 2f, barW * sFrac, 4.5f, shieldFillColor)
        }
    }

    private fun drawProjectile(batch: SpriteBatch, sd: ShapeDrawer, p: ProjectileEntity) {
        when (p.kind) {
            ProjectileKind.BULLET -> {
                TacticalShapes.drawSpriteCentered(batch, assets.region("proj_bullet"), p.x, p.y, 24f, 10f, rotationDeg = p.angleDeg)
            }
            ProjectileKind.SNIPER_ROUND -> {
                val rad = Math.toRadians(p.angleDeg.toDouble())
                sd.line(
                    p.x - cos(rad).toFloat() * 44f,
                    p.y - sin(rad).toFloat() * 44f,
                    p.x, p.y, Color.CYAN, 3.5f
                )
            }
            ProjectileKind.SHELL, ProjectileKind.NAPALM_SHELL -> {
                TacticalShapes.drawSpriteCentered(batch, assets.region("soft_circle"), p.x, p.y, 22f, 22f, tint = shadowColor)
                val shellTint = if (p.kind == ProjectileKind.NAPALM_SHELL) Color.ORANGE else Color.WHITE
                TacticalShapes.drawSpriteCentered(batch, assets.region("proj_shell"), p.x, p.y + p.currentHeight, 24f, 24f, tint = shellTint)
            }
            ProjectileKind.MISSILE -> {
                TacticalShapes.drawSpriteCentered(batch, assets.region("proj_missile"), p.x, p.y, 34f, 18f, rotationDeg = p.angleDeg)
            }
            ProjectileKind.RAIL_MISSILE -> {
                val rad = Math.toRadians(p.angleDeg.toDouble())
                sd.line(p.x - cos(rad).toFloat() * 34f, p.y - sin(rad).toFloat() * 34f, p.x, p.y, Color.CYAN, 4.5f)
                TacticalShapes.drawSpriteCentered(batch, assets.region("proj_missile"), p.x, p.y, 36f, 18f, rotationDeg = p.angleDeg, tint = Color.CYAN)
            }
        }
    }
}
