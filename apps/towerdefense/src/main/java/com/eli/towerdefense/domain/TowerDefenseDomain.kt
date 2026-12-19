package com.eli.towerdefense.domain

import com.eli.towerdefense.core.model.BranchId
import com.eli.towerdefense.core.model.EnemyId
import com.eli.towerdefense.core.model.MapCatalog
import com.eli.towerdefense.core.model.MapProgress
import com.eli.towerdefense.core.model.ObstacleKind
import com.eli.towerdefense.core.model.TargetPriority
import com.eli.towerdefense.core.model.TowerId

data class CampaignSummary(
    val completedOps: Int,
    val totalOps: Int,
    val earnedStars: Int,
    val maxStars: Int
)

data class SelectedTowerSnapshot(
    val towerEntityId: Int,
    val towerId: TowerId,
    val displayName: String,
    val tier: Int,
    val branch: BranchId,
    val priority: TargetPriority,
    val kills: Int,
    val sellRefund: Int,
    val canUpgradeStandard: Boolean,
    val standardUpgradeCost: Int?,
    val branchA: BranchId?,
    val branchACost: Int?,
    val branchB: BranchId?,
    val branchBCost: Int?
)

data class SelectedObstacleSnapshot(
    val padId: Int,
    val kind: ObstacleKind,
    val clearCost: Int
)

data class BattleHudSnapshot(
    val mapIndex: Int = 0,
    val mapName: String = "",
    val isSandbox: Boolean = false,
    val lives: Int = 20,
    val startingLives: Int = 20,
    val cash: Int = 360,
    val currentWave: Int = 0,
    val totalWaves: Int = 10,
    val isWaveActive: Boolean = false,
    val isCountdownActive: Boolean = false,
    val countdownTimer: Float = 0f,
    val speedMultiplier: Int = 1,
    val isPaused: Boolean = false,
    val isWin: Boolean = false,
    val isLose: Boolean = false,
    val earnedStars: Int = 0,
    val totalKills: Int = 0,
    val placementTowerId: TowerId? = null,
    val selectedTower: SelectedTowerSnapshot? = null,
    val selectedObstacle: SelectedObstacleSnapshot? = null,
    val sandboxInfiniteCash: Boolean = true
)

sealed interface BattleCommand {
    data class LoadMap(val mapIndex: Int) : BattleCommand
    data object RestartMap : BattleCommand
    data object StartOrCallWave : BattleCommand
    data object ToggleSpeed : BattleCommand
    data class SetPaused(val paused: Boolean) : BattleCommand
    data class SelectPlacement(val towerId: TowerId?) : BattleCommand
    data object ClearSelection : BattleCommand
    data object CyclePriority : BattleCommand
    data class UpgradeSelected(val branch: BranchId = BranchId.NONE) : BattleCommand
    data object SellSelected : BattleCommand
    data object ClearSelectedObstacle : BattleCommand
    data class SpawnSandboxEnemy(val enemyId: EnemyId, val count: Int, val interval: Float) : BattleCommand
    data object ToggleSandboxCash : BattleCommand
}

object TowerDefenseDomain {
    val CAMPAIGN_INDICES: List<Int> = MapCatalog.MAPS.filterNot { it.isSandbox }.map { it.index }
    val SANDBOX_INDICES: List<Int> = MapCatalog.MAPS.filter { it.isSandbox }.map { it.index }

    fun campaignOpsSummary(progressByIndex: Map<Int, MapProgress>): CampaignSummary {
        val completed = CAMPAIGN_INDICES.count { progressByIndex[it]?.beaten == true }
        val stars = CAMPAIGN_INDICES.sumOf { (progressByIndex[it]?.stars ?: 0).coerceIn(0, 3) }
        return CampaignSummary(
            completedOps = completed,
            totalOps = CAMPAIGN_INDICES.size,
            earnedStars = stars,
            maxStars = CAMPAIGN_INDICES.size * 3
        )
    }

    fun nextPlayableCampaignIndex(progressByIndex: Map<Int, MapProgress>): Int {
        for (idx in CAMPAIGN_INDICES) {
            val prev = MapCatalog.previousCampaignMapIndex(idx)
            val unlocked = prev == null || progressByIndex[prev]?.beaten == true
            val beaten = progressByIndex[idx]?.beaten == true
            if (unlocked && !beaten) return idx
        }
        return CAMPAIGN_INDICES.lastOrNull() ?: 0
    }

    fun nextCampaignMapIndex(mapIndex: Int): Int? {
        val pos = CAMPAIGN_INDICES.indexOf(mapIndex)
        return if (pos >= 0 && pos + 1 < CAMPAIGN_INDICES.size) CAMPAIGN_INDICES[pos + 1] else null
    }
}
