package com.eli.towerdefense.core.model

data class TowerLevelSpec(
    val tier: Int,
    val branch: BranchId = BranchId.NONE,
    val upgradeCost: Int,
    val damage: Float,
    val fireRateSec: Float,
    val range: Float,
    val splashRadius: Float = 0f,
    val armorPierce: Float = 0f,
    val slowFactor: Float = 0f,       // e.g. 0.42 => 42% slower
    val slowDuration: Float = 0f,
    val brittleBonus: Float = 0f,     // e.g. 0.20 => +20% damage taken
    val burnDps: Float = 0f,
    val burnDuration: Float = 0f,
    val napalmPoolDuration: Float = 0f,
    val chainCount: Int = 0,
    val stunDuration: Float = 0f,
    val shieldDamageMult: Float = 1f,
    val canHitGround: Boolean = true,
    val canHitAir: Boolean = false,
    val revealsStealth: Boolean = false,
    val critChance: Float = 0f,
    val critMultiplier: Float = 2.0f,
    val maxMines: Int = 0,
    val auraRangeBoost: Float = 0f,
    val auraRateBoost: Float = 0f,
    val auraDiscount: Float = 0f,
    val waveCashBonus: Int = 0,
    val turretSprite: String,
    val muzzleLength: Float = 44f
)

data class TowerDefinition(
    val id: TowerId,
    val baseCost: Int,
    val baseSprite: String,
    val accentHex: Int,
    val description: String,
    val tiers: List<TowerLevelSpec>,     // Tier 1, 2, 3
    val branchA: TowerLevelSpec,         // Tier 4 Branch A
    val branchB: TowerLevelSpec          // Tier 4 Branch B
) {
    fun specFor(tier: Int, branch: BranchId): TowerLevelSpec = when {
        tier >= 4 && branch == branchA.branch -> branchA
        tier >= 4 && branch == branchB.branch -> branchB
        else -> tiers[(tier - 1).coerceIn(0, tiers.lastIndex)]
    }
}

object TowerCatalog {
    val ALL: Map<TowerId, TowerDefinition> = mapOf(
        TowerId.SENTRY to TowerDefinition(
            id = TowerId.SENTRY,
            baseCost = 80,
            baseSprite = "tower_sentry_base",
            accentHex = 0x7BA64A,
            description = "Rapid-fire kinetic turret. Hits ground & air; evolves into Shredder Minigun or Stealth-piercing Sniper.",
            tiers = listOf(
                TowerLevelSpec(
                    tier = 1, upgradeCost = 0, damage = 11f, fireRateSec = 0.22f, range = 250f,
                    canHitGround = true, canHitAir = true, turretSprite = "tower_sentry_turret_1", muzzleLength = 44f
                ),
                TowerLevelSpec(
                    tier = 2, upgradeCost = 95, damage = 16f, fireRateSec = 0.17f, range = 275f,
                    canHitGround = true, canHitAir = true, turretSprite = "tower_sentry_turret_2", muzzleLength = 46f
                ),
                TowerLevelSpec(
                    tier = 3, upgradeCost = 155, damage = 23f, fireRateSec = 0.13f, range = 305f,
                    armorPierce = 0.15f, canHitGround = true, canHitAir = true,
                    turretSprite = "tower_sentry_turret_3", muzzleLength = 50f
                )
            ),
            branchA = TowerLevelSpec(
                tier = 4, branch = BranchId.VULCAN, upgradeCost = 290, damage = 24f, fireRateSec = 0.075f, range = 325f,
                armorPierce = 0.35f, canHitGround = true, canHitAir = true,
                turretSprite = "tower_sentry_turret_vulcan", muzzleLength = 52f
            ),
            branchB = TowerLevelSpec(
                tier = 4, branch = BranchId.SNIPER, upgradeCost = 310, damage = 185f, fireRateSec = 1.05f, range = 520f,
                armorPierce = 0.75f, canHitGround = true, canHitAir = true, revealsStealth = true,
                critChance = 0.28f, critMultiplier = 2.4f,
                turretSprite = "tower_sentry_turret_sniper", muzzleLength = 58f
            )
        ),

        TowerId.HOWITZER to TowerDefinition(
            id = TowerId.HOWITZER,
            baseCost = 140,
            baseSprite = "tower_howitzer_base",
            accentHex = 0xD98A36,
            description = "Heavy artillery firing arcing AoE shells that crush groups and armored vehicles.",
            tiers = listOf(
                TowerLevelSpec(
                    tier = 1, upgradeCost = 0, damage = 48f, fireRateSec = 1.35f, range = 310f,
                    splashRadius = 92f, armorPierce = 0.45f, turretSprite = "tower_howitzer_turret_1", muzzleLength = 44f
                ),
                TowerLevelSpec(
                    tier = 2, upgradeCost = 135, damage = 78f, fireRateSec = 1.18f, range = 345f,
                    splashRadius = 112f, armorPierce = 0.55f, turretSprite = "tower_howitzer_turret_2", muzzleLength = 48f
                ),
                TowerLevelSpec(
                    tier = 3, upgradeCost = 210, damage = 122f, fireRateSec = 1.02f, range = 380f,
                    splashRadius = 132f, armorPierce = 0.65f, turretSprite = "tower_howitzer_turret_3", muzzleLength = 52f
                )
            ),
            branchA = TowerLevelSpec(
                tier = 4, branch = BranchId.SIEGE, upgradeCost = 360, damage = 260f, fireRateSec = 1.30f, range = 430f,
                splashRadius = 172f, armorPierce = 0.85f, stunDuration = 0.55f,
                turretSprite = "tower_howitzer_turret_siege", muzzleLength = 58f
            ),
            branchB = TowerLevelSpec(
                tier = 4, branch = BranchId.NAPALM, upgradeCost = 340, damage = 130f, fireRateSec = 1.05f, range = 400f,
                splashRadius = 150f, armorPierce = 0.60f, burnDps = 38f, burnDuration = 3.5f, napalmPoolDuration = 4.0f,
                turretSprite = "tower_howitzer_turret_napalm", muzzleLength = 48f
            )
        ),

        TowerId.SAM to TowerDefinition(
            id = TowerId.SAM,
            baseCost = 175,
            baseSprite = "tower_sam_base",
            accentHex = 0x4A8FE2,
            description = "Long-range homing rocket battery. High air damage and reliable anti-armor interceptors.",
            tiers = listOf(
                TowerLevelSpec(
                    tier = 1, upgradeCost = 0, damage = 62f, fireRateSec = 1.25f, range = 420f,
                    splashRadius = 46f, armorPierce = 0.55f, canHitGround = true, canHitAir = true,
                    turretSprite = "tower_sam_turret_1", muzzleLength = 40f
                ),
                TowerLevelSpec(
                    tier = 2, upgradeCost = 150, damage = 96f, fireRateSec = 1.08f, range = 465f,
                    splashRadius = 56f, armorPierce = 0.65f, canHitGround = true, canHitAir = true,
                    turretSprite = "tower_sam_turret_2", muzzleLength = 42f
                ),
                TowerLevelSpec(
                    tier = 3, upgradeCost = 230, damage = 145f, fireRateSec = 0.92f, range = 520f,
                    splashRadius = 68f, armorPierce = 0.75f, canHitGround = true, canHitAir = true,
                    turretSprite = "tower_sam_turret_3", muzzleLength = 44f
                )
            ),
            branchA = TowerLevelSpec(
                tier = 4, branch = BranchId.HYDRA, upgradeCost = 390, damage = 88f, fireRateSec = 0.88f, range = 540f,
                splashRadius = 82f, armorPierce = 0.70f, chainCount = 4, // 4-missile salvo!
                canHitGround = true, canHitAir = true, turretSprite = "tower_sam_turret_hydra", muzzleLength = 46f
            ),
            branchB = TowerLevelSpec(
                tier = 4, branch = BranchId.RAIL_SAM, upgradeCost = 410, damage = 440f, fireRateSec = 1.45f, range = 660f,
                splashRadius = 40f, armorPierce = 1.0f, shieldDamageMult = 1.6f, critChance = 0.22f, critMultiplier = 2.0f,
                canHitGround = true, canHitAir = true, turretSprite = "tower_sam_turret_rail", muzzleLength = 54f
            )
        ),

        TowerId.CRYO to TowerDefinition(
            id = TowerId.CRYO,
            baseCost = 120,
            baseSprite = "tower_cryo_base",
            accentHex = 0x52D8F2,
            description = "Area crowd-control emitter. Chills enemies and branches into Permafrost Cryo or Shield-breaking EMP Tesla.",
            tiers = listOf(
                TowerLevelSpec(
                    tier = 1, upgradeCost = 0, damage = 10f, fireRateSec = 1.15f, range = 225f,
                    slowFactor = 0.34f, slowDuration = 2.6f, shieldDamageMult = 1.8f,
                    canHitGround = true, canHitAir = true, turretSprite = "tower_cryo_turret_1", muzzleLength = 20f
                ),
                TowerLevelSpec(
                    tier = 2, upgradeCost = 110, damage = 16f, fireRateSec = 1.00f, range = 250f,
                    slowFactor = 0.42f, slowDuration = 3.0f, shieldDamageMult = 2.2f,
                    canHitGround = true, canHitAir = true, turretSprite = "tower_cryo_turret_2", muzzleLength = 22f
                ),
                TowerLevelSpec(
                    tier = 3, upgradeCost = 175, damage = 24f, fireRateSec = 0.88f, range = 278f,
                    slowFactor = 0.50f, slowDuration = 3.4f, brittleBonus = 0.12f, shieldDamageMult = 2.5f,
                    canHitGround = true, canHitAir = true, turretSprite = "tower_cryo_turret_3", muzzleLength = 24f
                )
            ),
            branchA = TowerLevelSpec(
                tier = 4, branch = BranchId.FROST, upgradeCost = 300, damage = 32f, fireRateSec = 0.78f, range = 310f,
                slowFactor = 0.62f, slowDuration = 4.2f, brittleBonus = 0.25f,
                canHitGround = true, canHitAir = true, turretSprite = "tower_cryo_turret_frost", muzzleLength = 28f
            ),
            branchB = TowerLevelSpec(
                tier = 4, branch = BranchId.EMP, upgradeCost = 340, damage = 68f, fireRateSec = 0.92f, range = 320f,
                chainCount = 5, stunDuration = 0.65f, slowFactor = 0.25f, slowDuration = 1.5f,
                shieldDamageMult = 4.0f, revealsStealth = true, canHitGround = true, canHitAir = true,
                turretSprite = "tower_cryo_turret_emp", muzzleLength = 28f
            )
        ),

        TowerId.SAPPER to TowerDefinition(
            id = TowerId.SAPPER,
            baseCost = 155,
            baseSprite = "tower_sapper_base",
            accentHex = 0xD94E43,
            description = "Deploys lethal proximity mines on nearby roads for devastating choke-point bursts.",
            tiers = listOf(
                TowerLevelSpec(
                    tier = 1, upgradeCost = 0, damage = 140f, fireRateSec = 2.40f, range = 205f,
                    splashRadius = 96f, armorPierce = 0.65f, maxMines = 3,
                    turretSprite = "tower_sapper_turret_1", muzzleLength = 24f
                ),
                TowerLevelSpec(
                    tier = 2, upgradeCost = 135, damage = 215f, fireRateSec = 2.00f, range = 225f,
                    splashRadius = 110f, armorPierce = 0.75f, maxMines = 4,
                    turretSprite = "tower_sapper_turret_1", muzzleLength = 24f
                ),
                TowerLevelSpec(
                    tier = 3, upgradeCost = 205, damage = 320f, fireRateSec = 1.65f, range = 245f,
                    splashRadius = 125f, armorPierce = 0.85f, maxMines = 5,
                    turretSprite = "tower_sapper_turret_cluster", muzzleLength = 26f
                )
            ),
            branchA = TowerLevelSpec(
                tier = 4, branch = BranchId.CLUSTER_MINE, upgradeCost = 335, damage = 440f, fireRateSec = 1.25f, range = 285f,
                splashRadius = 145f, armorPierce = 0.90f, maxMines = 8,
                turretSprite = "tower_sapper_turret_cluster", muzzleLength = 26f
            ),
            branchB = TowerLevelSpec(
                tier = 4, branch = BranchId.THERMOBARIC, upgradeCost = 360, damage = 520f, fireRateSec = 2.50f, range = 235f,
                splashRadius = 215f, armorPierce = 0.95f, burnDps = 45f, burnDuration = 3.0f, stunDuration = 0.45f,
                maxMines = 0, turretSprite = "tower_sapper_turret_thermo", muzzleLength = 24f
            )
        ),

        TowerId.RADAR to TowerDefinition(
            id = TowerId.RADAR,
            baseCost = 130,
            baseSprite = "tower_radar_base",
            accentHex = 0x56E0AA,
            description = "Support array. Boosts nearby tower range & fire rate, reveals Stealth units, or drops Supply cash.",
            tiers = listOf(
                TowerLevelSpec(
                    tier = 1, upgradeCost = 0, damage = 0f, fireRateSec = 1f, range = 270f,
                    canHitGround = false, canHitAir = false, revealsStealth = true,
                    auraRangeBoost = 0.12f, auraRateBoost = 0.10f,
                    turretSprite = "tower_radar_dish", muzzleLength = 10f
                ),
                TowerLevelSpec(
                    tier = 2, upgradeCost = 120, damage = 0f, fireRateSec = 1f, range = 310f,
                    canHitGround = false, canHitAir = false, revealsStealth = true,
                    auraRangeBoost = 0.18f, auraRateBoost = 0.16f, waveCashBonus = 25,
                    turretSprite = "tower_radar_dish", muzzleLength = 10f
                ),
                TowerLevelSpec(
                    tier = 3, upgradeCost = 185, damage = 0f, fireRateSec = 1f, range = 350f,
                    canHitGround = false, canHitAir = false, revealsStealth = true,
                    auraRangeBoost = 0.24f, auraRateBoost = 0.24f, waveCashBonus = 50,
                    turretSprite = "tower_radar_dish", muzzleLength = 10f
                )
            ),
            branchA = TowerLevelSpec(
                tier = 4, branch = BranchId.AWACS, upgradeCost = 320, damage = 0f, fireRateSec = 1f, range = 440f,
                canHitGround = false, canHitAir = false, revealsStealth = true,
                auraRangeBoost = 0.34f, auraRateBoost = 0.36f, waveCashBonus = 50,
                turretSprite = "tower_radar_awacs", muzzleLength = 10f
            ),
            branchB = TowerLevelSpec(
                tier = 4, branch = BranchId.SUPPLY, upgradeCost = 290, damage = 0f, fireRateSec = 1f, range = 360f,
                canHitGround = false, canHitAir = false, revealsStealth = true,
                auraRangeBoost = 0.24f, auraRateBoost = 0.24f, auraDiscount = 0.15f, waveCashBonus = 140,
                turretSprite = "tower_radar_supply", muzzleLength = 10f
            )
        )
    )

    val ORDERED: List<TowerDefinition> = listOf(
        ALL.getValue(TowerId.SENTRY),
        ALL.getValue(TowerId.HOWITZER),
        ALL.getValue(TowerId.SAM),
        ALL.getValue(TowerId.CRYO),
        ALL.getValue(TowerId.SAPPER),
        ALL.getValue(TowerId.RADAR)
    )

    fun sellRefund(totalInvested: Int): Int = (totalInvested * 0.75f).toInt()
}
