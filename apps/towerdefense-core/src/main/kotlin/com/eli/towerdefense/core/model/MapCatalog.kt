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
    const val CAMPAIGN_COUNT = 18

    val CAMPAIGN_MAPS: List<MapDefinition>
        get() = MAPS.filter { !it.isSandbox }

    val SANDBOX_MAPS: List<MapDefinition>
        get() = MAPS.filter { it.isSandbox }

    fun previousCampaignMapIndex(mapIndex: Int): Int? {
        val list = CAMPAIGN_MAPS
        val pos = list.indexOfFirst { it.index == mapIndex }
        return if (pos > 0) list[pos - 1].index else null
    }

    fun nextCampaignMapIndex(mapIndex: Int): Int? {
        val list = CAMPAIGN_MAPS
        val pos = list.indexOfFirst { it.index == mapIndex }
        return if (pos >= 0 && pos < list.lastIndex) list[pos + 1].index else null
    }

    fun campaignOpNumber(mapIndex: Int): Int {
        val pos = CAMPAIGN_MAPS.indexOfFirst { it.index == mapIndex }
        return if (pos >= 0) pos + 1 else mapIndex + 1
    }

    private fun pad(id: Int, x: Float, y: Float, high: Boolean = false) =
        BuildPadSpec(id, x, y, isHighGround = high)

    private fun obs(id: Int, x: Float, y: Float, kind: ObstacleKind, cost: Int = 65, high: Boolean = false) =
        BuildPadSpec(id, x, y, isHighGround = high, obstacleKind = kind, clearCost = cost)

    private fun wg(id: EnemyId, count: Int, interval: Float, lane: Int = 0, delay: Float = 0f) =
        WaveGroup(id, count, interval, lane, delay)

    private fun standardCampaignWaves(totalWaves: Int, baseScale: Float, bossWave: EnemyId, midBoss: EnemyId? = null, dualLane: Boolean = false): List<WaveSpec> {
        val waves = mutableListOf<WaveSpec>()
        val effectiveBase = 1f + (baseScale - 1f) * 0.55f
        for (w in 1..totalWaves) {
            val scale = effectiveBase * (1f + (w - 1) * 0.08f)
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
                    groups += wg(EnemyId.CHOPPER, 3, 1.50f, 0)
                    groups += wg(EnemyId.RIOT, 6, 0.90f, laneB, 1.4f)
                    groups += wg(EnemyId.TANK, 1, 2.20f, 0, 3.2f)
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
                    groups += wg(EnemyId.CHOPPER, 5, 1.15f, 0)
                    groups += wg(EnemyId.STEALTH, 8, 0.70f, laneB, 1.5f)
                    groups += wg(EnemyId.BUGGY, 10, 0.50f, 0, 2.5f)
                }
                w == 9 -> {
                    groups += wg(EnemyId.RIOT, 12, 0.62f, 0)
                    groups += wg(EnemyId.TANK, 5, 1.45f, laneB, 1.2f)
                    groups += wg(EnemyId.MEDIC, 3, 1.80f, laneB, 2.0f)
                }
                w == 10 && midBoss != null -> {
                    groups += wg(midBoss, 1, 1.0f, 0)
                    groups += wg(EnemyId.APC, 3, 1.55f, laneB, 2.8f)
                    groups += wg(EnemyId.CHOPPER, 3, 1.35f, 0, 3.8f)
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
        ),

        // ================= THEATRE II: IRON FRONT (OP-07 .. OP-12) =================

        // 8: Canyon Switchback
        MapDefinition(
            index = 8,
            name = "Canyon Switchback",
            subtitle = "Tight mountain hairpins with commanding high-ground sniper ledges.",
            difficulty = 3,
            theme = BiomeTheme.MOUNTAIN,
            isSandbox = false,
            startingCash = 420,
            startingLives = 20,
            lanes = listOf(
                listOf(
                    Vec2f(70f, 840f), Vec2f(1380f, 840f), Vec2f(1380f, 600f),
                    Vec2f(240f, 600f), Vec2f(240f, 340f), Vec2f(1380f, 340f),
                    Vec2f(1380f, 160f), Vec2f(1580f, 160f)
                )
            ),
            pads = listOf(
                pad(1, 340f, 720f, high = true), pad(2, 680f, 720f), pad(3, 1020f, 720f, high = true),
                pad(4, 1240f, 720f), pad(5, 420f, 470f), pad(6, 760f, 470f, high = true),
                pad(7, 1100f, 470f), pad(8, 420f, 210f), pad(9, 760f, 210f),
                pad(10, 1100f, 210f, high = true),
                obs(11, 560f, 720f, ObstacleKind.ROCK, 65),
                obs(12, 920f, 470f, ObstacleKind.ROCK, 70)
            ),
            waves = standardCampaignWaves(15, 1.42f, EnemyId.BOSS_GOLIATH, midBoss = EnemyId.BOSS_VALKYRIE)
        ),

        // 9: Twin Bridges
        MapDefinition(
            index = 9,
            name = "Twin Bridges",
            subtitle = "Dual parallel harbor approaches merging right before HQ.",
            difficulty = 3,
            theme = BiomeTheme.HARBOR,
            isSandbox = false,
            startingCash = 460,
            startingLives = 20,
            lanes = listOf(
                listOf(Vec2f(70f, 770f), Vec2f(640f, 770f), Vec2f(820f, 520f), Vec2f(1580f, 520f)),
                listOf(Vec2f(70f, 260f), Vec2f(640f, 260f), Vec2f(820f, 520f), Vec2f(1580f, 520f))
            ),
            pads = listOf(
                pad(1, 240f, 640f), pad(2, 480f, 640f, high = true),
                pad(3, 240f, 390f), pad(4, 480f, 390f, high = true),
                pad(5, 440f, 520f, high = true), pad(6, 980f, 655f),
                pad(7, 980f, 385f), pad(8, 1220f, 655f, high = true),
                pad(9, 1220f, 385f, high = true), pad(10, 1400f, 655f),
                obs(11, 680f, 520f, ObstacleKind.WRECK, 75),
                obs(12, 1400f, 385f, ObstacleKind.WRECK, 80)
            ),
            waves = standardCampaignWaves(16, 1.48f, EnemyId.BOSS_VALKYRIE, midBoss = EnemyId.BOSS_GOLIATH, dualLane = true)
        ),

        // 10: Frostbite Pass
        MapDefinition(
            index = 10,
            name = "Frostbite Pass",
            subtitle = "Wide flanking alpine corridor; heavy armor & stealth patrols.",
            difficulty = 3,
            theme = BiomeTheme.MOUNTAIN,
            isSandbox = false,
            startingCash = 450,
            startingLives = 20,
            lanes = listOf(
                listOf(
                    Vec2f(70f, 500f), Vec2f(360f, 500f), Vec2f(360f, 840f),
                    Vec2f(980f, 840f), Vec2f(980f, 200f), Vec2f(1380f, 200f),
                    Vec2f(1380f, 520f), Vec2f(1580f, 520f)
                )
            ),
            pads = listOf(
                pad(1, 210f, 640f), pad(2, 210f, 360f), pad(3, 520f, 680f, high = true),
                pad(4, 780f, 680f), pad(5, 650f, 480f, high = true), pad(6, 820f, 310f),
                pad(7, 1160f, 360f), pad(8, 1160f, 620f, high = true),
                pad(9, 1160f, 750f), pad(10, 1490f, 360f),
                obs(11, 520f, 350f, ObstacleKind.ROCK, 70),
                obs(12, 1160f, 490f, ObstacleKind.TREE, 60)
            ),
            waves = standardCampaignWaves(16, 1.55f, EnemyId.BOSS_JUGGERNAUT, midBoss = EnemyId.BOSS_GOLIATH)
        ),

        // 11: Dockyard Siege
        MapDefinition(
            index = 11,
            name = "Dockyard Siege",
            subtitle = "Container maze choked with wrecks and relentless air raids.",
            difficulty = 4,
            theme = BiomeTheme.HARBOR,
            isSandbox = false,
            startingCash = 480,
            startingLives = 20,
            lanes = listOf(
                listOf(
                    Vec2f(70f, 820f), Vec2f(520f, 820f), Vec2f(520f, 240f),
                    Vec2f(1040f, 240f), Vec2f(1040f, 760f), Vec2f(1420f, 760f),
                    Vec2f(1420f, 420f), Vec2f(1580f, 420f)
                )
            ),
            pads = listOf(
                pad(1, 280f, 670f), pad(2, 380f, 480f, high = true),
                pad(3, 680f, 640f), pad(4, 680f, 400f, high = true),
                pad(5, 880f, 400f), pad(6, 880f, 640f),
                pad(7, 1220f, 600f, high = true), pad(8, 1220f, 360f),
                pad(9, 1510f, 620f),
                obs(10, 280f, 340f, ObstacleKind.WRECK, 80),
                obs(11, 780f, 520f, ObstacleKind.WRECK, 85),
                obs(12, 1220f, 480f, ObstacleKind.WRECK, 85)
            ),
            waves = standardCampaignWaves(17, 1.62f, EnemyId.BOSS_VALKYRIE, midBoss = EnemyId.BOSS_VALKYRIE)
        ),

        // 12: Scorched Convoy
        MapDefinition(
            index = 12,
            name = "Scorched Convoy",
            subtitle = "High-speed dual desert highway; buggies & stealth rush both flanks.",
            difficulty = 4,
            theme = BiomeTheme.DESERT,
            isSandbox = false,
            startingCash = 500,
            startingLives = 20,
            lanes = listOf(
                listOf(Vec2f(70f, 820f), Vec2f(1120f, 820f), Vec2f(1320f, 500f), Vec2f(1580f, 500f)),
                listOf(Vec2f(70f, 190f), Vec2f(1120f, 190f), Vec2f(1320f, 500f), Vec2f(1580f, 500f))
            ),
            pads = listOf(
                pad(1, 260f, 670f), pad(2, 580f, 670f, high = true), pad(3, 920f, 670f),
                pad(4, 260f, 340f), pad(5, 580f, 340f, high = true), pad(6, 920f, 340f),
                pad(7, 420f, 505f, high = true), pad(8, 760f, 505f, high = true),
                pad(9, 1100f, 505f), pad(10, 1400f, 640f), pad(11, 1400f, 360f),
                obs(12, 920f, 505f, ObstacleKind.ROCK, 75)
            ),
            waves = standardCampaignWaves(17, 1.68f, EnemyId.BOSS_GOLIATH, midBoss = EnemyId.BOSS_JUGGERNAUT, dualLane = true)
        ),

        // 13: Metro Crossroads
        MapDefinition(
            index = 13,
            name = "Metro Crossroads",
            subtitle = "Intersecting X-avenues in downtown sector; Theatre II finale.",
            difficulty = 4,
            theme = BiomeTheme.URBAN,
            isSandbox = false,
            startingCash = 540,
            startingLives = 20,
            lanes = listOf(
                listOf(Vec2f(70f, 820f), Vec2f(780f, 500f), Vec2f(1580f, 820f)),
                listOf(Vec2f(70f, 180f), Vec2f(780f, 500f), Vec2f(1580f, 180f))
            ),
            pads = listOf(
                pad(1, 240f, 500f, high = true), pad(2, 540f, 760f), pad(3, 540f, 240f),
                pad(4, 780f, 720f, high = true), pad(5, 780f, 280f, high = true),
                pad(6, 1020f, 760f), pad(7, 1020f, 240f),
                pad(8, 1340f, 500f, high = true), pad(9, 1400f, 660f), pad(10, 1400f, 340f),
                obs(11, 430f, 500f, ObstacleKind.WRECK, 85),
                obs(12, 1130f, 500f, ObstacleKind.WRECK, 85)
            ),
            waves = standardCampaignWaves(18, 1.74f, EnemyId.BOSS_JUGGERNAUT, midBoss = EnemyId.BOSS_VALKYRIE, dualLane = true)
        ),

        // ================= THEATRE III: OMEGA COMMAND (OP-13 .. OP-18) =================

        // 14: Labyrinth Core
        MapDefinition(
            index = 14,
            name = "Labyrinth Core",
            subtitle = "Fortified bunker corridors with dense overlapping kill-zones.",
            difficulty = 4,
            theme = BiomeTheme.URBAN,
            isSandbox = false,
            startingCash = 560,
            startingLives = 20,
            lanes = listOf(
                listOf(
                    Vec2f(70f, 860f), Vec2f(1420f, 860f), Vec2f(1420f, 500f),
                    Vec2f(260f, 500f), Vec2f(260f, 180f), Vec2f(1580f, 180f)
                )
            ),
            pads = listOf(
                pad(1, 320f, 700f), pad(2, 620f, 700f, high = true), pad(3, 920f, 700f),
                pad(4, 1220f, 700f, high = true), pad(5, 480f, 340f),
                pad(6, 780f, 340f, high = true), pad(7, 1080f, 340f),
                pad(8, 1340f, 340f, high = true),
                obs(9, 470f, 700f, ObstacleKind.WRECK, 90),
                obs(10, 1070f, 700f, ObstacleKind.WRECK, 90),
                obs(11, 630f, 340f, ObstacleKind.WRECK, 90),
                pad(12, 160f, 680f)
            ),
            waves = standardCampaignWaves(18, 1.82f, EnemyId.BOSS_GOLIATH, midBoss = EnemyId.BOSS_JUGGERNAUT)
        ),

        // 15: Glacier Gauntlet
        MapDefinition(
            index = 15,
            name = "Glacier Gauntlet",
            subtitle = "Dual glacial canyons converged under Valkyrie air supremacy.",
            difficulty = 4,
            theme = BiomeTheme.MOUNTAIN,
            isSandbox = false,
            startingCash = 580,
            startingLives = 20,
            lanes = listOf(
                listOf(Vec2f(70f, 830f), Vec2f(520f, 830f), Vec2f(520f, 510f), Vec2f(1140f, 510f), Vec2f(1580f, 510f)),
                listOf(Vec2f(70f, 190f), Vec2f(520f, 190f), Vec2f(520f, 510f), Vec2f(1140f, 510f), Vec2f(1580f, 510f))
            ),
            pads = listOf(
                pad(1, 260f, 680f), pad(2, 260f, 340f),
                pad(3, 380f, 510f, high = true), pad(4, 700f, 660f, high = true),
                pad(5, 700f, 360f, high = true), pad(6, 940f, 660f),
                pad(7, 940f, 360f), pad(8, 1220f, 660f),
                pad(9, 1220f, 360f), pad(10, 1420f, 660f, high = true),
                obs(11, 820f, 660f, ObstacleKind.ROCK, 85),
                obs(12, 820f, 360f, ObstacleKind.ROCK, 85)
            ),
            waves = standardCampaignWaves(19, 1.90f, EnemyId.BOSS_VALKYRIE, midBoss = EnemyId.BOSS_VALKYRIE, dualLane = true)
        ),

        // 16: Oil Rig Alpha
        MapDefinition(
            index = 16,
            name = "Oil Rig Alpha",
            subtitle = "Compact offshore deck: scarce pads demand maximum Tier-4 synergy.",
            difficulty = 5,
            theme = BiomeTheme.HARBOR,
            isSandbox = false,
            startingCash = 620,
            startingLives = 18,
            lanes = listOf(
                listOf(
                    Vec2f(70f, 700f), Vec2f(420f, 700f), Vec2f(420f, 300f),
                    Vec2f(960f, 300f), Vec2f(960f, 700f), Vec2f(1420f, 700f),
                    Vec2f(1420f, 440f), Vec2f(1580f, 440f)
                )
            ),
            pads = listOf(
                pad(1, 240f, 520f, high = true), pad(2, 680f, 500f, high = true),
                pad(3, 680f, 720f), pad(4, 1180f, 500f, high = true),
                pad(5, 1180f, 280f), pad(6, 1420f, 280f),
                pad(7, 240f, 200f), pad(8, 420f, 140f),
                pad(9, 960f, 860f), pad(10, 1420f, 860f),
                obs(11, 240f, 840f, ObstacleKind.WRECK, 95),
                obs(12, 680f, 160f, ObstacleKind.WRECK, 95)
            ),
            waves = standardCampaignWaves(20, 1.98f, EnemyId.BOSS_JUGGERNAUT, midBoss = EnemyId.BOSS_GOLIATH)
        ),

        // 17: Reactor Perimeter
        MapDefinition(
            index = 17,
            name = "Reactor Perimeter",
            subtitle = "Twin-loop defense around the cooling core with medic-shielded waves.",
            difficulty = 5,
            theme = BiomeTheme.URBAN,
            isSandbox = false,
            startingCash = 640,
            startingLives = 20,
            lanes = listOf(
                listOf(
                    Vec2f(70f, 520f), Vec2f(380f, 520f), Vec2f(540f, 820f),
                    Vec2f(1060f, 820f), Vec2f(1220f, 520f), Vec2f(1580f, 520f)
                ),
                listOf(
                    Vec2f(70f, 520f), Vec2f(380f, 520f), Vec2f(540f, 220f),
                    Vec2f(1060f, 220f), Vec2f(1220f, 520f), Vec2f(1580f, 520f)
                )
            ),
            pads = listOf(
                pad(1, 220f, 670f), pad(2, 220f, 370f),
                pad(3, 660f, 520f, high = true), pad(4, 800f, 660f, high = true),
                pad(5, 800f, 380f, high = true), pad(6, 940f, 520f, high = true),
                pad(7, 1380f, 670f), pad(8, 1380f, 370f),
                obs(9, 800f, 520f, ObstacleKind.WRECK, 100, high = true),
                obs(10, 1260f, 700f, ObstacleKind.WRECK, 90),
                obs(11, 1260f, 340f, ObstacleKind.WRECK, 90),
                pad(12, 800f, 100f)
            ),
            waves = standardCampaignWaves(21, 2.05f, EnemyId.BOSS_JUGGERNAUT, midBoss = EnemyId.BOSS_VALKYRIE, dualLane = true)
        ),

        // 18: Citadel Spire
        MapDefinition(
            index = 18,
            name = "Citadel Spire",
            subtitle = "Long desert fortress ascent culminating in a double boss assault.",
            difficulty = 5,
            theme = BiomeTheme.DESERT,
            isSandbox = false,
            startingCash = 680,
            startingLives = 20,
            lanes = listOf(
                listOf(
                    Vec2f(70f, 850f), Vec2f(1420f, 850f), Vec2f(1420f, 610f),
                    Vec2f(220f, 610f), Vec2f(220f, 370f), Vec2f(1420f, 370f),
                    Vec2f(1420f, 160f), Vec2f(1580f, 160f)
                )
            ),
            pads = listOf(
                pad(1, 340f, 730f), pad(2, 680f, 730f, high = true), pad(3, 1020f, 730f),
                pad(4, 420f, 490f, high = true), pad(5, 760f, 490f), pad(6, 1100f, 490f, high = true),
                pad(7, 420f, 250f), pad(8, 760f, 250f, high = true), pad(9, 1100f, 250f),
                obs(10, 520f, 730f, ObstacleKind.ROCK, 90),
                obs(11, 920f, 490f, ObstacleKind.ROCK, 90),
                obs(12, 920f, 250f, ObstacleKind.ROCK, 90)
            ),
            waves = standardCampaignWaves(22, 2.15f, EnemyId.BOSS_JUGGERNAUT, midBoss = EnemyId.BOSS_GOLIATH)
        ),

        // 19: Operation Endgame
        MapDefinition(
            index = 19,
            name = "Operation Endgame",
            subtitle = "24-wave Omega Command finale: dual highways, all bosses, zero mercy.",
            difficulty = 5,
            theme = BiomeTheme.URBAN,
            isSandbox = false,
            startingCash = 750,
            startingLives = 25,
            lanes = listOf(
                listOf(Vec2f(70f, 840f), Vec2f(540f, 840f), Vec2f(540f, 600f), Vec2f(1060f, 600f), Vec2f(1060f, 500f), Vec2f(1580f, 500f)),
                listOf(Vec2f(70f, 180f), Vec2f(540f, 180f), Vec2f(540f, 410f), Vec2f(1060f, 410f), Vec2f(1060f, 500f), Vec2f(1580f, 500f))
            ),
            pads = listOf(
                pad(1, 240f, 680f), pad(2, 400f, 680f, high = true),
                pad(3, 240f, 340f), pad(4, 400f, 340f, high = true),
                pad(5, 400f, 500f, high = true), pad(6, 700f, 740f),
                pad(7, 900f, 740f, high = true), pad(8, 700f, 270f),
                pad(9, 900f, 270f, high = true), pad(10, 800f, 500f, high = true),
                pad(11, 1180f, 650f, high = true), pad(12, 1180f, 350f, high = true),
                pad(13, 1460f, 650f), pad(14, 1460f, 350f),
                obs(15, 680f, 500f, ObstacleKind.WRECK, 100),
                obs(16, 1320f, 650f, ObstacleKind.WRECK, 100),
                obs(17, 1320f, 350f, ObstacleKind.WRECK, 100)
            ),
            waves = standardCampaignWaves(24, 2.25f, EnemyId.BOSS_JUGGERNAUT, midBoss = EnemyId.BOSS_VALKYRIE, dualLane = true)
        )
    )
}
