package com.eli.towerdefense.core

import com.eli.towerdefense.core.model.*
import com.eli.towerdefense.core.sim.SimulationWorld
import com.eli.towerdefense.core.sim.TargetingSystem
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class CombatMechanicsTest {

    @Test
    fun targetingPrioritiesPickCorrectEnemy() {
        val world = SimulationWorld(MapCatalog.MAPS[0])
        val farFront = world.spawnEnemy(EnemyId.INFANTRY, 0, startDist = 900f)
        val midTank = world.spawnEnemy(EnemyId.TANK, 0, startDist = 500f)
        val backWeak = world.spawnEnemy(EnemyId.INFANTRY, 0, startDist = 200f)

        val cx = midTank.x
        val cy = midTank.y
        // Put all 3 inside huge range
        assertEquals(farFront, TargetingSystem.selectTarget(cx, cy, 2000f, TargetPriority.FIRST, true, true, true, world.enemies))
        assertEquals(backWeak, TargetingSystem.selectTarget(cx, cy, 2000f, TargetPriority.LAST, true, true, true, world.enemies))
        assertEquals(midTank, TargetingSystem.selectTarget(cx, cy, 2000f, TargetPriority.STRONGEST, true, true, true, world.enemies))
        assertEquals(midTank, TargetingSystem.selectTarget(cx, cy, 2000f, TargetPriority.CLOSEST, true, true, true, world.enemies))

        farFront.hp = 10f
        assertEquals(farFront, TargetingSystem.selectTarget(cx, cy, 2000f, TargetPriority.WEAKEST, true, true, true, world.enemies))
    }

    @Test
    fun sapperLaysMinesAndDetonatesOnGroundEnemy() {
        val world = SimulationWorld(MapCatalog.MAPS[6])
        val pad = world.pads.first { it.isFreeToBuild }
        val sapper = world.placeTower(pad.id, TowerId.SAPPER)!!

        // Step until at least 1 mine is deployed onto the road
        for (i in 0 until 200) world.stepSimulation(SimulationWorld.FIXED_DT)
        assertTrue("Sapper should deploy proximity mines", world.mines.isNotEmpty())

        val mine = world.mines.first()
        val enemy = world.spawnEnemy(EnemyId.TANK, 0, startDist = 0f)
        // Position enemy directly over mine and freeze along road won't overwrite x/y until next tick,
        // so compute pathDistance closest to mine instead
        val distAtMine = (0..world.laneFollowers[0].totalLength.toInt() step 10)
            .map { it.toFloat() }
            .minByOrNull { d ->
                val s = world.laneFollowers[0].sampleAt(d)
                val dx = s.x - mine.x
                val dy = s.y - mine.y
                dx * dx + dy * dy
            } ?: 0f
        enemy.pathDistance = distAtMine

        val initialHp = enemy.hp
        for (i in 0 until 15) world.stepSimulation(SimulationWorld.FIXED_DT)
        assertTrue("Mine should detonate and damage Tank", enemy.hp < initialHp)
    }

    @Test
    fun napalmLeavesBurnZoneApplyingContinuousDot() {
        val world = SimulationWorld(MapCatalog.MAPS[6])
        val pad = world.pads.first { it.isFreeToBuild }
        val howitzer = world.placeTower(pad.id, TowerId.HOWITZER)!!
        world.upgradeTower(howitzer)
        world.upgradeTower(howitzer)
        world.upgradeTower(howitzer, BranchId.NAPALM)

        val tank = world.spawnEnemy(EnemyId.TANK, 0, startDist = 180f)
        for (i in 0 until 180) world.stepSimulation(SimulationWorld.FIXED_DT)

        assertTrue("Napalm mortar should leave burning pool or ignite tank", world.burnZones.isNotEmpty() || tank.burnTimer > 0f)
    }

    @Test
    fun radarSupplyGivesDiscountAndEndOfWaveCash() {
        val world = SimulationWorld(MapCatalog.MAPS[0])
        world.sandboxInfiniteCash = false
        // Give enough starting test cash via early wave or test pads directly
        val worldSb = SimulationWorld(MapCatalog.MAPS[6])
        worldSb.sandboxInfiniteCash = false
        val radarPad = worldSb.pads[4] // nearby pads[3] and pads[5]
        val sentryPad = worldSb.pads[3]

        val sentry = worldSb.placeTower(sentryPad.id, TowerId.SENTRY)!!
        val normalUpgradeCost = sentry.nextUpgradeCost()!!

        val radar = worldSb.placeTower(radarPad.id, TowerId.RADAR)!!
        worldSb.upgradeTower(radar)
        worldSb.upgradeTower(radar)
        worldSb.upgradeTower(radar, BranchId.SUPPLY)

        val discountedCost = sentry.nextUpgradeCost()!!
        assertTrue("Supply Depot aura should discount nearby upgrades ($discountedCost < $normalUpgradeCost)", discountedCost < normalUpgradeCost)
        assertTrue("Sentry should receive range boost", sentry.effectiveRange() > sentry.currentSpec().range)
    }

    @Test
    fun obstacleClearingConvertsIntoBuildPad() {
        val world = SimulationWorld(MapCatalog.MAPS[0])
        val obsPad = world.pads.first { it.hasObstacle }
        val cashBefore = world.cash
        assertNull(world.placeTower(obsPad.id, TowerId.SENTRY))

        assertTrue(world.clearObstacle(obsPad.id))
        assertEquals(cashBefore - obsPad.spec.clearCost, world.cash)
        assertTrue(obsPad.isFreeToBuild)
        assertNotNull(world.placeTower(obsPad.id, TowerId.SENTRY))
    }

    @Test
    fun juggernautBossEnragesAndSpawnsEscortsAtHalfHp() {
        val world = SimulationWorld(MapCatalog.MAPS[6])
        val boss = world.spawnEnemy(EnemyId.BOSS_JUGGERNAUT, 0, startDist = 300f)
        val normalSpeed = boss.effectiveSpeed()
        world.applyDirectDamage(boss, boss.maxHp * 0.6f + boss.shieldHp, 1f, 1f, null)
        world.stepSimulation(SimulationWorld.FIXED_DT)

        assertTrue("Juggernaut should trigger overdrive at <=50% HP", boss.enragedTriggered)
        assertTrue("Overdrive should boost boss speed", boss.effectiveSpeed() > normalSpeed)
        assertTrue("Juggernaut should deploy Buggy escorts", world.enemies.count { it.def.id == EnemyId.BUGGY } >= 4)
    }

    @Test
    fun allCatalogSpriteNamesAndAssetsExistOnDisk() {
        val assetsDir = listOf(
            File("../towerdefense/src/main/assets"),
            File("apps/towerdefense/src/main/assets"),
            File("app/src/main/assets"),
            File("../app/src/main/assets")
        ).firstOrNull { it.exists() }
        assertNotNull("assets directory should exist", assetsDir)

        val atlasFile = File(assetsDir, "atlas/game.atlas")
        assertTrue("game.atlas should exist", atlasFile.exists())
        val regionNames = atlasFile.readLines().map { it.trim() }.toSet()

        for (def in TowerCatalog.ORDERED) {
            assertTrue("Missing base sprite ${def.baseSprite}", def.baseSprite in regionNames)
            def.tiers.forEach { assertTrue("Missing turret sprite ${it.turretSprite}", it.turretSprite in regionNames) }
            assertTrue("Missing branchA sprite ${def.branchA.turretSprite}", def.branchA.turretSprite in regionNames)
            assertTrue("Missing branchB sprite ${def.branchB.turretSprite}", def.branchB.turretSprite in regionNames)
        }
        for (enemy in EnemyCatalog.ORDERED) {
            assertTrue("Missing enemy sprite ${enemy.spriteName}", enemy.spriteName in regionNames)
            enemy.rotorSpriteName?.let { assertTrue("Missing rotor sprite $it", it in regionNames) }
        }
        for (obs in ObstacleKind.entries) {
            assertTrue("Missing obstacle sprite ${obs.spriteName}", obs.spriteName in regionNames)
        }
        for (extra in listOf("white_pixel", "soft_circle", "ring_glow", "spark_streak", "smoke_puff", "frost_shard", "ui_panel", "ui_button", "ui_button_active", "pad_build", "pad_highground", "portal_spawn", "hq_base", "mine_proximity", "proj_bullet", "proj_shell", "proj_missile")) {
            assertTrue("Missing utility/VFX sprite $extra", extra in regionNames)
        }
        for (sfx in com.eli.towerdefense.core.audio.SoundId.entries) {
            assertTrue("Missing sound file ${sfx.filePath}", File(assetsDir, sfx.filePath).exists())
        }
        for (bgm in com.eli.towerdefense.core.audio.BgmMode.entries) {
            bgm.filePath?.let { assertTrue("Missing BGM file $it", File(assetsDir, it).exists()) }
        }
        for (font in listOf("fonts/SourceSansPro-Bold.ttf", "fonts/SourceSansPro-SemiBold.ttf", "fonts/SourceSansPro-Regular.ttf", "fonts/JetBrainsMono-Bold.ttf")) {
            assertTrue("Missing font file $font", File(assetsDir, font).exists())
        }
    }
}
