package com.blooket.td2.data

data class PlacedTower(
    val name: String,
    val row: Int,
    val col: Int,
    var tier: Int = 0, // 0..4
    var targetingMode: Int = BlooketConstants.TARGET_FIRST,
    var totalInvested: Int = 0
) {
    val spec: BlooketConstants.BlookDefinition?
        get() = BlooketConstants.BLOOKS[name]

    fun canUpgrade(coins: Int): Boolean {
        if (tier >= 4) return false
        val nextCost = spec?.tiers?.getOrNull(tier + 1)?.cost ?: return false
        return coins >= nextCost
    }

    val currentDmg: Int
        get() = spec?.tiers?.getOrNull(tier)?.dmg ?: 0

    val currentRange: Float
        get() = spec?.tiers?.getOrNull(tier)?.range ?: 0f
}

data class LiveGameState(
    val isActive: Boolean = false,
    val screenPhase: String = "STANDBY",
    val mapName: String = "Sunny Meadow",
    val difficulty: String = "easy",
    val round: Int = 1,
    val coins: Int = 50,
    val lives: Int = 100,
    val towers: List<PlacedTower> = emptyList(),
    val totalDamageEstimate: Float = 0f,
    val lastWaveLeaked: Int = 0,
    val lastWaveGhostLeakPct: Float = 0f,
    val canvasBounds: CanvasBounds? = null
)

data class CanvasBounds(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val devicePixelRatio: Float
)

sealed class AgentDecision {
    data class Place(
        val blookName: String,
        val row: Int,
        val col: Int,
        val cost: Int,
        val targetingMode: Int,
        val isAffordable: Boolean
    ) : AgentDecision()

    data class Upgrade(
        val blookName: String,
        val row: Int,
        val col: Int,
        val nextTier: Int,
        val cost: Int,
        val isAffordable: Boolean
    ) : AgentDecision()

    data class ChangeTarget(
        val blookName: String,
        val row: Int,
        val col: Int,
        val newTargetMode: Int
    ) : AgentDecision()

    data class Sell(
        val blookName: String,
        val row: Int,
        val col: Int,
        val refund: Int
    ) : AgentDecision()

    data class Pass(
        val reason: String
    ) : AgentDecision()
}
