package com.eli.towerdefense.core.sim

import com.eli.towerdefense.core.audio.AudioController
import com.eli.towerdefense.core.audio.BgmMode
import com.eli.towerdefense.core.audio.NoOpAudioController
import com.eli.towerdefense.core.audio.SoundId
import com.eli.towerdefense.core.model.*
import com.eli.towerdefense.core.platform.HapticKind
import com.eli.towerdefense.core.platform.NoOpPlatformBridge
import com.eli.towerdefense.core.platform.PlatformBridge
import kotlin.math.*
import kotlin.random.Random

class PadState(
    val spec: BuildPadSpec,
    var obstacleCleared: Boolean = spec.obstacleKind == null,
    var tower: TowerEntity? = null
) {
    val id: Int get() = spec.id
    val x: Float get() = spec.x
    val y: Float get() = spec.y
    val isHighGround: Boolean get() = spec.isHighGround
    val hasObstacle: Boolean get() = !obstacleCleared
    val isFreeToBuild: Boolean get() = obstacleCleared && tower == null
}

class TowerEntity(
    val id: Int,
    val padId: Int,
    val x: Float,
    val y: Float,
    val isHighGround: Boolean,
    val def: TowerDefinition,
    var tier: Int = 1,
    var branch: BranchId = BranchId.NONE,
    var priority: TargetPriority = TargetPriority.FIRST,
    var totalInvested: Int = def.baseCost
) {
    var angleDeg: Float = 0f
    var recoilOffset: Float = 0f
    var reloadTimer: Float = 0f
    var radarSpinDeg: Float = 0f
    var totalDamageDealt: Float = 0f
    var kills: Int = 0

    // Radar aura modifiers recalculated every frame
    var auraRangeBoost: Float = 0f
    var auraRateBoost: Float = 0f
    var auraDiscount: Float = 0f
    var auraRevealsStealth: Boolean = false

    fun currentSpec(): TowerLevelSpec = def.specFor(tier, branch)

    fun effectiveRange(): Float {
        val highGroundBonus = if (isHighGround) 0.15f else 0f
        return currentSpec().range * (1f + highGroundBonus + auraRangeBoost)
    }

    fun effectiveFireRateSec(): Float {
        return currentSpec().fireRateSec / (1f + auraRateBoost)
    }

    fun effectiveRevealsStealth(): Boolean = currentSpec().revealsStealth || auraRevealsStealth

    fun nextUpgradeCost(targetBranch: BranchId = BranchId.NONE): Int? {
        if (tier >= 4) return null
        val rawCost = when (tier) {
            1 -> def.tiers[1].upgradeCost
            2 -> def.tiers[2].upgradeCost
            3 -> when (targetBranch) {
                def.branchA.branch -> def.branchA.upgradeCost
                def.branchB.branch -> def.branchB.upgradeCost
                else -> def.branchA.upgradeCost
            }
            else -> return null
        }
        return (rawCost * (1f - auraDiscount)).toInt().coerceAtLeast(1)
    }

    fun sellRefund(): Int = TowerCatalog.sellRefund(totalInvested)
}

class EnemyEntity(
    val id: Int,
    val def: EnemyDefinition,
    val laneIndex: Int,
    val maxHp: Float,
    val maxShieldHp: Float,
    var x: Float,
    var y: Float,
    var angleDeg: Float,
    val totalPathLength: Float,
    initialDist: Float = 0f
) {
    var hp: Float = maxHp
    var shieldHp: Float = maxShieldHp
    var pathDistance: Float = initialDist
    var pathProgress: Float = if (totalPathLength > 0f) initialDist / totalPathLength else 0f
    var rotorAngleDeg: Float = 0f
    var isDead: Boolean = false
    var deathHandled: Boolean = false
    var reachedEnd: Boolean = false

    var slowFactor: Float = 0f
    var slowTimer: Float = 0f
    var brittleBonus: Float = 0f
    var burnDps: Float = 0f
    var burnTimer: Float = 0f
    var stunTimer: Float = 0f
    var revealedTimer: Float = 0f
    var hitFlashTimer: Float = 0f
    var shieldRegenTimer: Float = 0f
    var medicTimer: Float = 0.4f
    var treadTimer: Float = 0f
    var enragedTriggered: Boolean = false
    var isRevealedByAura: Boolean = false

    fun isCurrentlyVisibleTo(towerRevealsStealth: Boolean): Boolean =
        !def.isStealth || revealedTimer > 0f || isRevealedByAura || towerRevealsStealth

    fun effectiveSpeed(): Float {
        if (stunTimer > 0f) return 0f
        val enrageMult = if (enragedTriggered) 1.38f else 1f
        return def.speed * (1f - slowFactor.coerceIn(0f, 0.72f)) * enrageMult
    }
}

enum class ProjectileKind { BULLET, SNIPER_ROUND, SHELL, NAPALM_SHELL, MISSILE, RAIL_MISSILE }

class ProjectileEntity(
    val kind: ProjectileKind,
    val sourceTower: TowerEntity,
    var x: Float,
    var y: Float,
    val startX: Float,
    val startY: Float,
    var targetX: Float,
    var targetY: Float,
    val targetEnemy: EnemyEntity?,
    val speed: Float,
    val damage: Float,
    val splashRadius: Float,
    val armorPierce: Float,
    val shieldDamageMult: Float,
    val burnDps: Float,
    val burnDuration: Float,
    val napalmPoolDuration: Float,
    val stunDuration: Float,
    val revealsStealth: Boolean,
    val isCrit: Boolean,
    val arcPeakHeight: Float = 0f
) {
    var angleDeg: Float = 0f
    var progress: Float = 0f
    val totalFlightDist: Float = hypot((targetX - startX).toDouble(), (targetY - startY).toDouble()).toFloat().coerceAtLeast(1f)
    var currentHeight: Float = 0f
    var isDone: Boolean = false
}

class RoadMineEntity(
    val sourceTower: TowerEntity,
    val x: Float,
    val y: Float,
    val damage: Float,
    val splashRadius: Float,
    val armorPierce: Float,
    var armTimer: Float = 0.40f,
    var triggered: Boolean = false
)

class BurnZoneEntity(
    val sourceTower: TowerEntity,
    val x: Float,
    val y: Float,
    val radius: Float,
    val dps: Float,
    var remainingTime: Float,
    var tickTimer: Float = 0f
)

enum class ParticleKind { SPARK, SMOKE, FROST, FIRE, DEBRIS, HEAL }

class Particle(
    val kind: ParticleKind,
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var size: Float,
    var life: Float,
    val maxLife: Float,
    val r: Float,
    val g: Float,
    val b: Float
)

class ShockwaveRing(
    val x: Float,
    val y: Float,
    val maxRadius: Float,
    var life: Float,
    val maxLife: Float,
    val r: Float,
    val g: Float,
    val b: Float
)

class ScorchDecal(
    val x: Float,
    val y: Float,
    val radius: Float,
    var life: Float,
    val maxLife: Float
)

class TreadMark(
    val x: Float,
    val y: Float,
    val angleDeg: Float,
    var life: Float,
    val maxLife: Float = 3.2f
)

class LightningArc(
    val points: List<Vec2f>,
    var life: Float = 0.16f,
    val maxLife: Float = 0.16f
)

class MuzzleFlash(
    val x: Float,
    val y: Float,
    val angleDeg: Float,
    val size: Float,
    var life: Float = 0.06f
)

class FloatingText(
    val text: String,
    var x: Float,
    var y: Float,
    val r: Float,
    val g: Float,
    val b: Float,
    var life: Float = 0.85f,
    val maxLife: Float = 0.85f,
    val scale: Float = 1f
)

private class PendingGroupSpawn(
    val group: WaveGroup,
    val hpMultiplier: Float,
    var delayLeft: Float,
    var spawnTimer: Float,
    var spawnedCount: Int
)

class SimulationWorld(
    val map: MapDefinition,
    private val progressStore: ProgressStore = InMemoryProgressStore(),
    private val audio: AudioController = NoOpAudioController,
    private val platform: PlatformBridge = NoOpPlatformBridge,
    var autoStartWaves: Boolean = false
) {
    companion object {
        const val FIXED_DT = 1f / 60f
        const val WAVE_COUNTDOWN_SEC = 6.0f
        private const val MAX_PARTICLES = 420
    }

    val laneFollowers: List<PathFollower> = map.lanes.map { PathFollower(it) }
    val pads: List<PadState> = map.pads.map { PadState(it) }
    val towers = mutableListOf<TowerEntity>()
    val enemies = mutableListOf<EnemyEntity>()
    val projectiles = mutableListOf<ProjectileEntity>()
    val mines = mutableListOf<RoadMineEntity>()
    val burnZones = mutableListOf<BurnZoneEntity>()

    // VFX state
    val particles = mutableListOf<Particle>()
    val shockwaves = mutableListOf<ShockwaveRing>()
    val scorches = mutableListOf<ScorchDecal>()
    val treads = mutableListOf<TreadMark>()
    val lightningArcs = mutableListOf<LightningArc>()
    val muzzleFlashes = mutableListOf<MuzzleFlash>()
    val floatingTexts = mutableListOf<FloatingText>()

    var cash: Int = map.startingCash
        private set
    var lives: Int = map.startingLives
        private set
    var leakCount: Int = 0
        private set
    var currentWave: Int = 0
        private set
    var isWaveActive: Boolean = false
        private set
    var countdownTimer: Float = 0f
        private set
    var isCountdownActive: Boolean = false
        private set

    var gameSpeed: Float = 1f
    var isPaused: Boolean = false
    var isWin: Boolean = false
        private set
    var isLose: Boolean = false
        private set
    var elapsedSimTime: Float = 0f
        private set
    var totalKills: Int = 0
        private set
    var totalDamageDealt: Float = 0f
        private set
    var screenShake: Float = 0f
        private set
    var waveBannerText: String? = null
        private set
    var waveBannerTimer: Float = 0f
        private set

    // Sandbox controls
    var sandboxEnemyId: EnemyId = EnemyId.TANK
    var sandboxSpawnCount: Int = 12
    var sandboxSpawnGapSec: Float = 0.55f
    var sandboxHpMultiplier: Float = 1.0f
    var sandboxInfiniteCash: Boolean = map.isSandbox

    private var nextEntityId = 1
    private var accumulator = 0f
    private val pendingSpawns = mutableListOf<PendingGroupSpawn>()
    private var resultRecorded = false
    private val rng = Random(map.index * 997 + 13)

    fun update(rawDelta: Float) {
        if (isPaused || isWin || isLose) return
        val clamped = rawDelta.coerceIn(0f, 0.1f) * gameSpeed
        accumulator += clamped
        while (accumulator >= FIXED_DT) {
            stepSimulation(FIXED_DT)
            accumulator -= FIXED_DT
            if (isWin || isLose) break
        }
        updateBgmState()
    }

    private fun updateBgmState() {
        val bossPresent = enemies.any { it.def.isBoss }
        val mode = when {
            isWin || isLose -> BgmMode.PREP
            bossPresent -> BgmMode.BOSS
            isWaveActive -> BgmMode.COMBAT
            else -> BgmMode.PREP
        }
        audio.setBgmMode(mode)
    }

    fun stepSimulation(dt: Float) {
        elapsedSimTime += dt
        if (screenShake > 0f) screenShake = maxOf(0f, screenShake - dt * 28f)
        if (waveBannerTimer > 0f) {
            waveBannerTimer -= dt
            if (waveBannerTimer <= 0f) waveBannerText = null
        }

        updateWaveSpawning(dt)
        updateRadarAurasAndStealth()
        updateEnemies(dt)
        updateBurnZones(dt)
        updateTowers(dt)
        updateProjectiles(dt)
        updateMines(dt)
        updateVfx(dt)

        checkVictoryOrDefeat()
    }

    fun startNextWave(earlyCall: Boolean = false): Boolean {
        if (isWin || isLose) return false
        if (!map.isSandbox && (isWaveActive || currentWave >= map.waves.size)) return false

        if (earlyCall && isCountdownActive && countdownTimer > 0.25f) {
            val bonus = (15 + countdownTimer * 5f).toInt()
            cash += bonus
            floatingTexts += FloatingText("+$bonus EARLY", WorldMetrics.PLAYABLE_WIDTH * 0.5f, WorldMetrics.PLAYABLE_HEIGHT - 60f, 1f, 0.9f, 0.35f, 1.1f, 1.1f, 1.25f)
            audio.playSfx(SoundId.SELL)
        }

        isCountdownActive = false
        countdownTimer = 0f
        currentWave++
        isWaveActive = true

        if (map.isSandbox) {
            val g = WaveGroup(sandboxEnemyId, sandboxSpawnCount.coerceAtLeast(1), sandboxSpawnGapSec.coerceAtLeast(0.05f), 0, 0f)
            pendingSpawns += PendingGroupSpawn(g, sandboxHpMultiplier, 0f, g.spawnIntervalSec, 0)
            if (EnemyCatalog.ALL.getValue(sandboxEnemyId).isBoss) {
                triggerBanner("SANDBOX BOSS: ${sandboxEnemyId.displayName.uppercase()}")
                audio.playSfx(SoundId.BOSS)
            } else {
                audio.playSfx(SoundId.WAVE_START)
            }
        } else {
            val spec = map.waves[currentWave - 1]
            spec.groups.forEach { g ->
                pendingSpawns += PendingGroupSpawn(g, spec.hpMultiplier, g.startDelaySec, g.spawnIntervalSec, 0)
            }
            spec.bannerText?.let { triggerBanner(it) }
            val hasBoss = spec.groups.any { EnemyCatalog.ALL.getValue(it.enemyId).isBoss }
            audio.playSfx(if (hasBoss) SoundId.BOSS else SoundId.WAVE_START)
        }
        return true
    }

    private fun triggerBanner(text: String) {
        waveBannerText = text
        waveBannerTimer = 2.8f
    }

    private fun updateWaveSpawning(dt: Float) {
        if (isCountdownActive) {
            countdownTimer -= dt
            if (countdownTimer <= 0f) {
                startNextWave(earlyCall = false)
            }
        }

        if (pendingSpawns.isNotEmpty()) {
            val iter = pendingSpawns.iterator()
            while (iter.hasNext()) {
                val p = iter.next()
                if (p.delayLeft > 0f) {
                    p.delayLeft -= dt
                    continue
                }
                p.spawnTimer += dt
                while (p.spawnTimer >= p.group.spawnIntervalSec && p.spawnedCount < p.group.count) {
                    p.spawnTimer -= p.group.spawnIntervalSec
                    spawnEnemy(p.group.enemyId, p.group.laneIndex, p.hpMultiplier)
                    p.spawnedCount++
                }
                if (p.spawnedCount >= p.group.count) {
                    iter.remove()
                }
            }
        }

        if (isWaveActive && pendingSpawns.isEmpty() && enemies.isEmpty()) {
            isWaveActive = false
            // Base wave clear bonus + Supply / Radar end-of-wave cash drops
            var waveBonus = if (!map.isSandbox && !sandboxInfiniteCash && lives > 0) {
                55 + currentWave * 12
            } else 0
            for (t in towers) {
                val b = t.currentSpec().waveCashBonus
                if (b > 0) {
                    waveBonus += b
                    floatingTexts += FloatingText("+$b", t.x, t.y + 42f, 0.45f, 0.95f, 0.55f, 1.0f, 1.0f, 1.15f)
                }
            }
            if (waveBonus > 0) {
                cash += waveBonus
                audio.playSfx(SoundId.SELL, 0.7f)
            }

            if (!map.isSandbox && currentWave < map.waves.size && lives > 0) {
                isCountdownActive = true
                countdownTimer = if (autoStartWaves) 1.5f else WAVE_COUNTDOWN_SEC
            }
        }
    }

    fun spawnEnemy(enemyId: EnemyId, laneIndex: Int, hpMultiplier: Float = 1f, startDist: Float = 0f): EnemyEntity {
        val def = EnemyCatalog.ALL.getValue(enemyId)
        val safeLane = laneIndex.coerceIn(0, laneFollowers.lastIndex)
        val follower = laneFollowers[safeLane]
        val start = follower.startPoint()
        val end = follower.endPoint()
        val totalLen = if (def.isAir) {
            hypot((end.x - start.x).toDouble(), (end.y - start.y).toDouble()).toFloat().coerceAtLeast(1f)
        } else follower.totalLength

        val posSample = if (def.isAir) {
            val t = (startDist / totalLen).coerceIn(0f, 1f)
            val ang = Math.toDegrees(atan2((end.y - start.y).toDouble(), (end.x - start.x).toDouble())).toFloat()
            PathSample(start.x + (end.x - start.x) * t, start.y + (end.y - start.y) * t, ang)
        } else {
            follower.sampleAt(startDist)
        }

        val maxHp = def.maxHp * hpMultiplier
        val maxShield = def.shieldHp * hpMultiplier
        val enemy = EnemyEntity(
            id = nextEntityId++,
            def = def,
            laneIndex = safeLane,
            maxHp = maxHp,
            maxShieldHp = maxShield,
            x = posSample.x,
            y = posSample.y,
            angleDeg = posSample.angleDeg,
            totalPathLength = totalLen,
            initialDist = startDist
        )
        enemies += enemy
        return enemy
    }

    private fun updateRadarAurasAndStealth() {
        for (t in towers) {
            t.auraRangeBoost = 0f
            t.auraRateBoost = 0f
            t.auraDiscount = 0f
            t.auraRevealsStealth = false
        }
        for (e in enemies) {
            e.isRevealedByAura = false
        }

        for (src in towers) {
            val spec = src.currentSpec()
            if (spec.auraRangeBoost <= 0f && spec.auraRateBoost <= 0f && spec.auraDiscount <= 0f && !spec.revealsStealth) continue
            val auraRange = src.effectiveRange()
            for (dst in towers) {
                if (dst === src || dst.def.id == TowerId.RADAR) continue
                val d = hypot((dst.x - src.x).toDouble(), (dst.y - src.y).toDouble()).toFloat()
                if (d <= auraRange) {
                    dst.auraRangeBoost = maxOf(dst.auraRangeBoost, spec.auraRangeBoost)
                    dst.auraRateBoost = maxOf(dst.auraRateBoost, spec.auraRateBoost)
                    dst.auraDiscount = maxOf(dst.auraDiscount, spec.auraDiscount)
                    if (spec.revealsStealth) dst.auraRevealsStealth = true
                }
            }
            if (spec.revealsStealth) {
                for (e in enemies) {
                    if (e.def.isStealth && !e.isDead) {
                        val d = hypot((e.x - src.x).toDouble(), (e.y - src.y).toDouble()).toFloat()
                        if (d <= auraRange) e.isRevealedByAura = true
                    }
                }
            }
        }
    }

    private fun updateEnemies(dt: Float) {
        val newlySpawned = mutableListOf<EnemyEntity>()
        val iter = enemies.iterator()
        while (iter.hasNext()) {
            val e = iter.next()
            if (e.isDead) {
                handleEnemyKilled(e, newlySpawned)
                iter.remove()
                continue
            }

            if (e.slowTimer > 0f) {
                e.slowTimer -= dt
                if (e.slowTimer <= 0f) {
                    e.slowFactor = 0f
                    e.brittleBonus = 0f
                }
            }
            if (e.stunTimer > 0f) e.stunTimer -= dt
            if (e.revealedTimer > 0f) e.revealedTimer -= dt
            if (e.hitFlashTimer > 0f) e.hitFlashTimer -= dt

            if (e.burnTimer > 0f) {
                e.burnTimer -= dt
                applyDirectDamage(e, e.burnDps * dt, armorPierce = 1f, shieldMult = 1f, sourceTower = null, isDoT = true)
                if (e.isDead) {
                    handleEnemyKilled(e, newlySpawned)
                    iter.remove()
                    continue
                }
                if (rng.nextFloat() < 0.25f) {
                    spawnParticle(ParticleKind.FIRE, e.x + rng.nextFloat() * 14f - 7f, e.y + rng.nextFloat() * 14f - 7f, 0f, 35f, 9f, 0.35f, 1f, 0.45f, 0.12f)
                }
            }

            if (e.def.isAir) e.rotorAngleDeg = (e.rotorAngleDeg + 920f * dt) % 360f

            // Boss special traits
            if (e.def.id == EnemyId.BOSS_GOLIATH && e.maxShieldHp > 0f) {
                e.shieldRegenTimer += dt
                if (e.shieldRegenTimer >= 12f && e.shieldHp < e.maxShieldHp) {
                    e.shieldRegenTimer = 0f
                    e.shieldHp = minOf(e.maxShieldHp, e.shieldHp + e.maxShieldHp * 0.45f)
                    shockwaves += ShockwaveRing(e.x, e.y, 90f, 0.45f, 0.45f, 0.35f, 0.85f, 1f)
                }
            } else if (e.def.id == EnemyId.BOSS_JUGGERNAUT && !e.enragedTriggered && e.hp <= e.maxHp * 0.5f) {
                e.enragedTriggered = true
                triggerBanner("JUGGERNAUT OVERDRIVE!")
                shockwaves += ShockwaveRing(e.x, e.y, 130f, 0.5f, 0.5f, 1f, 0.65f, 0.2f)
                for (k in 0 until 4) {
                    val spawnD = (e.pathDistance - 35f * (k + 1)).coerceAtLeast(0f)
                    val esc = spawnEnemyDeferred(EnemyId.BUGGY, e.laneIndex, 1.15f, spawnD)
                    newlySpawned += esc
                }
            }

            // Field Medic heal pulse
            if (e.def.healAuraPerSec > 0f && e.stunTimer <= 0f) {
                e.medicTimer -= dt
                if (e.medicTimer <= 0f) {
                    e.medicTimer = 0.8f
                    var healedAny = false
                    for (ally in enemies) {
                        if (ally.isDead || ally.def.isAir) continue
                        val d = hypot((ally.x - e.x).toDouble(), (ally.y - e.y).toDouble()).toFloat()
                        if (d <= e.def.healAuraRadius && ally.hp < ally.maxHp) {
                            ally.hp = minOf(ally.maxHp, ally.hp + e.def.healAuraPerSec * 0.8f)
                            healedAny = true
                        }
                    }
                    if (healedAny) {
                        shockwaves += ShockwaveRing(e.x, e.y, e.def.healAuraRadius * 0.85f, 0.4f, 0.4f, 0.3f, 0.95f, 0.45f)
                    }
                }
            }

            // Movement
            val spd = e.effectiveSpeed()
            e.pathDistance += spd * dt
            e.pathProgress = (e.pathDistance / e.totalPathLength).coerceIn(0f, 1f)
            if (e.pathDistance >= e.totalPathLength) {
                e.reachedEnd = true
                if (map.isSandbox) {
                    leakCount++
                } else {
                    lives = maxOf(0, lives - e.def.livesCost)
                    floatingTexts += FloatingText("-${e.def.livesCost} HQ", e.x - 20f, e.y + 30f, 1f, 0.3f, 0.3f, 1.0f, 1.0f, 1.25f)
                    audio.playSfx(SoundId.LEAK)
                    platform.triggerHaptic(HapticKind.WARNING)
                    screenShake = maxOf(screenShake, 8f)
                    if (lives <= 0) isLose = true
                }
                iter.remove()
                continue
            }

            if (e.def.isAir) {
                val follower = laneFollowers[e.laneIndex]
                val start = follower.startPoint()
                val end = follower.endPoint()
                val t = e.pathProgress
                e.x = start.x + (end.x - start.x) * t
                e.y = start.y + (end.y - start.y) * t
            } else {
                val sample = laneFollowers[e.laneIndex].sampleAt(e.pathDistance)
                e.x = sample.x
                e.y = sample.y
                e.angleDeg = sample.angleDeg
                // Tank & Boss treads
                if (e.def.id == EnemyId.TANK || e.def.id == EnemyId.BOSS_GOLIATH || e.def.id == EnemyId.BOSS_JUGGERNAUT) {
                    e.treadTimer += spd * dt
                    if (e.treadTimer >= 26f) {
                        e.treadTimer = 0f
                        if (treads.size < 180) treads += TreadMark(e.x, e.y, e.angleDeg, 3.0f)
                    }
                }
            }

            if (e.isDead) {
                handleEnemyKilled(e, newlySpawned)
                iter.remove()
            }
        }
        if (newlySpawned.isNotEmpty()) enemies.addAll(newlySpawned)
    }

    private fun spawnEnemyDeferred(enemyId: EnemyId, laneIndex: Int, hpMult: Float, dist: Float): EnemyEntity {
        val def = EnemyCatalog.ALL.getValue(enemyId)
        val follower = laneFollowers[laneIndex.coerceIn(0, laneFollowers.lastIndex)]
        val s = follower.sampleAt(dist)
        return EnemyEntity(
            id = nextEntityId++,
            def = def,
            laneIndex = laneIndex,
            maxHp = def.maxHp * hpMult,
            maxShieldHp = def.shieldHp * hpMult,
            x = s.x,
            y = s.y,
            angleDeg = s.angleDeg,
            totalPathLength = follower.totalLength,
            initialDist = dist
        )
    }

    private fun handleEnemyKilled(e: EnemyEntity, spawnList: MutableList<EnemyEntity>) {
        if (e.deathHandled) return
        e.deathHandled = true
        totalKills++
        if (!sandboxInfiniteCash) {
            val killReward = (e.def.reward * (1f + (map.difficulty - 1) * 0.08f)).toInt().coerceAtLeast(e.def.reward)
            cash += killReward
            floatingTexts += FloatingText("+${killReward}$", e.x, e.y + 24f, 0.95f, 0.88f, 0.36f, 0.85f, 0.85f, if (e.def.isBoss) 1.4f else 0.95f)
        }
        val burstCount = if (e.def.isBoss) 28 else 9
        for (i in 0 until burstCount) {
            val ang = rng.nextFloat() * 6.283f
            val spd = 60f + rng.nextFloat() * (if (e.def.isBoss) 260f else 140f)
            val kind = if (i % 2 == 0) ParticleKind.FIRE else ParticleKind.SMOKE
            spawnParticle(kind, e.x, e.y, cos(ang) * spd, sin(ang) * spd, if (e.def.isBoss) 18f else 11f, 0.55f, 1f, 0.65f, 0.25f)
        }
        if (e.def.isBoss) {
            shockwaves += ShockwaveRing(e.x, e.y, 190f, 0.55f, 0.55f, 1f, 0.72f, 0.25f)
            scorches += ScorchDecal(e.x, e.y, 70f, 9f, 9f)
            screenShake = maxOf(screenShake, 14f)
            audio.playSfx(SoundId.EXPLOSION, 1.0f)
            platform.triggerHaptic(HapticKind.HEAVY)
        } else if (e.def.radius >= 28f) {
            audio.playSfx(SoundId.EXPLOSION, 0.55f)
        }

        // APC deploys infantry on death
        val childId = e.def.spawnOnDeathId
        if (childId != null && e.def.spawnOnDeathCount > 0) {
            for (k in 0 until e.def.spawnOnDeathCount) {
                val offset = (k - 1) * 24f
                spawnList += spawnEnemyDeferred(childId, e.laneIndex, 1f, (e.pathDistance + offset).coerceIn(0f, e.totalPathLength - 5f))
            }
        }
    }

    private fun updateBurnZones(dt: Float) {
        val iter = burnZones.iterator()
        while (iter.hasNext()) {
            val z = iter.next()
            z.remainingTime -= dt
            z.tickTimer -= dt
            if (rng.nextFloat() < 0.35f) {
                val ang = rng.nextFloat() * 6.283f
                val rad = rng.nextFloat() * z.radius * 0.7f
                spawnParticle(ParticleKind.FIRE, z.x + cos(ang) * rad, z.y + sin(ang) * rad, 0f, 45f, 10f, 0.35f, 1f, 0.45f, 0.1f)
            }
            if (z.tickTimer <= 0f) {
                z.tickTimer = 0.25f
                for (e in enemies) {
                    if (e.isDead || e.def.isAir) continue
                    val d = hypot((e.x - z.x).toDouble(), (e.y - z.y).toDouble()).toFloat()
                    if (d <= z.radius + e.def.radius * 0.5f) {
                        applyDirectDamage(e, z.dps * 0.25f, armorPierce = 1f, shieldMult = 1f, sourceTower = z.sourceTower, isDoT = true)
                    }
                }
            }
            if (z.remainingTime <= 0f) iter.remove()
        }
    }

    private fun updateTowers(dt: Float) {
        for (tower in towers) {
            val spec = tower.currentSpec()
            if (tower.recoilOffset > 0f) {
                tower.recoilOffset = maxOf(0f, tower.recoilOffset - dt * 28f)
            }
            if (tower.def.id == TowerId.RADAR) {
                tower.radarSpinDeg = (tower.radarSpinDeg + (if (tower.branch == BranchId.AWACS) 150f else 65f) * dt) % 360f
                continue
            }

            tower.reloadTimer -= dt
            val effRange = tower.effectiveRange()

            // Sapper Mine Layer places mines onto nearby road even between enemy arrivals
            if (tower.def.id == TowerId.SAPPER && tower.branch != BranchId.THERMOBARIC) {
                val activeMines = mines.count { it.sourceTower === tower && !it.triggered }
                if (activeMines < spec.maxMines && tower.reloadTimer <= 0f) {
                    val spot = findMineSpotOnRoad(tower.x, tower.y, effRange)
                    if (spot != null) {
                        mines += RoadMineEntity(tower, spot.x, spot.y, spec.damage, spec.splashRadius, spec.armorPierce)
                        tower.reloadTimer = tower.effectiveFireRateSec()
                        audio.playSfx(SoundId.PLACE, 0.4f)
                    }
                }
                continue
            }

            val target = TargetingSystem.selectTarget(
                tower.x, tower.y, effRange, tower.priority,
                spec.canHitGround, spec.canHitAir, tower.effectiveRevealsStealth(), enemies
            ) ?: continue

            val dx = target.x - tower.x
            val dy = target.y - tower.y
            tower.angleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()

            if (tower.reloadTimer <= 0f) {
                fireTower(tower, spec, target, effRange)
                tower.reloadTimer = tower.effectiveFireRateSec()
            }
        }
    }

    private fun findMineSpotOnRoad(tx: Float, ty: Float, range: Float): Vec2f? {
        var best: Vec2f? = null
        var bestDist = Float.MAX_VALUE
        for (f in laneFollowers) {
            val pt = f.closestPointOnPath(tx, ty)
            val d = hypot((pt.x - tx).toDouble(), (pt.y - ty).toDouble()).toFloat()
            if (d <= range && d < bestDist) {
                bestDist = d
                best = pt
            }
        }
        if (best == null) return null
        // Jitter slightly along nearby road so stacked mines spread visibly
        val jitterAngle = rng.nextFloat() * 6.283f
        val jx = best.x + cos(jitterAngle) * (rng.nextFloat() * 24f)
        val jy = best.y + sin(jitterAngle) * (rng.nextFloat() * 24f)
        return Vec2f(jx, jy)
    }

    private fun fireTower(tower: TowerEntity, spec: TowerLevelSpec, primary: EnemyEntity, effRange: Float) {
        val rad = Math.toRadians(tower.angleDeg.toDouble())
        val mx = tower.x + cos(rad).toFloat() * spec.muzzleLength
        val my = tower.y + sin(rad).toFloat() * spec.muzzleLength

        when (tower.def.id) {
            TowerId.SENTRY -> {
                val isSniper = tower.branch == BranchId.SNIPER
                val isCrit = spec.critChance > 0f && rng.nextFloat() < spec.critChance
                val dmg = if (isCrit) spec.damage * spec.critMultiplier else spec.damage
                tower.recoilOffset = if (isSniper) 11f else 4.5f
                muzzleFlashes += MuzzleFlash(mx, my, tower.angleDeg, if (isSniper) 22f else 12f)
                projectiles += ProjectileEntity(
                    kind = if (isSniper) ProjectileKind.SNIPER_ROUND else ProjectileKind.BULLET,
                    sourceTower = tower, x = mx, y = my, startX = mx, startY = my,
                    targetX = primary.x, targetY = primary.y, targetEnemy = primary,
                    speed = if (isSniper) 1650f else 1150f,
                    damage = dmg, splashRadius = 0f, armorPierce = spec.armorPierce,
                    shieldDamageMult = 1f, burnDps = 0f, burnDuration = 0f, napalmPoolDuration = 0f,
                    stunDuration = 0f, revealsStealth = spec.revealsStealth, isCrit = isCrit
                )
                audio.playSfx(if (isSniper) SoundId.SNIPER else SoundId.SENTRY, if (isSniper) 0.85f else 0.45f)
            }

            TowerId.HOWITZER -> {
                val isNapalm = tower.branch == BranchId.NAPALM
                tower.recoilOffset = 10f
                muzzleFlashes += MuzzleFlash(mx, my, tower.angleDeg, 24f)
                projectiles += ProjectileEntity(
                    kind = if (isNapalm) ProjectileKind.NAPALM_SHELL else ProjectileKind.SHELL,
                    sourceTower = tower, x = mx, y = my, startX = mx, startY = my,
                    targetX = primary.x, targetY = primary.y, targetEnemy = null,
                    speed = 540f, damage = spec.damage, splashRadius = spec.splashRadius,
                    armorPierce = spec.armorPierce, shieldDamageMult = 1f,
                    burnDps = spec.burnDps, burnDuration = spec.burnDuration,
                    napalmPoolDuration = spec.napalmPoolDuration, stunDuration = spec.stunDuration,
                    revealsStealth = false, isCrit = false, arcPeakHeight = 85f
                )
                audio.playSfx(SoundId.CANNON, 0.8f)
            }

            TowerId.SAM -> {
                val isRail = tower.branch == BranchId.RAIL_SAM
                val salvo = if (tower.branch == BranchId.HYDRA) spec.chainCount.coerceAtLeast(1) else 1
                tower.recoilOffset = 7f
                muzzleFlashes += MuzzleFlash(mx, my, tower.angleDeg, 18f)
                val candidates = enemies.filter {
                    !it.isDead && it.isCurrentlyVisibleTo(tower.effectiveRevealsStealth()) &&
                        hypot((it.x - tower.x).toDouble(), (it.y - tower.y).toDouble()) <= effRange
                }
                for (i in 0 until salvo) {
                    val chosen = if (candidates.isNotEmpty()) candidates[i % candidates.size] else primary
                    val isCrit = spec.critChance > 0f && rng.nextFloat() < spec.critChance
                    val dmg = if (isCrit) spec.damage * spec.critMultiplier else spec.damage
                    projectiles += ProjectileEntity(
                        kind = if (isRail) ProjectileKind.RAIL_MISSILE else ProjectileKind.MISSILE,
                        sourceTower = tower, x = mx, y = my, startX = mx, startY = my,
                        targetX = chosen.x, targetY = chosen.y, targetEnemy = chosen,
                        speed = if (isRail) 1380f else 780f,
                        damage = dmg, splashRadius = spec.splashRadius,
                        armorPierce = spec.armorPierce, shieldDamageMult = spec.shieldDamageMult,
                        burnDps = 0f, burnDuration = 0f, napalmPoolDuration = 0f,
                        stunDuration = 0f, revealsStealth = false, isCrit = isCrit
                    )
                }
                audio.playSfx(if (isRail) SoundId.SNIPER else SoundId.MISSILE, 0.75f)
            }

            TowerId.CRYO -> {
                if (tower.branch == BranchId.EMP) {
                    fireEmpChain(tower, spec, primary, effRange)
                } else {
                    // Radial cryo frost wave
                    shockwaves += ShockwaveRing(tower.x, tower.y, effRange, 0.38f, 0.38f, 0.45f, 0.90f, 1f)
                    for (e in enemies) {
                        if (e.isDead || !e.isCurrentlyVisibleTo(tower.effectiveRevealsStealth())) continue
                        val d = hypot((e.x - tower.x).toDouble(), (e.y - tower.y).toDouble()).toFloat()
                        if (d <= effRange) {
                            e.slowFactor = maxOf(e.slowFactor, spec.slowFactor)
                            e.slowTimer = maxOf(e.slowTimer, spec.slowDuration)
                            e.brittleBonus = maxOf(e.brittleBonus, spec.brittleBonus)
                            applyDirectDamage(e, spec.damage, armorPierce = 1f, shieldMult = spec.shieldDamageMult, sourceTower = tower)
                            spawnParticle(ParticleKind.FROST, e.x, e.y, rng.nextFloat() * 40f - 20f, 35f, 12f, 0.45f, 0.7f, 0.95f, 1f)
                        }
                    }
                    audio.playSfx(SoundId.CRYO, 0.75f)
                }
            }

            TowerId.SAPPER -> {
                // Thermobaric close-range shockwave pulse
                shockwaves += ShockwaveRing(tower.x, tower.y, spec.splashRadius, 0.42f, 0.42f, 1f, 0.55f, 0.15f)
                screenShake = maxOf(screenShake, 7f)
                applySplashDamage(
                    tower, tower.x, tower.y, spec.splashRadius, spec.damage, spec.armorPierce,
                    1f, spec.burnDps, spec.burnDuration, spec.stunDuration, false
                )
                audio.playSfx(SoundId.EXPLOSION, 0.85f)
            }

            TowerId.RADAR -> Unit
        }
    }

    private fun fireEmpChain(tower: TowerEntity, spec: TowerLevelSpec, first: EnemyEntity, effRange: Float) {
        val hit = mutableSetOf<Int>()
        val pts = mutableListOf(Vec2f(tower.x, tower.y))
        var curr: EnemyEntity? = first
        var remaining = spec.chainCount.coerceAtLeast(1)

        while (curr != null && remaining > 0) {
            hit += curr.id
            pts += Vec2f(curr.x, curr.y)
            curr.slowFactor = maxOf(curr.slowFactor, spec.slowFactor)
            curr.slowTimer = maxOf(curr.slowTimer, spec.slowDuration)
            curr.stunTimer = maxOf(curr.stunTimer, spec.stunDuration)
            if (spec.revealsStealth) curr.revealedTimer = maxOf(curr.revealedTimer, 3.5f)
            applyDirectDamage(curr, spec.damage, armorPierce = 0.9f, shieldMult = spec.shieldDamageMult, sourceTower = tower)

            remaining--
            if (remaining <= 0) break
            val prev = curr
            curr = enemies
                .filter { !it.isDead && it.id !in hit && it.isCurrentlyVisibleTo(true) }
                .minByOrNull { hypot((it.x - prev.x).toDouble(), (it.y - prev.y).toDouble()) }
                ?.takeIf { hypot((it.x - prev.x).toDouble(), (it.y - prev.y).toDouble()) <= 185f &&
                    hypot((it.x - tower.x).toDouble(), (it.y - tower.y).toDouble()) <= effRange + 140f }
        }
        if (pts.size >= 2) {
            lightningArcs += LightningArc(pts)
            audio.playSfx(SoundId.EMP, 0.8f)
        }
    }

    private fun updateProjectiles(dt: Float) {
        val iter = projectiles.iterator()
        while (iter.hasNext()) {
            val p = iter.next()
            if (p.isDone) {
                iter.remove()
                continue
            }
            if (p.targetEnemy != null && !p.targetEnemy.isDead) {
                p.targetX = p.targetEnemy.x
                p.targetY = p.targetEnemy.y
            }
            val dx = p.targetX - p.x
            val dy = p.targetY - p.y
            val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            p.angleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()

            val step = p.speed * dt
            if (dist <= step + 8f) {
                detonateProjectile(p)
                p.isDone = true
                iter.remove()
                continue
            }

            p.x += (dx / dist) * step
            p.y += (dy / dist) * step

            if (p.arcPeakHeight > 0f) {
                val remaining = hypot((p.targetX - p.x).toDouble(), (p.targetY - p.y).toDouble()).toFloat()
                p.progress = (1f - remaining / p.totalFlightDist).coerceIn(0f, 1f)
                p.currentHeight = 4f * p.arcPeakHeight * p.progress * (1f - p.progress)
            }

            if ((p.kind == ProjectileKind.MISSILE || p.kind == ProjectileKind.RAIL_MISSILE) && rng.nextFloat() < 0.65f) {
                spawnParticle(ParticleKind.SMOKE, p.x, p.y, 0f, 10f, 8f, 0.30f, 0.85f, 0.85f, 0.85f)
            }
        }
    }

    private fun detonateProjectile(p: ProjectileEntity) {
        if (p.splashRadius > 0f) {
            applySplashDamage(
                p.sourceTower, p.targetX, p.targetY, p.splashRadius, p.damage, p.armorPierce,
                p.shieldDamageMult, p.burnDps, p.burnDuration, p.stunDuration, p.isCrit
            )
            val isNapalm = p.napalmPoolDuration > 0f
            shockwaves += ShockwaveRing(
                p.targetX, p.targetY, p.splashRadius, 0.35f, 0.35f,
                if (isNapalm) 1f else 1f, if (isNapalm) 0.45f else 0.72f, if (isNapalm) 0.15f else 0.28f
            )
            if (p.splashRadius >= 90f) {
                scorches += ScorchDecal(p.targetX, p.targetY, p.splashRadius * 0.42f, 7f, 7f)
                screenShake = maxOf(screenShake, if (p.splashRadius >= 150f) 6.5f else 3.5f)
                audio.playSfx(SoundId.EXPLOSION, 0.7f)
            }
            if (p.napalmPoolDuration > 0f) {
                burnZones += BurnZoneEntity(p.sourceTower, p.targetX, p.targetY, p.splashRadius * 0.72f, p.burnDps, p.napalmPoolDuration)
            }
        } else {
            val target = p.targetEnemy
            if (target != null && !target.isDead) {
                if (p.revealsStealth) target.revealedTimer = maxOf(target.revealedTimer, 4.5f)
                applyDirectDamage(target, p.damage, p.armorPierce, p.shieldDamageMult, p.sourceTower, isCrit = p.isCrit)
                spawnParticle(ParticleKind.SPARK, p.targetX, p.targetY, rng.nextFloat() * 80f - 40f, rng.nextFloat() * 80f - 40f, 6f, 0.18f, 1f, 0.9f, 0.45f)
            }
        }
    }

    private fun updateMines(dt: Float) {
        val iter = mines.iterator()
        while (iter.hasNext()) {
            val m = iter.next()
            if (m.triggered) {
                iter.remove()
                continue
            }
            if (m.armTimer > 0f) {
                m.armTimer -= dt
                continue
            }
            val trigger = enemies.any { !it.isDead && !it.def.isAir && hypot((it.x - m.x).toDouble(), (it.y - m.y).toDouble()) <= 38f + it.def.radius * 0.4f }
            if (trigger) {
                m.triggered = true
                applySplashDamage(m.sourceTower, m.x, m.y, m.splashRadius, m.damage, m.armorPierce, 1f, 0f, 0f, 0f, false)
                shockwaves += ShockwaveRing(m.x, m.y, m.splashRadius, 0.36f, 0.36f, 1f, 0.50f, 0.20f)
                scorches += ScorchDecal(m.x, m.y, m.splashRadius * 0.45f, 7f, 7f)
                screenShake = maxOf(screenShake, 5f)
                audio.playSfx(SoundId.MINE, 0.8f)
                iter.remove()
            }
        }
    }

    private fun applySplashDamage(
        sourceTower: TowerEntity,
        cx: Float,
        cy: Float,
        radius: Float,
        baseDamage: Float,
        armorPierce: Float,
        shieldMult: Float,
        burnDps: Float,
        burnDuration: Float,
        stunDuration: Float,
        isCrit: Boolean
    ) {
        for (e in enemies) {
            if (e.isDead) continue
            val d = hypot((e.x - cx).toDouble(), (e.y - cy).toDouble()).toFloat()
            if (d <= radius + e.def.radius * 0.45f) {
                val falloff = 1f - (d / (radius * 1.45f)).coerceIn(0f, 0.45f)
                if (burnDps > 0f && burnDuration > 0f) {
                    e.burnDps = maxOf(e.burnDps, burnDps)
                    e.burnTimer = maxOf(e.burnTimer, burnDuration)
                }
                if (stunDuration > 0f) {
                    val stunScale = if (e.def.isBoss) 0.35f else 1f
                    e.stunTimer = maxOf(e.stunTimer, stunDuration * stunScale)
                }
                applyDirectDamage(e, baseDamage * falloff, armorPierce, shieldMult, sourceTower, isCrit = isCrit)
            }
        }
    }

    fun applyDirectDamage(
        enemy: EnemyEntity,
        rawAmount: Float,
        armorPierce: Float,
        shieldMult: Float,
        sourceTower: TowerEntity?,
        isDoT: Boolean = false,
        isCrit: Boolean = false
    ) {
        if (enemy.isDead || rawAmount <= 0f) return
        val brittleMult = 1f + enemy.brittleBonus
        var remaining = rawAmount * brittleMult
        var totalApplied = 0f

        if (enemy.shieldHp > 0f) {
            val shieldDmg = remaining * shieldMult
            val absorbed = minOf(enemy.shieldHp, shieldDmg)
            enemy.shieldHp -= absorbed
            totalApplied += absorbed
            remaining = maxOf(0f, (shieldDmg - absorbed) / shieldMult)
        }

        if (remaining > 0f) {
            val effectiveArmor = enemy.def.armor * (1f - armorPierce.coerceIn(0f, 1f))
            val hpDmg = remaining * (1f - effectiveArmor)
            enemy.hp -= hpDmg
            totalApplied += hpDmg
        }

        enemy.hitFlashTimer = 0.08f
        totalDamageDealt += totalApplied
        if (sourceTower != null) {
            sourceTower.totalDamageDealt += totalApplied
        }

        if (isCrit) {
            floatingTexts += FloatingText("CRIT ${totalApplied.toInt()}", enemy.x, enemy.y + 30f, 1f, 0.35f, 0.25f, 0.7f, 0.7f, 1.1f)
        } else if (!isDoT && totalApplied >= 85f) {
            floatingTexts += FloatingText("-${totalApplied.toInt()}", enemy.x, enemy.y + 22f, 1f, 0.92f, 0.75f, 0.55f, 0.55f, 0.9f)
        }

        if (enemy.hp <= 0f) {
            enemy.hp = 0f
            enemy.isDead = true
            sourceTower?.let { it.kills++ }
        }
    }

    private fun spawnParticle(kind: ParticleKind, x: Float, y: Float, vx: Float, vy: Float, size: Float, life: Float, r: Float, g: Float, b: Float) {
        if (particles.size >= MAX_PARTICLES) particles.removeAt(0)
        particles += Particle(kind, x, y, vx, vy, size, life, life, r, g, b)
    }

    private fun updateVfx(dt: Float) {
        particles.removeAll { p ->
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.vx *= 0.94f
            p.vy *= 0.94f
            p.life -= dt
            p.life <= 0f
        }
        shockwaves.removeAll { s -> s.life -= dt; s.life <= 0f }
        scorches.removeAll { s -> s.life -= dt; s.life <= 0f }
        treads.removeAll { t -> t.life -= dt; t.life <= 0f }
        lightningArcs.removeAll { l -> l.life -= dt; l.life <= 0f }
        muzzleFlashes.removeAll { m -> m.life -= dt; m.life <= 0f }
        floatingTexts.removeAll { f -> f.y += 28f * dt; f.life -= dt; f.life <= 0f }
    }

    private fun checkVictoryOrDefeat() {
        if (resultRecorded) return
        if (isLose && !map.isSandbox) {
            resultRecorded = true
            progressStore.recordMapAttempt(map.index, currentWave, 0, map.startingLives, victory = false)
            platform.onRunFinished(victory = false)
            audio.playSfx(SoundId.DEFEAT)
            return
        }
        if (!map.isSandbox && !isWaveActive && !isCountdownActive && currentWave >= map.waves.size && enemies.isEmpty() && lives > 0) {
            isWin = true
            resultRecorded = true
            progressStore.recordMapAttempt(map.index, currentWave, lives, map.startingLives, victory = true)
            platform.onRunFinished(victory = true)
            audio.playSfx(SoundId.VICTORY)
            platform.triggerHaptic(HapticKind.MEDIUM)
        }
    }

    // Player Actions
    fun findPadAt(wx: Float, wy: Float, maxRadius: Float = WorldMetrics.PAD_RADIUS + 14f): PadState? {
        return pads
            .filter { hypot((it.x - wx).toDouble(), (it.y - wy).toDouble()) <= maxRadius }
            .minByOrNull { hypot((it.x - wx).toDouble(), (it.y - wy).toDouble()) }
    }

    fun clearObstacle(padId: Int): Boolean {
        val pad = pads.firstOrNull { it.id == padId } ?: return false
        if (!pad.hasObstacle) return false
        val cost = pad.spec.clearCost
        if (!sandboxInfiniteCash && cash < cost) {
            audio.playSfx(SoundId.UI_DENY)
            return false
        }
        if (!sandboxInfiniteCash) cash -= cost
        pad.obstacleCleared = true
        repeat(10) {
            val ang = rng.nextFloat() * 6.283f
            val spd = 40f + rng.nextFloat() * 90f
            spawnParticle(ParticleKind.DEBRIS, pad.x, pad.y, cos(ang) * spd, sin(ang) * spd, 10f, 0.45f, 0.65f, 0.6f, 0.5f)
        }
        audio.playSfx(SoundId.PLACE)
        platform.triggerHaptic(HapticKind.LIGHT)
        return true
    }

    fun placeTower(padId: Int, towerId: TowerId): TowerEntity? {
        val pad = pads.firstOrNull { it.id == padId } ?: return null
        if (!pad.isFreeToBuild) {
            audio.playSfx(SoundId.UI_DENY)
            return null
        }
        val def = TowerCatalog.ALL.getValue(towerId)
        if (!sandboxInfiniteCash && cash < def.baseCost) {
            audio.playSfx(SoundId.UI_DENY)
            return null
        }
        if (!sandboxInfiniteCash) cash -= def.baseCost
        val tower = TowerEntity(
            id = nextEntityId++,
            padId = pad.id,
            x = pad.x,
            y = pad.y,
            isHighGround = pad.isHighGround,
            def = def
        )
        pad.tower = tower
        towers += tower
        updateRadarAurasAndStealth()
        shockwaves += ShockwaveRing(tower.x, tower.y, 65f, 0.25f, 0.25f, 0.45f, 0.9f, 1f)
        audio.playSfx(SoundId.PLACE)
        platform.triggerHaptic(HapticKind.LIGHT)
        return tower
    }

    fun upgradeTower(tower: TowerEntity, targetBranch: BranchId = BranchId.NONE): Boolean {
        val cost = tower.nextUpgradeCost(targetBranch) ?: return false
        if (!sandboxInfiniteCash && cash < cost) {
            audio.playSfx(SoundId.UI_DENY)
            return false
        }
        if (!sandboxInfiniteCash) cash -= cost
        tower.totalInvested += cost
        if (tower.tier < 3) {
            tower.tier++
        } else {
            tower.tier = 4
            tower.branch = if (targetBranch == tower.def.branchB.branch) tower.def.branchB.branch else tower.def.branchA.branch
        }
        updateRadarAurasAndStealth()
        shockwaves += ShockwaveRing(tower.x, tower.y, 82f, 0.30f, 0.30f, 1f, 0.85f, 0.3f)
        audio.playSfx(SoundId.UPGRADE)
        platform.triggerHaptic(HapticKind.MEDIUM)
        return true
    }

    fun sellTower(tower: TowerEntity): Int {
        val refund = tower.sellRefund()
        if (!sandboxInfiniteCash) cash += refund
        pads.firstOrNull { it.id == tower.padId }?.tower = null
        towers.remove(tower)
        mines.removeAll { it.sourceTower === tower }
        updateRadarAurasAndStealth()
        floatingTexts += FloatingText("+$refund$", tower.x, tower.y + 30f, 0.5f, 1f, 0.55f, 0.9f, 0.9f, 1.15f)
        audio.playSfx(SoundId.SELL)
        platform.triggerHaptic(HapticKind.LIGHT)
        return refund
    }

    fun cycleTargetPriority(tower: TowerEntity) {
        val all = TargetPriority.entries
        tower.priority = all[(all.indexOf(tower.priority) + 1) % all.size]
        audio.playSfx(SoundId.UI_CLICK)
    }

    fun nextWavePreview(): List<Pair<EnemyId, Int>> {
        if (map.isSandbox || currentWave >= map.waves.size) return emptyList()
        val next = map.waves[currentWave]
        return next.groups.groupBy { it.enemyId }.map { (id, list) -> id to list.sumOf { it.count } }
    }
}
