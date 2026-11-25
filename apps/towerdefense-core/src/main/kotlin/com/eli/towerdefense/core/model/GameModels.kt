package com.eli.towerdefense.core.model

object WorldMetrics {
    const val WORLD_WIDTH = 1920f
    const val WORLD_HEIGHT = 1080f
    const val HUD_TOP_HEIGHT = 86f
    const val BUILD_DOCK_WIDTH = 224f
    const val PLAYABLE_WIDTH = WORLD_WIDTH - BUILD_DOCK_WIDTH
    const val PLAYABLE_HEIGHT = WORLD_HEIGHT - HUD_TOP_HEIGHT
    const val ROAD_WIDTH = 94f
    const val PAD_RADIUS = 48f
}

data class Vec2f(val x: Float, val y: Float)

enum class TowerId(val displayName: String, val tag: String) {
    SENTRY("Sentry Gun", "KINETIC"),
    HOWITZER("Howitzer", "SPLASH"),
    SAM("SAM Battery", "ANTI-AIR"),
    CRYO("Cryo / EMP", "CONTROL"),
    SAPPER("Sapper Depot", "MINES"),
    RADAR("Command Radar", "SUPPORT")
}

enum class BranchId(val displayName: String, val shortSummary: String) {
    NONE("Standard", ""),
    VULCAN("Vulcan Minigun", "Extreme RoF + armor shred"),
    SNIPER("Marksman Bunker", "Huge range, crits & Stealth reveal"),
    SIEGE("Heavy Siege", "Massive splash + stun vs armor"),
    NAPALM("Thermite Mortar", "Burning napalm pools (DoT)"),
    HYDRA("Hydra Rocket Pod", "4-rocket salvo vs packs & air"),
    RAIL_SAM("Rail-SAM", "Hyper-velocity anti-boss & air"),
    FROST("Cryo Emitter", "Permafrost slow + +20% brittle"),
    EMP("EMP Tesla", "Chain lightning + stun + shield break"),
    CLUSTER_MINE("Cluster Minefield", "Deploys recharging road mines"),
    THERMOBARIC("Thermobaric Core", "Close-range blast shockwave"),
    AWACS("AWACS Array", "+Range, +RoF & global Stealth reveal"),
    SUPPLY("Supply Depot", "Wave cash drops & -15% aura upgrades")
}

enum class TargetPriority(val label: String) {
    FIRST("FIRST"),
    STRONGEST("STRONG"),
    CLOSEST("CLOSE"),
    LAST("LAST"),
    WEAKEST("WEAK")
}

enum class EnemyId(val displayName: String) {
    INFANTRY("Rifle Squad"),
    RIOT("Riot Heavy"),
    BUGGY("Recon Buggy"),
    APC("Armored APC"),
    TANK("Battle Tank"),
    STEALTH("Spec-Ops Stealth"),
    CHOPPER("Attack Chopper"),
    MEDIC("Repair Convoy"),
    BOSS_GOLIATH("Goliath Landship"),
    BOSS_VALKYRIE("Valkyrie Gunship"),
    BOSS_JUGGERNAUT("Siege Juggernaut")
}

enum class BiomeTheme(
    val label: String,
    val bgR: Float, val bgG: Float, val bgB: Float,
    val detailR: Float, val detailG: Float, val detailB: Float,
    val roadR: Float, val roadG: Float, val roadB: Float,
    val borderR: Float, val borderG: Float, val borderB: Float
) {
    DESERT(
        "Arid Canyon",
        0.74f, 0.56f, 0.36f,
        0.65f, 0.47f, 0.29f,
        0.52f, 0.41f, 0.30f,
        0.38f, 0.29f, 0.20f
    ),
    FOREST(
        "Pine Timberland",
        0.18f, 0.35f, 0.20f,
        0.13f, 0.28f, 0.15f,
        0.38f, 0.29f, 0.21f,
        0.25f, 0.18f, 0.12f
    ),
    ARCTIC(
        "Glacial Pass",
        0.74f, 0.84f, 0.91f,
        0.62f, 0.74f, 0.84f,
        0.38f, 0.45f, 0.54f,
        0.24f, 0.30f, 0.38f
    ),
    HARBOR(
        "Naval Docks",
        0.16f, 0.30f, 0.42f,
        0.24f, 0.29f, 0.34f,
        0.30f, 0.33f, 0.37f,
        0.48f, 0.52f, 0.56f
    ),
    MOUNTAIN(
        "Ridge Switchback",
        0.33f, 0.31f, 0.29f,
        0.26f, 0.24f, 0.22f,
        0.45f, 0.41f, 0.36f,
        0.22f, 0.20f, 0.18f
    ),
    URBAN(
        "Citadel Core",
        0.14f, 0.16f, 0.19f,
        0.19f, 0.22f, 0.26f,
        0.24f, 0.27f, 0.31f,
        0.10f, 0.12f, 0.15f
    )
}

enum class ObstacleKind(val spriteName: String, val label: String) {
    ROCK("obstacle_rock", "Boulder"),
    TREE("obstacle_tree", "Timber"),
    WRECK("obstacle_wreck", "Wreckage")
}
