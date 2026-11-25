package com.blooket.td2.neural

import com.blooket.td2.data.AgentDecision
import com.blooket.td2.data.BlooketConstants
import com.blooket.td2.data.BoardStateTracker
import com.blooket.td2.data.LiveGameState

object ActionDecoder {

    /**
     * Decodes 87-logit output from NeuralAgent.
     * Output slices:
     * [0..4] (5): Action scores (0: Place, 1: Upgrade, 2: Target, 3: Sell, 4: Pass)
     * [5..16] (12): Blook choice scores
     * [17..81] (65): Buildable tile scores
     * [82..86] (5): Targeting mode scores
     */
    fun decodeDecision(
        output: FloatArray,
        state: LiveGameState,
        board: BoardStateTracker
    ): AgentDecision {
        require(output.size >= 87) { "Output array must have at least 87 elements, got ${output.size}" }

        val actionScores = output.sliceArray(0 until 5)
        val blookScores = output.sliceArray(5 until 17)
        val tileScores = output.sliceArray(17 until 82)
        val targetScores = output.sliceArray(82 until 87)

        val actionType = argmax(actionScores)
        val occupied = board.gridOccupied

        when (actionType) {
            0 -> { // Place Tower
                val sortedBlookIndices = argsortDescending(blookScores)
                val sortedTileIndices = argsortDescending(tileScores)

                for (bIdx in sortedBlookIndices) {
                    val blookName = BlooketConstants.ALL_BLOOK_CHOICES.getOrNull(bIdx) ?: continue
                    val spec = BlooketConstants.BLOOKS[blookName] ?: continue
                    val cost = spec.baseCost

                    for (tIdx in sortedTileIndices) {
                        val tile = BlooketConstants.BUILDABLE_TILES.getOrNull(tIdx) ?: continue
                        if (tile !in occupied) {
                            val initTarget = argmax(targetScores)
                            val isAffordable = state.coins >= cost
                            return AgentDecision.Place(
                                blookName = blookName,
                                row = tile.first,
                                col = tile.second,
                                cost = cost,
                                targetingMode = initTarget,
                                isAffordable = isAffordable
                            )
                        }
                    }
                }
                return AgentDecision.Pass("No unoccupied buildable tiles")
            }

            1 -> { // Upgrade Tower
                val upgradables = board.towers.filter { it.tier < 4 }
                if (upgradables.isNotEmpty()) {
                    // Sort by tier desc, then dmg desc (matching optimizer.py)
                    val targetTower = upgradables.maxWithOrNull(
                        compareBy<com.blooket.td2.data.PlacedTower> { it.tier }.thenBy { it.currentDmg }
                    )
                    if (targetTower != null) {
                        val nextTier = targetTower.tier + 1
                        val cost = targetTower.spec?.tiers?.getOrNull(nextTier)?.cost ?: 0
                        return AgentDecision.Upgrade(
                            blookName = targetTower.name,
                            row = targetTower.row,
                            col = targetTower.col,
                            nextTier = nextTier,
                            cost = cost,
                            isAffordable = state.coins >= cost
                        )
                    }
                }
                // Fallback to place if nothing to upgrade
                return decodePlaceFallback(blookScores, tileScores, targetScores, state, occupied)
            }

            2 -> { // Change Targeting
                if (board.towers.isNotEmpty()) {
                    val targetMode = argmax(targetScores)
                    for (t in board.towers) {
                        val type = t.spec?.type
                        if (type != "economy" && type != "buff_king" && type != "buff_queen" && t.targetingMode != targetMode) {
                            return AgentDecision.ChangeTarget(
                                blookName = t.name,
                                row = t.row,
                                col = t.col,
                                newTargetMode = targetMode
                            )
                        }
                    }
                }
                return AgentDecision.Pass("Targeting already optimal")
            }

            3 -> { // Sell Tower
                if (board.towers.isNotEmpty() && state.round >= 20) {
                    val sellables = board.towers.sortedWith(
                        compareBy<com.blooket.td2.data.PlacedTower> {
                            if (it.name == "Toucan" && state.round >= 40) 0 else 1
                        }.thenBy { it.tier }
                    )
                    val targetTower = sellables.firstOrNull()
                    if (targetTower != null) {
                        val refund = (targetTower.totalInvested * 0.70f).toInt()
                        return AgentDecision.Sell(
                            blookName = targetTower.name,
                            row = targetTower.row,
                            col = targetTower.col,
                            refund = refund
                        )
                    }
                }
                return AgentDecision.Pass("No candidate to sell")
            }

            else -> {
                return AgentDecision.Pass("Pass / Wave in progress")
            }
        }
    }

    private fun decodePlaceFallback(
        blookScores: FloatArray,
        tileScores: FloatArray,
        targetScores: FloatArray,
        state: LiveGameState,
        occupied: Set<Pair<Int, Int>>
    ): AgentDecision {
        val sortedBlookIndices = argsortDescending(blookScores)
        val sortedTileIndices = argsortDescending(tileScores)
        for (bIdx in sortedBlookIndices) {
            val blookName = BlooketConstants.ALL_BLOOK_CHOICES.getOrNull(bIdx) ?: continue
            val spec = BlooketConstants.BLOOKS[blookName] ?: continue
            val cost = spec.baseCost
            for (tIdx in sortedTileIndices) {
                val tile = BlooketConstants.BUILDABLE_TILES.getOrNull(tIdx) ?: continue
                if (tile !in occupied) {
                    val initTarget = argmax(targetScores)
                    return AgentDecision.Place(
                        blookName = blookName,
                        row = tile.first,
                        col = tile.second,
                        cost = cost,
                        targetingMode = initTarget,
                        isAffordable = state.coins >= cost
                    )
                }
            }
        }
        return AgentDecision.Pass("Pass")
    }

    private fun argmax(arr: FloatArray): Int {
        var bestIdx = 0
        var maxVal = Float.NEGATIVE_INFINITY
        for (i in arr.indices) {
            if (arr[i] > maxVal) {
                maxVal = arr[i]
                bestIdx = i
            }
        }
        return bestIdx
    }

    private fun argsortDescending(arr: FloatArray): IntArray {
        return arr.indices.sortedByDescending { arr[it] }.toIntArray()
    }
}
