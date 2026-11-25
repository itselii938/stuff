package com.eli.towerdefense.core.model

data class EnemyDefinition(
    val id: EnemyId,
    val maxHp: Float,
    val speed: Float,
    val reward: Int,
    val livesCost: Int,
    val armor: Float = 0f,           // 0..0.75 fraction reduced for non-AP
    val shieldHp: Float = 0f,
    val isAir: Boolean = false,
    val isStealth: Boolean = false,
    val healAuraPerSec: Float = 0f,
    val healAuraRadius: Float = 0f,
    val spawnOnDeathId: EnemyId? = null,
    val spawnOnDeathCount: Int = 0,
    val isBoss: Boolean = false,
    val radius: Float = 24f,
    val spriteName: String,
    val rotorSpriteName: String? = null,
    val summary: String
)

object EnemyCatalog {
    val ALL: Map<EnemyId, EnemyDefinition> = mapOf(
        EnemyId.INFANTRY to EnemyDefinition(
            id = EnemyId.INFANTRY,
            maxHp = 65f,
            speed = 92f,
            reward = 7,
            livesCost = 1,
            radius = 22f,
            spriteName = "enemy_infantry",
            summary = "Fast light infantry squads. Weak to Sentry fire and explosions."
        ),
        EnemyId.RIOT to EnemyDefinition(
            id = EnemyId.RIOT,
            maxHp = 190f,
            speed = 70f,
            reward = 14,
            livesCost = 1,
            armor = 0.45f,
            radius = 25f,
            spriteName = "enemy_riot",
            summary = "Heavy ballistic shields absorb 45% of standard bullets. Counter with Howitzers or Burn."
        ),
        EnemyId.BUGGY to EnemyDefinition(
            id = EnemyId.BUGGY,
            maxHp = 140f,
            speed = 165f,
            reward = 15,
            livesCost = 1,
            radius = 26f,
            spriteName = "enemy_buggy",
            summary = "High-speed scout 4x4 designed to slip past slow turrets. Slow with Cryo."
        ),
        EnemyId.APC to EnemyDefinition(
            id = EnemyId.APC,
            maxHp = 440f,
            speed = 84f,
            reward = 30,
            livesCost = 2,
            armor = 0.35f,
            spawnOnDeathId = EnemyId.INFANTRY,
            spawnOnDeathCount = 3,
            radius = 30f,
            spriteName = "enemy_apc",
            summary = "Armored transport that deploys 3 Rifle Squads when destroyed."
        ),
        EnemyId.TANK to EnemyDefinition(
            id = EnemyId.TANK,
            maxHp = 720f,
            speed = 58f,
            reward = 45,
            livesCost = 2,
            armor = 0.55f,
            radius = 34f,
            spriteName = "enemy_tank",
            summary = "Heavy main battle tank (55% armor). Weak to Howitzers, Mines, Sniper & Rail-SAM."
        ),
        EnemyId.STEALTH to EnemyDefinition(
            id = EnemyId.STEALTH,
            maxHp = 180f,
            speed = 115f,
            reward = 24,
            livesCost = 2,
            isStealth = true,
            radius = 24f,
            spriteName = "enemy_stealth",
            summary = "Cloaked operative. Untargetable without Command Radar, Sniper, or EMP reveal."
        ),
        EnemyId.CHOPPER to EnemyDefinition(
            id = EnemyId.CHOPPER,
            maxHp = 320f,
            speed = 118f,
            reward = 32,
            livesCost = 2,
            isAir = true,
            radius = 32f,
            spriteName = "enemy_chopper_body",
            rotorSpriteName = "enemy_chopper_rotor",
            summary = "Flies straight over roads and terrain toward HQ. Counter with SAM, Sentry, or Cryo/EMP."
        ),
        EnemyId.MEDIC to EnemyDefinition(
            id = EnemyId.MEDIC,
            maxHp = 260f,
            speed = 82f,
            reward = 28,
            livesCost = 2,
            healAuraPerSec = 26f,
            healAuraRadius = 155f,
            radius = 28f,
            spriteName = "enemy_medic",
            summary = "Field repair convoy restoring HP to nearby ground units. Focus it with Strongest priority."
        ),
        EnemyId.BOSS_GOLIATH to EnemyDefinition(
            id = EnemyId.BOSS_GOLIATH,
            maxHp = 4800f,
            speed = 42f,
            reward = 320,
            livesCost = 8,
            armor = 0.55f,
            shieldHp = 1200f,
            isBoss = true,
            radius = 52f,
            spriteName = "boss_goliath",
            summary = "Boss Landship with regenerating energy shields. Strip shields quickly with EMP Tesla!"
        ),
        EnemyId.BOSS_VALKYRIE to EnemyDefinition(
            id = EnemyId.BOSS_VALKYRIE,
            maxHp = 4400f,
            speed = 64f,
            reward = 360,
            livesCost = 8,
            armor = 0.35f,
            shieldHp = 900f,
            isAir = true,
            isBoss = true,
            radius = 50f,
            spriteName = "boss_valkyrie",
            rotorSpriteName = "enemy_chopper_rotor",
            summary = "Heavy airborne gunship boss bypassing ground roads. Build Rail-SAM & Vulcan defenses."
        ),
        EnemyId.BOSS_JUGGERNAUT to EnemyDefinition(
            id = EnemyId.BOSS_JUGGERNAUT,
            maxHp = 7400f,
            speed = 44f,
            reward = 500,
            livesCost = 10,
            armor = 0.60f,
            shieldHp = 1600f,
            isBoss = true,
            radius = 54f,
            spriteName = "boss_juggernaut",
            summary = "Armored Siege Boss that surges speed & deploys Buggy escorts at 50% HP."
        )
    )

    val ORDERED: List<EnemyDefinition> = EnemyId.entries.map { ALL.getValue(it) }
}
