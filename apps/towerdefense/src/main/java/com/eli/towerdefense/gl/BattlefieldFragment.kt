package com.eli.towerdefense.gl

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration
import com.badlogic.gdx.backends.android.AndroidFragmentApplication
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.utils.viewport.ExtendViewport
import com.eli.towerdefense.AndroidPlatformBridge
import com.eli.towerdefense.core.audio.BgmMode
import com.eli.towerdefense.core.audio.LibGdxAudioController
import com.eli.towerdefense.core.audio.SoundId
import com.eli.towerdefense.core.model.BranchId
import com.eli.towerdefense.core.model.GameSettings
import com.eli.towerdefense.core.model.GdxPreferencesStore
import com.eli.towerdefense.core.model.MapCatalog
import com.eli.towerdefense.core.model.ObstacleKind
import com.eli.towerdefense.core.model.TargetPriority
import com.eli.towerdefense.core.model.TowerId
import com.eli.towerdefense.core.model.WorldMetrics
import com.eli.towerdefense.core.platform.NoOpPlatformBridge
import com.eli.towerdefense.core.platform.PlatformBridge
import com.eli.towerdefense.core.render.AssetBank
import com.eli.towerdefense.core.render.WorldRenderer
import com.eli.towerdefense.core.sim.PadState
import com.eli.towerdefense.core.sim.SimulationWorld
import com.eli.towerdefense.core.sim.TowerEntity
import com.eli.towerdefense.domain.BattleCommand
import com.eli.towerdefense.domain.BattleHudSnapshot
import com.eli.towerdefense.domain.SelectedObstacleSnapshot
import com.eli.towerdefense.domain.SelectedTowerSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import space.earlygrey.shapedrawer.ShapeDrawer
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.hypot
import kotlin.random.Random

object BattlefieldSession {
    private val _hudState = MutableStateFlow(BattleHudSnapshot())
    val hudState: StateFlow<BattleHudSnapshot> = _hudState.asStateFlow()

    val commands = ConcurrentLinkedQueue<BattleCommand>()

    @Volatile
    var requestedMapIndex: Int = 0

    @Volatile
    var settings: GameSettings = GameSettings()

    @Volatile
    var platformBridge: PlatformBridge = NoOpPlatformBridge

    fun attachBridge(bridge: AndroidPlatformBridge) {
        platformBridge = bridge
        bridge.setPanicButtonEnabled(settings.panicButtonEnabled)
    }

    fun send(command: BattleCommand) {
        commands.offer(command)
    }

    internal fun publish(snapshot: BattleHudSnapshot) {
        _hudState.value = snapshot
    }
}

class BattlefieldFragment : AndroidFragmentApplication() {
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val config = AndroidApplicationConfiguration().apply {
            useAccelerometer = false
            useCompass = false
            useGyroscope = false
            useImmersiveMode = false
            useWakelock = true
            numSamples = 2
        }
        return initializeForView(BattlefieldAdapter(), config)
    }
}

private class BattlefieldAdapter : ApplicationAdapter() {
    private lateinit var camera: OrthographicCamera
    private lateinit var viewport: ExtendViewport
    private lateinit var assets: AssetBank
    private lateinit var batch: SpriteBatch
    private lateinit var shapeDrawer: ShapeDrawer
    private lateinit var audio: LibGdxAudioController
    private lateinit var progressStore: GdxPreferencesStore
    private lateinit var renderer: WorldRenderer
    private lateinit var world: SimulationWorld

    private var speedMultiplier = 1
    private var selectedTower: TowerEntity? = null
    private var selectedObstaclePad: PadState? = null
    private var placementTowerId: TowerId? = null
    private var ghostX = 0f
    private var ghostY = 0f
    private var ghostPad: PadState? = null
    private var ghostActive = false
    private var hudSyncTimer = 0f
    private val touchVec = Vector2()

    override fun create() {
        progressStore = GdxPreferencesStore()
        BattlefieldSession.settings = progressStore.loadSettings()
        BattlefieldSession.platformBridge.setPanicButtonEnabled(BattlefieldSession.settings.panicButtonEnabled)

        camera = OrthographicCamera()
        viewport = ExtendViewport(WorldMetrics.PLAYABLE_WIDTH, WorldMetrics.PLAYABLE_HEIGHT, camera)
        camera.position.set(WorldMetrics.PLAYABLE_WIDTH * 0.5f, WorldMetrics.PLAYABLE_HEIGHT * 0.5f, 0f)
        camera.update()

        assets = AssetBank()
        batch = SpriteBatch()
        shapeDrawer = assets.createShapeDrawer(batch)
        audio = LibGdxAudioController(
            BattlefieldSession.settings.sfxVolume,
            BattlefieldSession.settings.musicVolume
        ).apply {
            loadAll()
            setBgmMode(BgmMode.PREP)
        }
        renderer = WorldRenderer(assets)
        loadMap(BattlefieldSession.requestedMapIndex)

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if (pointer != 0) return false
                unproject(screenX, screenY)
                if (placementTowerId != null) {
                    updateGhost(touchVec.x, touchVec.y)
                    return true
                }
                handleFieldTap(touchVec.x, touchVec.y)
                publishSnapshot()
                return true
            }

            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                if (pointer != 0 || placementTowerId == null) return false
                unproject(screenX, screenY)
                updateGhost(touchVec.x, touchVec.y)
                return true
            }

            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if (pointer != 0 || placementTowerId == null) return false
                unproject(screenX, screenY)
                updateGhost(touchVec.x, touchVec.y)
                val pad = ghostPad
                val tId = placementTowerId
                if (pad != null && pad.isFreeToBuild && tId != null) {
                    val placed = world.placeTower(pad.id, tId)
                    if (placed != null) {
                        selectedTower = placed
                        selectedObstaclePad = null
                        placementTowerId = null
                    }
                }
                ghostActive = false
                ghostPad = null
                publishSnapshot()
                return true
            }
        }
    }

    private fun loadMap(mapIndex: Int) {
        val mapDef = MapCatalog.MAPS.firstOrNull { it.index == mapIndex } ?: MapCatalog.MAPS.first()
        world = SimulationWorld(
            map = mapDef,
            progressStore = progressStore,
            audio = audio,
            platform = BattlefieldSession.platformBridge,
            autoStartWaves = BattlefieldSession.settings.autoStartWaves
        )
        selectedTower = null
        selectedObstaclePad = null
        placementTowerId = null
        speedMultiplier = 1
        audio.setBgmMode(BgmMode.PREP)
        publishSnapshot()
    }

    private fun unproject(screenX: Int, screenY: Int) {
        touchVec.set(screenX.toFloat(), screenY.toFloat())
        viewport.unproject(touchVec)
    }

    private fun updateGhost(wx: Float, wy: Float) {
        ghostX = wx
        ghostY = wy
        ghostActive = true
        ghostPad = findNearestPad(wx, wy, 72f)
    }

    private fun findNearestPad(wx: Float, wy: Float, maxDist: Float): PadState? =
        world.pads
            .map { it to hypot((it.x - wx).toDouble(), (it.y - wy).toDouble()).toFloat() }
            .filter { it.second <= maxDist }
            .minByOrNull { it.second }
            ?.first

    private fun handleFieldTap(wx: Float, wy: Float) {
        val pad = findNearestPad(wx, wy, 64f)
        if (pad == null) {
            selectedTower = null
            selectedObstaclePad = null
            return
        }
        val tower = pad.tower
        if (tower != null) {
            selectedTower = tower
            selectedObstaclePad = null
            audio.playSfx(SoundId.UI_CLICK, 0.45f)
            return
        }
        if (pad.hasObstacle) {
            selectedObstaclePad = pad
            selectedTower = null
            audio.playSfx(SoundId.UI_CLICK, 0.45f)
            return
        }
        selectedTower = null
        selectedObstaclePad = null
    }

    private fun drainCommands() {
        while (true) {
            val cmd = BattlefieldSession.commands.poll() ?: break
            when (cmd) {
                is BattleCommand.LoadMap -> loadMap(cmd.mapIndex)
                BattleCommand.RestartMap -> loadMap(world.map.index)
                BattleCommand.StartOrCallWave -> {
                    if (!world.isPaused && !world.isWin && !world.isLose) {
                        world.startNextWave(earlyCall = world.isCountdownActive)
                    }
                }
                BattleCommand.ToggleSpeed -> {
                    speedMultiplier = if (speedMultiplier == 1) 2 else 1
                }
                is BattleCommand.SetPaused -> {
                    world.isPaused = cmd.paused
                }
                is BattleCommand.SelectPlacement -> {
                    placementTowerId = if (placementTowerId == cmd.towerId) null else cmd.towerId
                    selectedTower = null
                    selectedObstaclePad = null
                }
                BattleCommand.ClearSelection -> {
                    placementTowerId = null
                    selectedTower = null
                    selectedObstaclePad = null
                }
                BattleCommand.CyclePriority -> {
                    selectedTower?.let { t ->
                        val all = TargetPriority.entries
                        t.priority = all[(t.priority.ordinal + 1) % all.size]
                        audio.playSfx(SoundId.UI_CLICK, 0.45f)
                    }
                }
                is BattleCommand.UpgradeSelected -> {
                    selectedTower?.let { t ->
                        if (!world.upgradeTower(t, cmd.branch)) {
                            audio.playSfx(SoundId.UI_DENY, 0.6f)
                        }
                    }
                }
                BattleCommand.SellSelected -> {
                    selectedTower?.let { t ->
                        world.sellTower(t)
                        selectedTower = null
                    }
                }
                BattleCommand.ClearSelectedObstacle -> {
                    selectedObstaclePad?.let { pad ->
                        if (world.clearObstacle(pad.id)) {
                            selectedObstaclePad = null
                        } else {
                            audio.playSfx(SoundId.UI_DENY, 0.6f)
                        }
                    }
                }
                is BattleCommand.SpawnSandboxEnemy -> {
                    if (world.map.isSandbox) {
                        world.sandboxEnemyId = cmd.enemyId
                        world.sandboxSpawnCount = cmd.count.coerceAtLeast(1)
                        world.sandboxSpawnGapSec = cmd.interval.coerceAtLeast(0.1f)
                        world.startNextWave(earlyCall = false)
                    }
                }
                BattleCommand.ToggleSandboxCash -> {
                    if (world.map.isSandbox) {
                        world.sandboxInfiniteCash = !world.sandboxInfiniteCash
                    }
                }
            }
            publishSnapshot()
        }
    }

    override fun render() {
        drainCommands()
        val rawDt = Gdx.graphics.deltaTime.coerceAtMost(0.05f)
        val simDt = if (world.isPaused || world.isWin || world.isLose) 0f else rawDt * speedMultiplier
        if (simDt > 0f) {
            world.update(simDt)
        }

        val currentBgm = when {
            world.enemies.any { it.def.isBoss } -> BgmMode.BOSS
            world.isWaveActive -> BgmMode.COMBAT
            else -> BgmMode.PREP
        }
        audio.setBgmMode(currentBgm)

        Gdx.gl.glClearColor(0.06f, 0.08f, 0.11f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)

        val shake = world.screenShake
        if (shake > 0.1f) {
            camera.position.set(
                WorldMetrics.PLAYABLE_WIDTH * 0.5f + (Random.nextFloat() * 2f - 1f) * shake,
                WorldMetrics.PLAYABLE_HEIGHT * 0.5f + (Random.nextFloat() * 2f - 1f) * shake,
                0f
            )
        } else {
            camera.position.set(WorldMetrics.PLAYABLE_WIDTH * 0.5f, WorldMetrics.PLAYABLE_HEIGHT * 0.5f, 0f)
        }
        camera.update()
        batch.projectionMatrix = camera.combined

        batch.begin()
        renderer.render(
            batch, shapeDrawer, world,
            selectedTower, selectedObstaclePad,
            placementTowerId, ghostX, ghostY, ghostPad, ghostActive
        )
        batch.end()

        hudSyncTimer += rawDt
        if (hudSyncTimer >= 0.06f) {
            hudSyncTimer = 0f
            publishSnapshot()
        }
    }

    private fun publishSnapshot() {
        val towerSnap = selectedTower?.let { t ->
            val canStd = t.tier in 1..2
            val stdCost = if (canStd) t.nextUpgradeCost(BranchId.NONE) else null
            val canBranch = t.tier == 3
            val brA = if (canBranch) t.def.branchA.branch else null
            val brB = if (canBranch) t.def.branchB.branch else null
            SelectedTowerSnapshot(
                towerEntityId = t.id,
                towerId = t.def.id,
                displayName = if (t.branch != BranchId.NONE) t.branch.displayName else t.def.id.displayName,
                tier = t.tier,
                branch = t.branch,
                priority = t.priority,
                kills = t.kills,
                sellRefund = t.sellRefund(),
                canUpgradeStandard = canStd,
                standardUpgradeCost = stdCost,
                branchA = brA,
                branchACost = brA?.let { t.nextUpgradeCost(it) },
                branchB = brB,
                branchBCost = brB?.let { t.nextUpgradeCost(it) }
            )
        }
        val obsSnap = selectedObstaclePad?.let { p ->
            val kind = p.spec.obstacleKind ?: ObstacleKind.ROCK
            SelectedObstacleSnapshot(p.id, kind, p.spec.clearCost)
        }
        val stars = if (!world.isWin) 0 else when {
            world.lives >= world.map.startingLives -> 3
            world.lives >= world.map.startingLives / 2 -> 2
            else -> 1
        }
        BattlefieldSession.publish(
            BattleHudSnapshot(
                mapIndex = world.map.index,
                mapName = world.map.name,
                isSandbox = world.map.isSandbox,
                lives = world.lives,
                startingLives = world.map.startingLives,
                cash = world.cash,
                currentWave = world.currentWave,
                totalWaves = world.map.waves.size,
                isWaveActive = world.isWaveActive,
                isCountdownActive = world.isCountdownActive,
                countdownTimer = world.countdownTimer,
                speedMultiplier = speedMultiplier,
                isPaused = world.isPaused,
                isWin = world.isWin,
                isLose = world.isLose,
                earnedStars = stars,
                totalKills = world.totalKills,
                placementTowerId = placementTowerId,
                selectedTower = towerSnap,
                selectedObstacle = obsSnap,
                sandboxInfiniteCash = world.sandboxInfiniteCash
            )
        )
    }

    override fun resize(width: Int, height: Int) {
        viewport.update(width, height, true)
        camera.position.set(WorldMetrics.PLAYABLE_WIDTH * 0.5f, WorldMetrics.PLAYABLE_HEIGHT * 0.5f, 0f)
        camera.update()
    }

    override fun dispose() {
        runCatching { batch.dispose() }
        runCatching { assets.dispose() }
        runCatching { audio.dispose() }
    }
}
