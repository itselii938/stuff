package com.blooket.td2.data

import kotlin.math.hypot

class BoardStateTracker {
    private val _towers = mutableListOf<PlacedTower>()
    val towers: List<PlacedTower> get() = _towers.toList()

    val gridOccupied: Set<Pair<Int, Int>>
        get() = _towers.map { Pair(it.row, it.col) }.toSet()

    var lastWaveLeaked: Int = 0
    var lastWaveGhostLeakPct: Float = 0f
    var totalDamageEstimate: Float = 0f

    fun clear() {
        _towers.clear()
        lastWaveLeaked = 0
        lastWaveGhostLeakPct = 0f
        totalDamageEstimate = 0f
    }

    fun getTowerAt(row: Int, col: Int): PlacedTower? {
        return _towers.firstOrNull { it.row == row && it.col == col }
    }

    fun placeTower(name: String, row: Int, col: Int, initialTarget: Int = BlooketConstants.TARGET_FIRST): Boolean {
        if (_towers.any { it.row == row && it.col == col }) return false
        val spec = BlooketConstants.BLOOKS[name] ?: return false
        _towers.add(
            PlacedTower(
                name = name,
                row = row,
                col = col,
                tier = 0,
                targetingMode = initialTarget,
                totalInvested = spec.baseCost
            )
        )
        return true
    }

    fun upgradeTowerAt(row: Int, col: Int): Boolean {
        val tower = _towers.firstOrNull { it.row == row && it.col == col } ?: return false
        if (tower.tier >= 4) return false
        val nextCost = tower.spec?.tiers?.getOrNull(tower.tier + 1)?.cost ?: return false
        tower.tier += 1
        tower.totalInvested += nextCost
        return true
    }

    fun sellTowerAt(row: Int, col: Int): Int {
        val tower = _towers.firstOrNull { it.row == row && it.col == col } ?: return 0
        val refund = (tower.totalInvested * 0.70f).toInt()
        _towers.remove(tower)
        return refund
    }

    fun setTargetingModeAt(row: Int, col: Int, mode: Int): Boolean {
        val tower = _towers.firstOrNull { it.row == row && it.col == col } ?: return false
        tower.targetingMode = mode
        return true
    }

    /**
     * Checks if a tower can hit ghost enemies:
     * Has innate ghost vision OR is within range of a Tier 4 Queen (+ aura).
     */
    fun canTowerHitGhost(tower: PlacedTower): Boolean {
        if (tower.spec?.ghostDetect == true) return true
        // Check Queen Tier 4 aura
        for (q in _towers) {
            if (q.name == "Queen" && q.tier == 4) {
                val dist = hypot((tower.row - q.row).toFloat(), (tower.col - q.col).toFloat())
                if (dist <= 5.0f) {
                    return true
                }
            }
        }
        return false
    }

    fun hasQueenT4(): Boolean {
        return _towers.any { it.name == "Queen" && it.tier == 4 }
    }
}
