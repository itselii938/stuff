package com.blooket.td2.data

/**
 * Blooket Tower Defense 2 ground-truth game constants extracted from the engine.
 */
object BlooketConstants {
    const val GRID_COLS = 10
    const val GRID_ROWS = 11
    const val TILE_SIZE = 85.0f

    // 0: Buildable Grass, 1: Path, 2: Obstacle (rock/tree)
    val MAP_GRID: Array<IntArray> = arrayOf(
        intArrayOf(0, 0, 0, 0, 0, 0, 0, 2, 0, 0),  // Row 0
        intArrayOf(2, 0, 1, 1, 1, 0, 0, 0, 0, 0),  // Row 1
        intArrayOf(0, 0, 1, 0, 1, 0, 1, 1, 1, 1),  // Row 2
        intArrayOf(0, 0, 1, 0, 1, 0, 1, 0, 0, 0),  // Row 3
        intArrayOf(0, 0, 1, 0, 1, 0, 1, 0, 0, 2),  // Row 4
        intArrayOf(1, 1, 1, 0, 1, 0, 1, 0, 0, 0),  // Row 5 (Start: row 5, col -1)
        intArrayOf(0, 0, 0, 0, 1, 0, 1, 1, 1, 0),  // Row 6
        intArrayOf(2, 1, 1, 1, 1, 0, 0, 0, 1, 2),  // Row 7
        intArrayOf(0, 1, 0, 0, 0, 0, 0, 0, 1, 0),  // Row 8
        intArrayOf(0, 1, 1, 1, 1, 1, 1, 1, 1, 0),  // Row 9
        intArrayOf(2, 0, 0, 0, 0, 0, 0, 0, 0, 0)   // Row 10
    )

    // The 65 buildable tiles in Sunny Meadow (row, col)
    val BUILDABLE_TILES: List<Pair<Int, Int>> by lazy {
        val list = mutableListOf<Pair<Int, Int>>()
        for (r in 0 until GRID_ROWS) {
            for (c in 0 until GRID_COLS) {
                if (MAP_GRID[r][c] == 0) {
                    list.add(Pair(r, c))
                }
            }
        }
        list
    }

    // 12 choices evaluated by neural agent
    val ALL_BLOOK_CHOICES = listOf(
        "Toucan",     // 0: Economy
        "Dragon",     // 1: Infinite Pierce DPS
        "Unicorn",    // 2: High Splash DPS
        "Mega Bot",   // 3: Heavy multi-projectile beam
        "Alien",      // 4: Rapid fire DPS
        "Owl",        // 5: Sniper (Boss killer)
        "Penguin",    // 6: Slow CC
        "King",       // 7: Attack speed aura (+15%)
        "Queen",      // 8: Range aura (+17.5%) & discount
        "Chick",      // 9: Cheap starter
        "Peacock",    // 10: Knockback CC
        "Wizard"      // 11: Pushback CC
    )

    const val TARGET_FIRST = 0
    const val TARGET_LAST = 1
    const val TARGET_STRONGEST = 2
    const val TARGET_WEAKEST = 3
    const val TARGET_CLOSEST = 4

    val TARGET_MODE_NAMES = arrayOf("First", "Last", "Strongest", "Weakest", "Closest")

    val BLOOK_SHOP_INDICES = mapOf(
        "Chick" to 0, "Squirrel" to 1, "Gorilla" to 2, "Dragon" to 3, "Pig" to 4,
        "Penguin" to 5, "Owl" to 6, "Peacock" to 7, "Bird Nest" to 8, "Goldfish" to 9,
        "Moose" to 10, "Wizard" to 11, "Unicorn" to 12, "Mega Bot" to 13,
        "Alien" to 14, "King" to 15, "Queen" to 16, "Toucan" to 17
    )

    data class UpgradeTier(
        val cost: Int,
        val dmg: Int,
        val fireRate: Int, // ms cooldown
        val range: Float,  // tile radius
        val targets: Int = 1,
        val slowRate: Float = 0f
    )

    data class BlookDefinition(
        val name: String,
        val baseCost: Int,
        val type: String,
        val ghostDetect: Boolean,
        val tiers: List<UpgradeTier>
    )

    val BLOOKS: Map<String, BlookDefinition> = mapOf(
        "Chick" to BlookDefinition(
            name = "Chick", baseCost = 30, type = "basic", ghostDetect = true,
            tiers = listOf(
                UpgradeTier(0, 1, 800, 2.5f, 3),
                UpgradeTier(20, 2, 800, 2.5f, 3),
                UpgradeTier(30, 3, 600, 2.5f, 3),
                UpgradeTier(50, 4, 500, 2.5f, 4),
                UpgradeTier(100, 6, 400, 2.5f, 5)
            )
        ),
        "Dragon" to BlookDefinition(
            name = "Dragon", baseCost = 50, type = "pierce", ghostDetect = false,
            tiers = listOf(
                UpgradeTier(0, 3, 2700, 2.0f, 999),
                UpgradeTier(30, 5, 2300, 2.0f, 999),
                UpgradeTier(50, 10, 2300, 2.0f, 999),
                UpgradeTier(70, 13, 1600, 2.0f, 999),
                UpgradeTier(120, 22, 1300, 2.0f, 999)
            )
        ),
        "Penguin" to BlookDefinition(
            name = "Penguin", baseCost = 50, type = "slow", ghostDetect = true,
            tiers = listOf(
                UpgradeTier(0, 0, 1000, 1.5f, slowRate = 0.20f),
                UpgradeTier(30, 0, 1000, 1.5f, slowRate = 0.25f),
                UpgradeTier(50, 0, 1000, 1.5f, slowRate = 0.30f),
                UpgradeTier(70, 0, 1000, 1.5f, slowRate = 0.35f),
                UpgradeTier(120, 0, 1000, 1.5f, slowRate = 0.40f)
            )
        ),
        "Owl" to BlookDefinition(
            name = "Owl", baseCost = 50, type = "sniper", ghostDetect = true,
            tiers = listOf(
                UpgradeTier(0, 10, 2700, 6.0f, 1),
                UpgradeTier(30, 20, 2700, 6.0f, 1),
                UpgradeTier(50, 35, 2500, 6.0f, 1),
                UpgradeTier(70, 65, 2300, 6.0f, 1),
                UpgradeTier(120, 120, 2000, 6.0f, 1)
            )
        ),
        "Peacock" to BlookDefinition(
            name = "Peacock", baseCost = 50, type = "crowd_control", ghostDetect = true,
            tiers = listOf(
                UpgradeTier(0, 1, 1000, 3.0f, 5),
                UpgradeTier(30, 2, 1000, 3.0f, 5),
                UpgradeTier(50, 3, 1000, 3.0f, 7),
                UpgradeTier(70, 5, 900, 3.0f, 7),
                UpgradeTier(120, 6, 800, 3.0f, 10)
            )
        ),
        "Wizard" to BlookDefinition(
            name = "Wizard", baseCost = 70, type = "pushback", ghostDetect = false,
            tiers = listOf(
                UpgradeTier(0, 6, 5700, 2.5f, 5),
                UpgradeTier(50, 8, 5000, 2.5f, 7),
                UpgradeTier(70, 16, 5000, 2.5f, 7),
                UpgradeTier(90, 16, 4000, 2.5f, 10),
                UpgradeTier(140, 30, 4000, 2.5f, 10)
            )
        ),
        "Unicorn" to BlookDefinition(
            name = "Unicorn", baseCost = 70, type = "explosive", ghostDetect = false,
            tiers = listOf(
                UpgradeTier(0, 7, 5000, 5.0f, 999),
                UpgradeTier(50, 10, 3500, 5.0f, 999),
                UpgradeTier(70, 15, 2500, 5.0f, 999),
                UpgradeTier(90, 20, 2000, 5.0f, 999),
                UpgradeTier(140, 40, 2000, 5.0f, 999)
            )
        ),
        "Mega Bot" to BlookDefinition(
            name = "Mega Bot", baseCost = 100, type = "laser", ghostDetect = false,
            tiers = listOf(
                UpgradeTier(0, 6, 2500, 3.5f, 2),
                UpgradeTier(50, 8, 2500, 3.5f, 3),
                UpgradeTier(80, 12, 2000, 3.5f, 4),
                UpgradeTier(120, 20, 1500, 3.5f, 5),
                UpgradeTier(180, 40, 1000, 3.5f, 6)
            )
        ),
        "Alien" to BlookDefinition(
            name = "Alien", baseCost = 100, type = "rapid", ghostDetect = false,
            tiers = listOf(
                UpgradeTier(0, 3, 500, 3.0f, 1),
                UpgradeTier(60, 5, 400, 3.0f, 1),
                UpgradeTier(90, 7, 300, 3.0f, 2),
                UpgradeTier(130, 10, 200, 3.0f, 2),
                UpgradeTier(200, 15, 120, 3.0f, 3)
            )
        ),
        "King" to BlookDefinition(
            name = "King", baseCost = 120, type = "buff_king", ghostDetect = false,
            tiers = listOf(
                UpgradeTier(0, 0, 1000, 3.0f),
                UpgradeTier(60, 0, 1000, 3.5f),
                UpgradeTier(100, 0, 1000, 4.0f),
                UpgradeTier(150, 0, 1000, 4.5f),
                UpgradeTier(220, 0, 1000, 5.0f)
            )
        ),
        "Queen" to BlookDefinition(
            name = "Queen", baseCost = 120, type = "buff_queen", ghostDetect = false,
            tiers = listOf(
                UpgradeTier(0, 0, 1000, 3.0f),
                UpgradeTier(60, 0, 1000, 3.5f),
                UpgradeTier(100, 0, 1000, 4.0f),
                UpgradeTier(150, 0, 1000, 4.5f),
                UpgradeTier(220, 0, 1000, 5.0f) // Tier 4 grants Ghost Detection Aura!
            )
        ),
        "Toucan" to BlookDefinition(
            name = "Toucan", baseCost = 150, type = "economy", ghostDetect = false,
            tiers = listOf(
                UpgradeTier(0, 0, 1000, 0f),
                UpgradeTier(80, 0, 1000, 0f),
                UpgradeTier(120, 0, 1000, 0f),
                UpgradeTier(180, 0, 1000, 0f),
                UpgradeTier(250, 0, 1000, 0f)
            )
        )
    )

    /**
     * Converts grid tile (r, c) to Phaser canvas pixel coordinates
     * matching cdp_bridge.py:
     * x = (col + 0.5) * 85.0 + 885.0
     * y = (row + 0.5) * 85.0 + 842.5
     */
    fun gridToCanvasCoords(row: Int, col: Int): Pair<Float, Float> {
        val x = (col + 0.5f) * TILE_SIZE + 885.0f
        val y = (row + 0.5f) * TILE_SIZE + 842.5f
        return Pair(x, y)
    }
}
