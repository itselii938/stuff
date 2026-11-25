package com.blooket.td2.ui

import android.app.Application
import android.content.Context
import android.webkit.WebView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.blooket.td2.bridge.AutoPilotController
import com.blooket.td2.bridge.BlooketJsBridge
import com.blooket.td2.bridge.JsScripts
import com.blooket.td2.data.AgentDecision
import com.blooket.td2.data.BoardStateTracker
import com.blooket.td2.data.LiveGameState
import com.blooket.td2.neural.ActionDecoder
import com.blooket.td2.neural.NeuralAgent
import com.blooket.td2.neural.StateVectorEncoder
import com.blooket.td2.sync.CleanModelInfo
import com.blooket.td2.sync.ModelRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class CompanionViewModel(app: Application) : AndroidViewModel(app) {

    val modelRepository = ModelRepository(app)
    val boardTracker = BoardStateTracker()

    private var activeAgent: NeuralAgent? = null
    var webViewRef: WebView? = null

    private val prefs = app.getSharedPreferences("td2_prefs", Context.MODE_PRIVATE)

    private val _gameState = MutableStateFlow(LiveGameState())
    val gameState: StateFlow<LiveGameState> = _gameState.asStateFlow()

    private val _currentDecision = MutableStateFlow<AgentDecision?>(null)
    val currentDecision: StateFlow<AgentDecision?> = _currentDecision.asStateFlow()

    private val _isAutoPilot = MutableStateFlow(false)
    val isAutoPilot: StateFlow<Boolean> = _isAutoPilot.asStateFlow()

    private val _cleanModels = MutableStateFlow<List<CleanModelInfo>>(emptyList())
    val cleanModels: StateFlow<List<CleanModelInfo>> = _cleanModels.asStateFlow()

    private val _activeCleanModel = MutableStateFlow<CleanModelInfo?>(null)
    val activeCleanModel: StateFlow<CleanModelInfo?> = _activeCleanModel.asStateFlow()

    private val _showModelPicker = MutableStateFlow(false)
    val showModelPicker: StateFlow<Boolean> = _showModelPicker.asStateFlow()

    private val _showOnboarding = MutableStateFlow(false)
    val showOnboarding: StateFlow<Boolean> = _showOnboarding.asStateFlow()

    private val _currentUrl = MutableStateFlow(BlooketUrls.TARGET_SET_URL)
    val currentUrl: StateFlow<String> = _currentUrl.asStateFlow()

    private var detectedMapName = "Sunny Meadow"
    private var detectedDifficulty = "easy"

    private val autoPilotController = AutoPilotController(
        scope = viewModelScope,
        webViewProvider = { webViewRef },
        board = boardTracker
    )

    private var lastCoins = 50
    private var lastRound = 1

    val bridge = BlooketJsBridge(
        onStateReceived = { newState, hasQuestion, screenPhase ->
            viewModelScope.launch {
                handleGameStateUpdate(newState, hasQuestion, screenPhase)
            }
        },
        onMapDifficultyDetected = { map, diff ->
            viewModelScope.launch {
                handleMapDifficultyAutoDetected(map, diff)
            }
        }
    )

    init {
        loadModels()
        // Check if first run to show onboarding
        val hasSeenOnboarding = prefs.getBoolean("has_seen_onboarding", false)
        if (!hasSeenOnboarding) {
            _showOnboarding.value = true
        }
    }

    private fun loadModels() {
        val models = modelRepository.getCleanModels()
        _cleanModels.value = models

        // Default to Sunny Meadow Easy Champion
        val defaultModel = modelRepository.findBestModelFor("Sunny Meadow", "easy")
        defaultModel?.let { model ->
            val weights = modelRepository.loadWeightsFromFile(model.filename)
            if (weights != null) {
                activeAgent = NeuralAgent(weights)
                _activeCleanModel.value = model
                // Note: Keep in Standby mode until game actually starts!
            }
        }
    }

    fun selectModel(model: CleanModelInfo) {
        val weights = modelRepository.loadWeightsFromFile(model.filename)
        if (weights != null) {
            activeAgent = NeuralAgent(weights)
            _activeCleanModel.value = model
            if (_gameState.value.isActive) {
                recalculateDecision()
            }
        }
    }

    fun handleMapDifficultyAutoDetected(map: String, diff: String) {
        if (map.isNotBlank()) detectedMapName = map
        if (diff.isNotBlank()) detectedDifficulty = diff

        val bestModel = modelRepository.findBestModelFor(detectedMapName, detectedDifficulty)
        if (bestModel != null && bestModel.filename != _activeCleanModel.value?.filename) {
            selectModel(bestModel)
        }
    }

    private var hasAutoClickedSoloOnSet = false
    private var hasAutoSelectedTD2OnSolo = false

    fun onUrlChanged(newUrl: String) {
        _currentUrl.value = newUrl

        // If on the target set page, assist clicking Solo once
        if (newUrl.contains("/set/673fa4d838aa224990209ef7")) {
            if (!hasAutoClickedSoloOnSet) {
                hasAutoClickedSoloOnSet = true
                viewModelScope.launch {
                    kotlinx.coroutines.delay(800)
                    webViewRef?.evaluateJavascript(JsScripts.clickSoloButtonJs(), null)
                }
            }
        } else {
            hasAutoClickedSoloOnSet = false
        }

        // On Solo select page, assist selecting Tower Defense 2 once
        if (newUrl.contains("/solo")) {
            if (!hasAutoSelectedTD2OnSolo) {
                hasAutoSelectedTD2OnSolo = true
                viewModelScope.launch {
                    kotlinx.coroutines.delay(800)
                    webViewRef?.evaluateJavascript(JsScripts.clickTowerDefense2ModeJs(), null)
                }
            }
        } else {
            hasAutoSelectedTD2OnSolo = false
        }
    }

    fun loadUrl(url: String) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Main) {
            webViewRef?.loadUrl(url)
        }
    }

    fun launchTargetSet() {
        loadUrl(BlooketUrls.TARGET_SET_URL)
    }

    fun launchSoloTD2() {
        loadUrl(BlooketUrls.TARGET_SOLO_URL)
    }

    fun launchLogin() {
        loadUrl(BlooketUrls.LOGIN_URL)
    }

    fun setAutoPilot(enabled: Boolean) {
        _isAutoPilot.value = enabled
        if (enabled) {
            _currentDecision.value?.let { dec ->
                autoPilotController.executeDecision(dec, _gameState.value.canvasBounds)
            }
        }
    }

    fun openModelPicker() {
        _showModelPicker.value = true
    }

    fun closeModelPicker() {
        _showModelPicker.value = false
    }

    fun openOnboarding() {
        _showOnboarding.value = true
    }

    fun closeOnboarding() {
        _showOnboarding.value = false
        prefs.edit().putBoolean("has_seen_onboarding", true).apply()
    }

    fun manualActionDone() {
        val dec = _currentDecision.value ?: return
        when (dec) {
            is AgentDecision.Place -> {
                boardTracker.placeTower(dec.blookName, dec.row, dec.col, dec.targetingMode)
            }
            is AgentDecision.Upgrade -> {
                boardTracker.upgradeTowerAt(dec.row, dec.col)
            }
            is AgentDecision.ChangeTarget -> {
                boardTracker.setTargetingModeAt(dec.row, dec.col, dec.newTargetMode)
            }
            is AgentDecision.Sell -> {
                boardTracker.sellTowerAt(dec.row, dec.col)
            }
            else -> {}
        }
        recalculateDecision()
    }

    fun resetBoard() {
        boardTracker.clear()
        recalculateDecision()
    }

    fun canGoBack(): Boolean = webViewRef?.canGoBack() ?: false
    fun goBack() {
        webViewRef?.goBack()
    }

    fun setGameSpeed(speed: Float) {
        webViewRef?.evaluateJavascript(JsScripts.setSpeedMultiplierJs(speed), null)
    }

    private var wasGameActive = false

    private fun handleGameStateUpdate(newState: LiveGameState, hasQuestion: Boolean, screenPhase: String) {
        val newlyStarted = newState.isActive && !wasGameActive
        wasGameActive = newState.isActive

        if (newlyStarted) {
            // Fresh game started! Clear the board state tracker
            boardTracker.clear()
            lastCoins = newState.coins
            lastRound = newState.round
        }

        if (newState.round != lastRound) {
            lastRound = newState.round
        }

        // Auto coin delta tracking (skip if AutoPilot just updated boardTracker directly)
        val recentlyAutoMutated =
            (System.currentTimeMillis() - autoPilotController.lastAutoBoardMutationTime) < 2000L
        val coinDiff = lastCoins - newState.coins
        val currentDec = _currentDecision.value
        if (!recentlyAutoMutated && coinDiff > 0) {
            if (currentDec is AgentDecision.Place && coinDiff == currentDec.cost) {
                boardTracker.placeTower(currentDec.blookName, currentDec.row, currentDec.col, currentDec.targetingMode)
            } else if (currentDec is AgentDecision.Upgrade && coinDiff == currentDec.cost) {
                boardTracker.upgradeTowerAt(currentDec.row, currentDec.col)
            }
        }
        lastCoins = newState.coins

        _gameState.value = newState

        if (!newState.isActive) {
            _currentDecision.value = null
            return
        }

        if (_isAutoPilot.value && hasQuestion) {
            autoPilotController.onQuestionDetected()
        }

        recalculateDecision()

        if (_isAutoPilot.value && !hasQuestion) {
            _currentDecision.value?.let { dec ->
                autoPilotController.executeDecision(dec, newState.canvasBounds)
            }
        }
    }

    private fun recalculateDecision() {
        val agent = activeAgent
        val state = _gameState.value
        if (agent == null || !state.isActive || state.screenPhase != "IN_GAME") {
            _currentDecision.value = null
            return
        }
        val stateVec = StateVectorEncoder.encode(state, boardTracker)
        val outputs = agent.forward(stateVec)
        val decision = ActionDecoder.decodeDecision(outputs, state, boardTracker)
        _currentDecision.value = decision
    }
}
