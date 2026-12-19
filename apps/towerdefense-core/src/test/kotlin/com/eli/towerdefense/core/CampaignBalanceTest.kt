package com.eli.towerdefense.core

import com.eli.towerdefense.core.model.*
import com.eli.towerdefense.core.sim.SimulationWorld
import org.junit.Assert.assertTrue
import org.junit.Test

class CampaignBalanceTest {

    @Test
    fun allEighteenCampaignMapsAreWinnableWithoutCheats() {
        val campaignIndices = (0..5) + (8..19)
        for (idx in campaignIndices) {
            val map = MapCatalog.MAPS[idx]
            val world = SimulationWorld(map, progressStore = InMemoryProgressStore(), autoStartWaves = true)
            val followers = map.lanes.map { PathFollower(it) }

            val orderedPads = world.pads.sortedByDescending { pad ->
                map.lanes.sumOf { lane ->
                    lane.zipWithNext().sumOf { (a, b) ->
                        (0..4).count { k ->
                            val t = k / 4f
                            val px = a.x + (b.x - a.x) * t
                            val py = a.y + (b.y - a.y) * t
                            kotlin.math.hypot((px - pad.x).toDouble(), (py - pad.y).toDouble()) <= 260.0
                        }
                    }
                } + if (pad.isHighGround) 2 else 0
            }

            world.startNextWave(earlyCall = false)
            var ticks = 0
            val maxTicks = 60 * 900

            while (!world.isWin && !world.isLose && ticks < maxTicks) {
                if (ticks % 12 == 0) {
                    applyStrategicSpend(world, orderedPads)
                }
                world.stepSimulation(SimulationWorld.FIXED_DT)
                ticks++
            }

            assertTrue(
                "Map ${map.index} (${map.name}) failed: isWin=${world.isWin}, isLose=${world.isLose}, wave=${world.currentWave}/${map.waves.size}, lives=${world.lives}, cash=${world.cash}",
                world.isWin && world.lives > 0
            )
        }
    }

    private fun applyStrategicSpend(
        world: SimulationWorld,
        orderedPads: List<com.eli.towerdefense.core.sim.PadState>
    ) {
        val freePads = orderedPads.filter { it.isFreeToBuild }
        val maxInitialTowers = (4 + world.currentWave / 2).coerceAtMost(orderedPads.size)
        if (freePads.isNotEmpty() && world.towers.size < maxInitialTowers) {
            val desiredType = when {
                world.towers.count { it.def.id == TowerId.SENTRY } < 2 -> TowerId.SENTRY
                world.towers.count { it.def.id == TowerId.RADAR } < 1 && world.currentWave >= 4 -> TowerId.RADAR
                world.towers.count { it.def.id == TowerId.SAM } < 1 && world.currentWave >= 3 -> TowerId.SAM
                world.towers.count { it.def.id == TowerId.HOWITZER } < 1 -> TowerId.HOWITZER
                world.towers.count { it.def.id == TowerId.CRYO } < 1 -> TowerId.CRYO
                world.towers.count { it.def.id == TowerId.SAM } < 2 -> TowerId.SAM
                world.towers.size % 3 == 0 -> TowerId.HOWITZER
                world.towers.size % 3 == 1 -> TowerId.SENTRY
                else -> TowerId.SAM
            }
            val cost = TowerCatalog.ALL.getValue(desiredType).baseCost
            if (world.cash >= cost) {
                world.placeTower(freePads.first().id, desiredType)
                return
            }
        }

        val blocked = orderedPads.firstOrNull { it.hasObstacle && world.cash >= it.spec.clearCost }
        if (blocked != null && world.towers.size < 8) {
            world.clearObstacle(blocked.id)
            return
        }

        val radarNeedingAwacs = world.towers.firstOrNull { it.def.id == TowerId.RADAR && it.tier < 4 }
        val upgradeCandidate = if (world.currentWave >= 6 && radarNeedingAwacs != null) {
            radarNeedingAwacs
        } else {
            world.towers
                .filter { it.tier < 4 }
                .minByOrNull { it.tier }
        }
        if (upgradeCandidate != null) {
            val branch = if (upgradeCandidate.tier == 3) {
                when (upgradeCandidate.def.id) {
                    TowerId.SENTRY -> if (world.towers.count { it.branch == BranchId.SNIPER } == 0) BranchId.SNIPER else BranchId.VULCAN
                    TowerId.HOWITZER -> BranchId.SIEGE
                    TowerId.SAM -> BranchId.RAIL_SAM
                    TowerId.CRYO -> BranchId.EMP
                    TowerId.SAPPER -> BranchId.CLUSTER_MINE
                    TowerId.RADAR -> BranchId.AWACS
                }
            } else BranchId.NONE
            if (world.cash >= (upgradeCandidate.nextUpgradeCost(branch) ?: Int.MAX_VALUE)) {
                world.upgradeTower(upgradeCandidate, branch)
            }
        }
    }
}
