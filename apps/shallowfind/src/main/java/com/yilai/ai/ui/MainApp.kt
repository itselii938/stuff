package com.yilai.ai

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yilai.ai.ui.AuthState
import com.yilai.ai.ui.ChatViewModel
import com.yilai.ai.ui.auth.LoginScreen
import com.yilai.ai.ui.chat.ChatScaffold
import com.yilai.ai.ui.settings.LocalModelsDialog
import com.yilai.ai.ui.settings.MeteredDownloadConfirmDialog

@Composable
fun MainApp(viewModel: ChatViewModel) {
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val guestTempMode by viewModel.guestTempMode.collectAsStateWithLifecycle()
    val isLocalMode by viewModel.isLocalMode.collectAsStateWithLifecycle()
    val showLocalModelsSheet by viewModel.showLocalModelsSheet.collectAsStateWithLifecycle()
    val pendingMeteredSpec by viewModel.pendingMeteredDownloadSpec.collectAsStateWithLifecycle()

    LaunchedEffect(authState, guestTempMode, isLocalMode) {
        if (authState == AuthState.SIGNED_IN || guestTempMode || isLocalMode) {
            viewModel.ensureConnected()
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        // Loads the main interface directly on the very first frame without an artificial loading splash,
        // resolving and connecting background details asynchronously.
        if (authState == AuthState.SIGNED_IN || guestTempMode || isLocalMode) {
            ChatScaffold(viewModel)
        } else {
            LoginScreen(viewModel)
        }
    }

    if (showLocalModelsSheet) {
        LocalModelsDialog(
            viewModel = viewModel,
            onDismiss = { viewModel.closeLocalModelsSheet() },
        )
    }

    pendingMeteredSpec?.let { spec ->
        MeteredDownloadConfirmDialog(
            spec = spec,
            onDismiss = { viewModel.dismissMeteredDownloadPrompt() },
            onConfirm = { downloadNow -> viewModel.confirmMeteredDownload(downloadNow) },
        )
    }
}
