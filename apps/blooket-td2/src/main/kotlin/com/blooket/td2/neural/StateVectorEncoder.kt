package com.blooket.td2.neural

import com.blooket.td2.data.BlooketConstants
import com.blooket.td2.data.BoardStateTracker
import com.blooket.td2.data.LiveGameState
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.min

object StateVectorEncoder {

    fun encode(state: LiveGameState, board: BoardStateTracker): FloatArray {
        val towers = board.towers
        val numTowers = towers.size
        val combatTowers = towers.filter {
            val type = it.spec?.type
            type != "economy" && type != "buff_king" && type != "buff_queen"
        }
        val numCombat = combatTowers.size
        val numToucans = towers.count { it.name == "Toucan" }
        val numKings = towers.count { it.name == "King" }
        val numQueens = towers.count { it.name == "Queen" }

        val denom = max(1, numTowers).toFloat()

        val avgTier = if (numTowers > 0) (towers.sumOf { it.tier } / denom) else 0f
        val ratioMaxed = if (numTowers > 0) (towers.count { it.tier == 4 } / denom) else 0f

        val totalBuildable = BlooketConstants.BUILDABLE_TILES.size.toFloat()
        val emptyTiles = totalBuildable - board.gridOccupied.size

        val upgradableCount = towers.count { it.tier < 4 && it.canUpgrade(state.coins) }

        val rnd = state.round

        val isBossAlert = (rnd in listOf(10, 20, 28, 29, 30)) || (rnd >= 31)
        val toucanSellIndicator = (numToucans > 0 && rnd >= 40)

        val strongestRatio = towers.count { it.targetingMode == BlooketConstants.TARGET_STRONGEST } / denom
        val firstRatio = towers.count { it.targetingMode == BlooketConstants.TARGET_FIRST } / denom

        val ghostHitRatio = if (numTowers > 0) {
            towers.count { board.canTowerHitGhost(it) } / denom
        } else 0f

        val hasQueenT4 = if (board.hasQueenT4()) 1.0f else 0.0f
        val lastWaveLeakedNorm = min(1.0f, board.lastWaveLeaked / 20.0f)
        val lastWaveGhostLeakPct = board.lastWaveGhostLeakPct

        return floatArrayOf(
            rnd / 80.0f,                                          // 0
            state.lives / 100.0f,                                 // 1
            ln1p(state.coins.toDouble()).toFloat() / 10.0f,       // 2
            numTowers / 30.0f,                                    // 3
            numCombat / 20.0f,                                    // 4
            numToucans / 10.0f,                                   // 5
            numKings / 3.0f,                                      // 6
            numQueens / 3.0f,                                     // 7
            avgTier / 4.0f,                                       // 8
            ratioMaxed,                                           // 9
            emptyTiles / totalBuildable,                          // 10
            upgradableCount / denom,                              // 11
            if (rnd <= 15) 1.0f else 0.0f,                        // 12
            if (rnd in 16..35) 1.0f else 0.0f,                    // 13
            if (rnd in 36..55) 1.0f else 0.0f,                    // 14
            if (rnd >= 56) 1.0f else 0.0f,                        // 15
            if (isBossAlert) 1.0f else 0.0f,                      // 16
            if (toucanSellIndicator) 1.0f else 0.0f,              // 17
            strongestRatio,                                       // 18
            firstRatio,                                           // 19
            board.totalDamageEstimate / 50000.0f,                 // 20
            ghostHitRatio,                                        // 21
            hasQueenT4,                                           // 22
            lastWaveLeakedNorm,                                   // 23
            lastWaveGhostLeakPct,                                 // 24
            1.0f                                                  // 25: bias
        )
    }
}
