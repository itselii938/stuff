package com.eli.towerdefense.core

import com.eli.towerdefense.core.model.*
import com.eli.towerdefense.core.sim.SimulationWorld
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.hypot

class SimulationWorldTest {

    @Test
    fun allMapsHaveValidPadsAndWaves() {
        for (map in MapCatalog.MAPS) {
            val followers = map.lanes.map { PathFollower(it) }
            assertTrue("Map ${map.name} needs at least one lane", followers.isNotEmpty())
            assertTrue("Map ${map.name} needs pads", map.pads.size >= 12)
            if (!map.isSandbox) {
                assertTrue("Campaign map ${map.name} needs >= 10 waves", map.waves.size >= 10)
            }

            // Ensure every pad is inside playable arena and not overlapping road or other pads
            for (i in map.pads.indices) {
                val p = map.pads[i]
                assertTrue("Pad ${p.id} on ${map.name} x=${p.x} out of bounds", p.x in 60f..(WorldMetrics.PLAYABLE_WIDTH - 55f))
                assertTrue("Pad ${p.id} on ${map.name} y=${p.y} out of bounds", p.y in 60f..(WorldMetrics.PLAYABLE_HEIGHT - 55f))
                for (f in followers) {
                    val distToRoad = f.distanceToPath(p.x, p.y)
                    assertTrue(
                        "Pad ${p.id} (${p.x},${p.y}) on ${map.name} too close to road: $distToRoad",
                        distToRoad >= 72f
                    )
                }
                for (j in i + 1 until map.pads.size) {
                    val q = map.pads[j]
                    val sep = hypot((p.x - q.x).toDouble(), (p.y - q.y).toDouble())
                    assertTrue("Pads ${p.id} and ${q.id} on ${map.name} overlap: $sep", sep >= 95.0)
                }
            }
        }
    }

    @Test
    fun howitzerDealsTrueAoeSplashDamageToPack() {
        val map = MapCatalog.MAPS[0]
        val world = SimulationWorld(map)
        val pad = world.pads.first { it.isFreeToBuild }
        val tower = world.placeTower(pad.id, TowerId.HOWITZER)!!

        // Place 3 infantry right next to each other near tower
        val e1 = world.spawnEnemy(EnemyId.INFANTRY, 0, startDist = 10f)
        val e2 = world.spawnEnemy(EnemyId.INFANTRY, 0, startDist = 12f)
        val e3 = world.spawnEnemy(EnemyId.INFANTRY, 0, startDist = 14f)
        e1.x = tower.x + 120f; e1.y = tower.y
        e2.x = tower.x + 135f; e2.y = tower.y
        e3.x = tower.x + 145f; e3.y = tower.y

        // Simulate a few seconds without moving enemies far out of range
        for (i in 0 until 150) world.stepSimulation(SimulationWorld.FIXED_DT)

        assertTrue("Howitzer should damage multiple clustered enemies via splash", listOf(e1, e2, e3).count { it.hp < it.maxHp || it.isDead } >= 2)
    }

    @Test
    fun upgradeBranchingAndSellRefundWorkAccurately() {
        val store = InMemoryProgressStore()
        val world = SimulationWorld(MapCatalog.MAPS[6], progressStore = store) // Sandbox high cash
        val pad = world.pads.first { it.isFreeToBuild }

        val tower = world.placeTower(pad.id, TowerId.SENTRY)!!
        assertEquals(1, tower.tier)
        assertTrue(world.upgradeTower(tower)) // Tier 2
        assertEquals(2, tower.tier)
        assertTrue(world.upgradeTower(tower)) // Tier 3
        assertEquals(3, tower.tier)
        assertTrue(world.upgradeTower(tower, BranchId.SNIPER)) // Tier 4 Sniper
        assertEquals(4, tower.tier)
        assertEquals(BranchId.SNIPER, tower.branch)
        assertTrue(tower.effectiveRevealsStealth())

        val expectedTotal = 80 + 95 + 155 + 310
        assertEquals(expectedTotal, tower.totalInvested)
        assertEquals((expectedTotal * 0.75f).toInt(), tower.sellRefund())

        val refund = world.sellTower(tower)
        assertEquals((expectedTotal * 0.75f).toInt(), refund)
        assertTrue(pad.isFreeToBuild)
        assertTrue(world.towers.isEmpty())
    }

    @Test
    fun stealthRequiresRevealAndAirRequiresAntiAir() {
        val world = SimulationWorld(MapCatalog.MAPS[6])
        val pads = world.pads.filter { it.isFreeToBuild }

        // Howitzer cannot hit Air, cannot reveal Stealth
        val howitzer = world.placeTower(pads[0].id, TowerId.HOWITZER)!!
        val chopper = world.spawnEnemy(EnemyId.CHOPPER, 0, startDist = 200f)
        chopper.x = howitzer.x + 100f; chopper.y = howitzer.y

        val stealth = world.spawnEnemy(EnemyId.STEALTH, 0, startDist = 200f)
        stealth.x = howitzer.x + 100f; stealth.y = howitzer.y

        for (i in 0 until 120) world.stepSimulation(SimulationWorld.FIXED_DT)
        assertEquals("Howitzer must not target Air chopper", chopper.maxHp, chopper.hp, 0.01f)
        assertEquals("Howitzer must not target unrevealed Stealth", stealth.maxHp, stealth.hp, 0.01f)

        // Sell howitzer on pads[0] and place Radar on pads[0] to verify Stealth reveal along road
        world.sellTower(howitzer)
        world.placeTower(pads[0].id, TowerId.RADAR)!!
        val stealth2 = world.spawnEnemy(EnemyId.STEALTH, 0, startDist = 180f)
        world.stepSimulation(SimulationWorld.FIXED_DT)
        assertTrue("Radar aura should reveal nearby stealth unit", stealth2.isRevealedByAura)
    }

    @Test
    fun empStripsShieldAndChainsAcrossEnemies() {
        val world = SimulationWorld(MapCatalog.MAPS[6])
        val pad = world.pads.first { it.isFreeToBuild }
        val cryo = world.placeTower(pad.id, TowerId.CRYO)!!
        world.upgradeTower(cryo)
        world.upgradeTower(cryo)
        world.upgradeTower(cryo, BranchId.EMP)

        val boss = world.spawnEnemy(EnemyId.BOSS_GOLIATH, 0, startDist = 50f)
        boss.x = cryo.x + 120f; boss.y = cryo.y
        val initialShield = boss.shieldHp

        for (i in 0 until 90) world.stepSimulation(SimulationWorld.FIXED_DT)
        assertTrue("EMP should deal heavy shield damage", boss.shieldHp < initialShield - 200f)
        assertTrue("EMP should leave stun or slow", boss.stunTimer > 0f || boss.slowTimer > 0f)
    }

    @Test
    fun apcSpawnsInfantryOnDeath() {
        val world = SimulationWorld(MapCatalog.MAPS[6])
        val apc = world.spawnEnemy(EnemyId.APC, 0, startDist = 300f)
        world.applyDirectDamage(apc, 5000f, armorPierce = 1f, shieldMult = 1f, sourceTower = null)
        assertTrue(apc.isDead)

        world.stepSimulation(SimulationWorld.FIXED_DT)
        assertEquals(3, world.enemies.count { it.def.id == EnemyId.INFANTRY })
    }

    @Test
    fun campaignVictoryUnlocksNextMapAndAwardsStars() {
        val store = InMemoryProgressStore()
        assertTrue(store.isMapUnlocked(0))
        assertFalse(store.isMapUnlocked(1))

        store.recordMapAttempt(0, 10, 20, 20, victory = true)
        assertEquals(3, store.getMapProgress(0).stars)
        assertTrue(store.isMapUnlocked(1))
    }

    @Test
    fun fullCampaignMapSimulationCompletesAndUnlocksNextMap() {
        val store = InMemoryProgressStore()
        val world = SimulationWorld(
            map = MapCatalog.MAPS[0],
            progressStore = store,
            autoStartWaves = true
        )

        // Realistic opening build with starting 360 cash (Sentry + Howitzer on chokepoint pads)
        assertNotNull(world.placeTower(5, TowerId.HOWITZER)) // 140 cash
        assertNotNull(world.placeTower(4, TowerId.SENTRY))   // 80 cash (220 spent)
        assertNotNull(world.placeTower(6, TowerId.SENTRY))   // 80 cash (300 spent)

        val buildPlan = listOf(
            9 to TowerId.RADAR,
            10 to TowerId.CRYO,
            11 to TowerId.SAM,
            2 to TowerId.SAPPER,
            1 to TowerId.SENTRY,
            8 to TowerId.HOWITZER,
            7 to TowerId.SAM
        )
        var planIdx = 0

        assertTrue(world.startNextWave())

        // Simulate up to 600s of campaign play, spending earned cash on new towers and upgrades
        for (step in 0 until (600 * 60)) {
            if (world.isWin || world.isLose) break

            if (step % 60 == 0) {
                if (planIdx < buildPlan.size) {
                    val (padId, tid) = buildPlan[planIdx]
                    if (world.placeTower(padId, tid) != null) {
                        planIdx++
                    }
                } else {
                    val upgradeable = world.towers
                        .filter { it.tier < 4 }
                        .minByOrNull { it.tier }
                    if (upgradeable != null) {
                        val branch = when (upgradeable.def.id) {
                            TowerId.SENTRY -> if (upgradeable.padId % 2 == 0) BranchId.VULCAN else BranchId.SNIPER
                            TowerId.CRYO -> BranchId.EMP
                            TowerId.RADAR -> BranchId.AWACS
                            else -> upgradeable.def.branchA.branch
                        }
                        world.upgradeTower(upgradeable, branch)
                    }
                }
            }

            world.stepSimulation(SimulationWorld.FIXED_DT)
            if (world.isCountdownActive && !world.isWaveActive) {
                world.startNextWave(earlyCall = true)
            }
        }

        assertFalse("Should not lose Desert Canyon with full tactical defense (lives=${world.lives})", world.isLose)
        assertTrue("Should win Desert Canyon (wave=${world.currentWave}, enemies=${world.enemies.size})", world.isWin)
        assertEquals(10, world.currentWave)
        assertTrue(store.getMapProgress(0).stars >= 1)
        assertTrue(store.isMapUnlocked(1))
    }

    @Test
    fun nextCampaignMapIndexSkipsSandboxAndAdvancesThroughEndgame() {
        assertEquals(1, MapCatalog.nextCampaignMapIndex(0))
        // OP-06 (index 5) must skip Sandbox indices 6 and 7 -> OP-07 (index 8)
        assertEquals(8, MapCatalog.nextCampaignMapIndex(5))
        // Sandbox indices are not in CAMPAIGN_MAPS
        assertNull(MapCatalog.nextCampaignMapIndex(6))
        assertNull(MapCatalog.nextCampaignMapIndex(7))
        // OP-16 (index 17) -> OP-17 (index 18) -> OP-18 (index 19) -> null
        assertEquals(18, MapCatalog.nextCampaignMapIndex(17))
        assertEquals(19, MapCatalog.nextCampaignMapIndex(18))
        assertNull(MapCatalog.nextCampaignMapIndex(19))
    }

    @Test
    fun burnDotLethalAtHqKillsEnemyWithoutLeakingLives() {
        val world = SimulationWorld(MapCatalog.MAPS[0])
        val startLives = world.lives
        val enemy = world.spawnEnemy(EnemyId.INFANTRY, 0, startDist = world.laneFollowers[0].totalLength - 0.1f)
        enemy.hp = 1f
        enemy.burnTimer = 2f
        enemy.burnDps = 1000f

        world.stepSimulation(SimulationWorld.FIXED_DT)

        assertTrue("Enemy killed by burn DoT must be dead", enemy.isDead)
        assertFalse("Enemy killed by burn DoT must not reach HQ", enemy.reachedEnd)
        assertEquals("Lives must not decrease when burn DoT kills enemy before movement", startLives, world.lives)
        assertEquals("Kill count should increment for burn DoT kill", 1, world.totalKills)
        assertTrue("Dead enemy should be removed from active list", world.enemies.isEmpty())
    }
}
