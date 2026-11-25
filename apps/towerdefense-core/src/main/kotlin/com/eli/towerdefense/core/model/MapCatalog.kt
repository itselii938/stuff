package com.eli.towerdefense.core.model

data class BuildPadSpec(
    val id: Int,
    val x: Float,
    val y: Float,
    val isHighGround: Boolean = false,
    val obstacleKind: ObstacleKind? = null,
    val clearCost: Int = 0
)

data class WaveGroup(
    val enemyId: EnemyId,
    val count: Int,
    val spawnIntervalSec: Float,
    val laneIndex: Int = 0,
    val startDelaySec: Float = 0f
)

data class WaveSpec(
    val waveNumber: Int,
    val groups: List<WaveGroup>,
    val hpMultiplier: Float = 1.0f,
    val bannerText: String? = null
)

data class MapDefinition(
    val index: Int,
    val name: String,
    val subtitle: String,
    val difficulty: Int, // 1..4 for campaign, 0 for sandbox
    val theme: BiomeTheme,
    val isSandbox: Boolean,
    val startingCash: Int,
    val startingLives: Int,
    val lanes: List<List<Vec2f>>,
    val pads: List<BuildPadSpec>,
    val waves: List<WaveSpec>
)

object MapCatalog {
    const val CAMPAIGN_COUNT = 6

    private fun pad(id: Int, x: Float, y: Float, high: Boolean = false) =
        BuildPadSpec(id, x, y, isHighGround = high)

    private fun obs(id: Int, x: Float, y: Float, kind: ObstacleKind, cost: Int = 65, high: Boolean = false) =
        BuildPadSpec(id, x, y, isHighGround = high, obstacleKind = kind, clearCost = cost)

    private fun wg(id: EnemyId, count: Int, interval: Float, lane: Int = 0, delay: Float = 0f) =
        WaveGroup(id, count, interval, lane, delay)

    private fun standardCampaignWaves(totalWaves: Int, baseScale: Float, bossWave: EnemyId, midBoss: EnemyId? = null, dualLane: Boolean = false): List<WaveSpec> {
        val waves = mutableListOf<WaveSpec>()
        for (w in 1..totalWaves) {
            val scale = baseScale * (1f + (w - 1) * 0.14f)
            val laneB = if (dualLane) 1 else 0
            val groups = mutableListOf<WaveGroup>()
            when {
                w == 1 -> {
                    groups += wg(EnemyId.INFANTRY, 12, 0.72f, 0)
                }
                w == 2 -> {
                    groups += wg(EnemyId.INFANTRY, 14, 0.62f, 0)
                    groups += wg(EnemyId.BUGGY, 4, 0.90f, laneB, 2.5f)
                }
                w == 3 -> {
                    groups += wg(EnemyId.RIOT, 6, 0.95f, 0)
                    groups += wg(EnemyId.INFANTRY, 14, 0.55f, laneB, 1.5f)
                }
                w == 4 -> {
                    groups += wg(EnemyId.BUGGY, 10, 0.60f, 0)
                    groups += wg(EnemyId.APC, 2, 1.80f, laneB, 2.2f)
                }
                w == 5 -> {
                    groups += wg(EnemyId.CHOPPER, 4, 1.35f, 0)
                    groups += wg(EnemyId.RIOT, 8, 0.85f, laneB, 1.2f)
                    groups += wg(EnemyId.TANK, 2, 2.20f, 0, 3.0f)
                }
                w == 6 -> {
                    groups += wg(EnemyId.STEALTH, 8, 0.75f, 0)
                    groups += wg(EnemyId.APC, 3, 1.50f, laneB, 1.5f)
                }
                w == 7 -> {
                    groups += wg(EnemyId.TANK, 4, 1.65f, 0)
                    groups += wg(EnemyId.MEDIC, 2, 2.10f, 0, 1.0f)
                    groups += wg(EnemyId.INFANTRY, 16, 0.45f, laneB, 1.0f)
                }
                w == 8 -> {
                    groups += wg(EnemyId.CHOPPER, 7, 1.05f, 0)
                    groups += wg(EnemyId.STEALTH, 10, 0.65f, laneB, 1.5f)
                    groups += wg(EnemyId.BUGGY, 12, 0.45f, 0, 2.5f)
                }
                w == 9 -> {
                    groups += wg(EnemyId.RIOT, 12, 0.62f, 0)
                    groups += wg(EnemyId.TANK, 5, 1.45f, laneB, 1.2f)
                    groups += wg(EnemyId.MEDIC, 3, 1.80f, laneB, 2.0f)
                }
                w == 10 && midBoss != null -> {
                    groups += wg(midBoss, 1, 1.0f, 0)
                    groups += wg(EnemyId.APC, 4, 1.40f, laneB, 2.5f)
                    groups += wg(EnemyId.CHOPPER, 5, 1.20f, 0, 3.5f)
                }
                w < totalWaves -> {
                    groups += wg(EnemyId.TANK, 4 + w / 2, 1.25f, 0)
                    groups += wg(EnemyId.APC, 3 + w / 3, 1.40f, laneB, 1.0f)
                    groups += wg(EnemyId.STEALTH, 8 + w / 2, 0.55f, 0, 2.0f)
                    groups += wg(EnemyId.CHOPPER, 5 + w / 3, 0.95f, laneB, 2.5f)
                    groups += wg(EnemyId.MEDIC, 2 + w / 5, 1.80f, 0, 2.2f)
                }
                else -> {
                    groups += wg(EnemyId.RIOT, 10, 0.55f, 0)
                    groups += wg(EnemyId.TANK, 5, 1.25f, laneB, 1.5f)
                    groups += wg(EnemyId.MEDIC, 3, 1.60f, laneB, 2.0f)
                    groups += wg(bossWave, 1, 1.0f, 0, 4.0f)
                    groups += wg(EnemyId.CHOPPER, 6, 1.00f, 0, 5.5f)
                }
            }
            val banner = when {
                w == totalWaves -> "FINAL BOSS: ${bossWave.displayName.uppercase()}"
                w == 10 && midBoss != null -> "BOSS ALERT: ${midBoss.displayName.uppercase()}"
                w == 5 -> "AIR THREAT DETECTED"
                w == 6 -> "STEALTH OPERATIVES INBOUND"
                else -> null
            }
            waves += WaveSpec(w, groups, hpMultiplier = scale, bannerText = banner)
        }
        return waves
    }

    val MAPS: List<MapDefinition> = listOf(
        // 0: Desert Canyon
        MapDefinition(
            index = 0,
            name = "Desert Canyon",
            subtitle = "Sweeping canyon bends & arid plateaus. Ideal for initial deployment.",
            difficulty = 1,
            theme = BiomeTheme.DESERT,
            isSandbox = false,
            startingCash = 360,
            startingLives = 20,
            lanes = listOf(
                listOf(
                    Vec2f(70f, 770f), Vec2f(640f, 770f), Vec2f(640f, 300f),
                    Vec2f(1140f, 300f), Vec2f(1140f, 720f), Vec2f(1580f, 720f)
                )
            ),
            pads = listOf(
                pad(1, 210f, 640f), pad(2, 420f, 640f), pad(3, 420f, 890f),
                pad(4, 770f, 650f, high = true), pad(5, 770f, 430f),
                pad(6, 510f, 430f), pad(7, 510f, 200f),
                pad(8, 890f, 175f), pad(9, 1010f, 430f, high = true),
                pad(10, 1010f, 660f), pad(11, 1270f, 560f),
                pad(12, 1270f, 845f), pad(13, 1460f, 585f),
                obs(14, 770f, 845f, ObstacleKind.ROCK, 60),
                obs(15, 1270f, 340f, ObstacleKind.WRECK, 75),
                obs(16, 1010f, 845f, ObstacleKind.ROCK, 60, high = true)
            ),
            waves = standardCampaignWaves(10, 1.0f, EnemyId.BOSS_GOLIATH)
        ),

        // 1: Pine Ambush
        MapDefinition(
            index = 1,
            name = "Pine Ambush",
            subtitle = "Winding timberland choke loop with clearable pine cover.",
            difficulty = 2,
            theme = BiomeTheme.FOREST,
            isSandbox = false,
            startingCash = 380,
            startingLives = 20,
            lanes = listOf(
                listOf(
                    Vec2f(70f, 260f), Vec2f(480f, 260f), Vec2f(480f, 790f),
                    Vec2f(1030f, 790f), Vec2f(1030f, 230f), Vec2f(1580f, 230f)
                )
            ),
            pads = listOf(
                pad(1, 220f, 390f), pad(2, 345f, 390f), pad(3, 345f, 620f),
                pad(4, 610f, 650f, high = true), pad(5, 610f, 420f),
                pad(6, 760f, 650f), pad(7, 900f, 650f, high = true),
                pad(8, 900f, 420f), pad(9, 760f, 310f),
                pad(10, 1165f, 660f), pad(11, 1165f, 380f),
                pad(12, 1380f, 365f), pad(13, 1380f, 110f),
                obs(14, 345f, 140f, ObstacleKind.TREE, 55),
                obs(15, 610f, 180f, ObstacleKind.TREE, 60),
                obs(16, 760f, 485f, ObstacleKind.TREE, 70, high = true),
                obs(17, 1165f, 110f, ObstacleKind.WRECK, 75)
            ),
            waves = standardCampaignWaves(12, 1.12f, EnemyId.BOSS_VALKYRIE)
        ),

        // 2: Arctic Pass
        MapDefinition(
            index = 2,
            name = "Arctic Pass",
            subtitle = "Dual glacial approaches converging on one fortified bridge.",
            difficulty = 3,
            theme = BiomeTheme.ARCTIC,
            isSandbox = false,
            startingCash = 420,
            startingLives = 20,
            lanes = listOf(
                listOf(Vec2f(70f, 810f), Vec2f(640f, 810f), Vec2f(640f, 515f), Vec2f(1140f, 515f), Vec2f(1140f, 760f), Vec2f(1580f, 760f)),
                listOf(Vec2f(70f, 200f), Vec2f(640f, 200f), Vec2f(640f, 515f), Vec2f(1140f, 515f), Vec2f(1140f, 760f), Vec2f(1580f, 760f))
            ),
            pads = listOf(
                pad(1, 240f, 675f), pad(2, 460f, 675f),
                pad(3, 240f, 335f), pad(4, 460f, 335f),
                pad(5, 505f, 515f, high = true),
                pad(6, 780f, 650f, high = true), pad(7, 780f, 380f, high = true),
                pad(8, 1005f, 650f), pad(9, 1005f, 380f),
                pad(10, 1275f, 620f), pad(11, 1450f, 620f),
                pad(12, 1275f, 885f),
                obs(13, 895f, 650f, ObstacleKind.ROCK, 65),
                obs(14, 895f, 380f, ObstacleKind.WRECK, 75),
                obs(15, 780f, 860f, ObstacleKind.ROCK, 60),
                obs(16, 780f, 170f, ObstacleKind.ROCK, 60)
            ),
            waves = standardCampaignWaves(12, 1.24f, EnemyId.BOSS_JUGGERNAUT, dualLane = true)
        ),

        // 3: Harbor Docks
        MapDefinition(
            index = 3,
            name = "Harbor Docks",
            subtitle = "Long pier chokepoint exposed to armored columns & gunships.",
            difficulty = 3,
            theme = BiomeTheme.HARBOR,
            isSandbox = false,
            startingCash = 440,
            startingLives = 20,
            lanes = listOf(
                listOf(
                    Vec2f(70f, 500f), Vec2f(420f, 500f), Vec2f(420f, 840f),
                    Vec2f(950f, 840f), Vec2f(950f, 180f), Vec2f(1340f, 180f),
                    Vec2f(1340f, 620f), Vec2f(1580f, 620f)
                )
            ),
            pads = listOf(
                pad(1, 220f, 635f), pad(2, 220f, 365f),
                pad(3, 560f, 705f, high = true), pad(4, 560f, 445f),
                pad(5, 815f, 705f), pad(6, 815f, 445f, high = true),
                pad(7, 815f, 225f), pad(8, 1085f, 680f),
                pad(9, 1085f, 460f), pad(10, 1145f, 310f, high = true),
                pad(11, 1480f, 485f), pad(12, 1480f, 765f),
                obs(13, 685f, 575f, ObstacleKind.WRECK, 80, high = true),
                obs(14, 1205f, 460f, ObstacleKind.WRECK, 75),
                obs(15, 560f, 220f, ObstacleKind.ROCK, 65)
            ),
            waves = standardCampaignWaves(14, 1.32f, EnemyId.BOSS_VALKYRIE, midBoss = EnemyId.BOSS_GOLIATH)
        ),

        // 4: Mountain Switchback
        MapDefinition(
            index = 4,
            name = "Mountain Switchback",
            subtitle = "Tight alpine hairpins built for splash artillery & road mines.",
            difficulty = 4,
            theme = BiomeTheme.MOUNTAIN,
            isSandbox = false,
            startingCash = 460,
            startingLives = 20,
            lanes = listOf(
                listOf(
                    Vec2f(70f, 845f), Vec2f(1420f, 845f), Vec2f(1420f, 520f),
                    Vec2f(280f, 520f), Vec2f(280f, 195f), Vec2f(1580f, 195f)
                )
            ),
            pads = listOf(
                pad(1, 260f, 685f), pad(2, 530f, 685f, high = true),
                pad(3, 800f, 685f), pad(4, 1070f, 685f, high = true),
                pad(5, 1270f, 685f),
                pad(6, 440f, 355f), pad(7, 710f, 355f, high = true),
                pad(8, 980f, 355f), pad(9, 1250f, 355f),
                pad(10, 1550f, 680f), pad(11, 1550f, 380f),
                obs(12, 140f, 355f, ObstacleKind.ROCK, 70),
                obs(13, 665f, 685f, ObstacleKind.ROCK, 70),
                obs(14, 845f, 355f, ObstacleKind.ROCK, 75, high = true),
                obs(15, 1115f, 355f, ObstacleKind.WRECK, 80)
            ),
            waves = standardCampaignWaves(15, 1.42f, EnemyId.BOSS_JUGGERNAUT, midBoss = EnemyId.BOSS_GOLIATH)
        ),

        // 5: Blackout Citadel
        MapDefinition(
            index = 5,
            name = "Blackout Citadel",
            subtitle = "Final dual-lane stronghold. Every counter system will be tested.",
            difficulty = 4,
            theme = BiomeTheme.URBAN,
            isSandbox = false,
            startingCash = 520,
            startingLives = 20,
            lanes = listOf(
                listOf(Vec2f(70f, 795f), Vec2f(540f, 795f), Vec2f(540f, 580f), Vec2f(1020f, 580f), Vec2f(1020f, 495f), Vec2f(1580f, 495f)),
                listOf(Vec2f(70f, 200f), Vec2f(540f, 200f), Vec2f(540f, 410f), Vec2f(1020f, 410f), Vec2f(1020f, 495f), Vec2f(1580f, 495f))
            ),
            pads = listOf(
                pad(1, 220f, 660f), pad(2, 410f, 660f),
                pad(3, 220f, 335f), pad(4, 410f, 335f),
                pad(5, 410f, 495f, high = true),
                pad(6, 680f, 715f), pad(7, 890f, 715f, high = true),
                pad(8, 680f, 275f), pad(9, 890f, 275f, high = true),
                pad(10, 785f, 495f, high = true),
                pad(11, 1165f, 635f), pad(12, 1165f, 355f),
                pad(13, 1385f, 635f), pad(14, 1385f, 355f),
                obs(15, 680f, 495f, ObstacleKind.WRECK, 85),
                obs(16, 1275f, 635f, ObstacleKind.WRECK, 85),
                obs(17, 1275f, 355f, ObstacleKind.WRECK, 85)
            ),
            waves = standardCampaignWaves(16, 1.55f, EnemyId.BOSS_JUGGERNAUT, midBoss = EnemyId.BOSS_VALKYRIE, dualLane = true)
        ),

        // 6: General's Sandbox 1
        MapDefinition(
            index = 6,
            name = "General's Sandbox",
            subtitle = "Proving Grounds: custom waves, any unit or boss, unlimited funding.",
            difficulty = 0,
            theme = BiomeTheme.URBAN,
            isSandbox = true,
            startingCash = 999_999,
            startingLives = 99,
            lanes = listOf(
                listOf(
                    Vec2f(70f, 795f), Vec2f(420f, 795f), Vec2f(420f, 240f),
                    Vec2f(820f, 240f), Vec2f(820f, 795f), Vec2f(1220f, 795f),
                    Vec2f(1220f, 340f), Vec2f(1580f, 340f)
                )
            ),
            pads = listOf(
                pad(1, 240f, 660f), pad(2, 240f, 430f), pad(3, 240f, 220f),
                pad(4, 560f, 660f, high = true), pad(5, 560f, 420f), pad(6, 680f, 420f),
                pad(7, 680f, 660f, high = true), pad(8, 960f, 660f),
                pad(9, 960f, 420f, high = true), pad(10, 1080f, 420f),
                pad(11, 1080f, 660f), pad(12, 1380f, 660f),
                pad(13, 1380f, 485f, high = true), pad(14, 1380f, 195f),
                pad(15, 1020f, 175f), pad(16, 620f, 110f)
            ),
            waves = emptyList()
        ),

        // 7: General's Sandbox 2
        MapDefinition(
            index = 7,
            name = "Sandbox: Spiral Grid",
            subtitle = "Maximum road length for extreme tower synergy & DPS testing.",
            difficulty = 0,
            theme = BiomeTheme.MOUNTAIN,
            isSandbox = true,
            startingCash = 999_999,
            startingLives = 99,
            lanes = listOf(
                listOf(
                    Vec2f(70f, 860f), Vec2f(1480f, 860f), Vec2f(1480f, 150f),
                    Vec2f(220f, 150f), Vec2f(220f, 635f), Vec2f(1220f, 635f),
                    Vec2f(1220f, 390f), Vec2f(520f, 390f)
                )
            ),
            pads = listOf(
                pad(1, 360f, 745f), pad(2, 620f, 745f, high = true), pad(3, 880f, 745f),
                pad(4, 1140f, 745f, high = true), pad(5, 1350f, 745f),
                pad(6, 1350f, 500f), pad(7, 1350f, 275f, high = true),
                pad(8, 1080f, 275f), pad(9, 820f, 275f, high = true), pad(10, 560f, 275f),
                pad(11, 355f, 275f), pad(12, 355f, 510f, high = true),
                pad(13, 620f, 510f), pad(14, 880f, 510f, high = true), pad(15, 1080f, 510f)
            ),
            waves = emptyList()
        )
    )
}
