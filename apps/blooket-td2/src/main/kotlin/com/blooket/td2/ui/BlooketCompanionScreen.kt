package com.blooket.td2.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

@Composable
fun BlooketCompanionScreen(
    viewModel: CompanionViewModel,
    modifier: Modifier = Modifier
) {
    val gameState by viewModel.gameState.collectAsState()
    val decision by viewModel.currentDecision.collectAsState()
    val isAutoPilot by viewModel.isAutoPilot.collectAsState()
    val activeModel by viewModel.activeCleanModel.collectAsState()
    val cleanModels by viewModel.cleanModels.collectAsState()
    val showModelPicker by viewModel.showModelPicker.collectAsState()
    val showOnboarding by viewModel.showOnboarding.collectAsState()

    BackHandler(enabled = viewModel.canGoBack()) {
        viewModel.goBack()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0B0E14))
            .safeDrawingPadding()
    ) {
        // Layer 1: Live Game WebView (Full screen, login & set support)
        BlooketWebView(
            initialUrl = BlooketUrls.TARGET_SET_URL,
            bridge = viewModel.bridge,
            onUrlChanged = { viewModel.onUrlChanged(it) },
            onWebViewCreated = { wv ->
                viewModel.webViewRef = wv
            },
            modifier = Modifier.fillMaxSize()
        )

        // Layer 2: Transparent Neon Canvas (Highlights target tile without blocking touches)
        if (gameState.isActive && gameState.canvasBounds != null) {
            HudOverlayCanvas(
                decision = decision,
                bounds = gameState.canvasBounds,
                showGridMesh = false,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Layer 3: Ultra-Compact Docked Gamer HUD (Does NOT block shop or buttons)
        FloatingCompanionHud(
            gameState = gameState,
            decision = decision,
            activeModel = activeModel,
            isAutoPilot = isAutoPilot,
            onToggleAutoPilot = { viewModel.setAutoPilot(it) },
            onOpenModelPicker = { viewModel.openModelPicker() },
            onOpenOnboarding = { viewModel.openOnboarding() },
            onLaunchTargetSet = { viewModel.launchTargetSet() },
            onLaunchSoloTD2 = { viewModel.launchSoloTD2() },
            onManualDoneClicked = { viewModel.manualActionDone() },
            onResetBoardClicked = { viewModel.resetBoard() },
            onSpeedMultiplierClicked = { viewModel.setGameSpeed(it) },
            modifier = Modifier.align(Alignment.TopEnd)
        )

        // Dialog 1: Custom Cyberpunk Model Selection Modal (Replaces OS default menu)
        if (showModelPicker) {
            ModelSelectionDialog(
                models = cleanModels,
                currentFilename = activeModel?.filename ?: "",
                onModelSelected = { viewModel.selectModel(it) },
                onDismiss = { viewModel.closeModelPicker() }
            )
        }

        // Dialog 2: Onboarding & Setup Walkthrough
        if (showOnboarding) {
            OnboardingDialog(
                onLaunchTargetSet = { viewModel.launchTargetSet() },
                onDismiss = { viewModel.closeOnboarding() }
            )
        }
    }
}
