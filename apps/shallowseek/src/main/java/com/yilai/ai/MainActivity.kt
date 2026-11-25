package com.yilai.ai

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.yilai.ai.data.StepCounter
import com.yilai.ai.ui.AuthState
import com.yilai.ai.ui.ChatViewModel
import com.yilai.ai.ui.auth.LoginScreen
import com.yilai.ai.ui.chat.ChatScaffold
import com.yilai.ai.ui.settings.LocalModelsDialog
import com.yilai.ai.ui.settings.MeteredDownloadConfirmDialog
import com.yilai.ai.ui.theme.AITheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

import kotlin.time.Duration.Companion.milliseconds

open class MainActivity : ComponentActivity() {

    private val chatViewModel: ChatViewModel by viewModels()

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { permissions ->
        if (permissions.values.all { it }) {
            chatViewModel.ensureConnected()
        } else {
            Toast.makeText(this, "Bluetooth permissions are required to connect", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleAssistIntent(intent)
        checkAndRequestPermissions()

        // Cache step count readings asynchronously after first frame renders
        lifecycleScope.launch(Dispatchers.Default) {
            delay(1500.milliseconds)
            StepCounter.start(applicationContext)
        }

        setContent {
            AITheme {
                MainApp(chatViewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAssistIntent(intent)
    }

    private fun handleAssistIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action
        if (action == Intent.ACTION_ASSIST || action == Intent.ACTION_VOICE_COMMAND) {
            chatViewModel.assistantMode = true
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        chatViewModel.onTrimMemory(level)
    }

    private fun checkAndRequestPermissions() {
        if (chatViewModel.getCachedTransport() != "ble") {
            chatViewModel.ensureConnected()
            return
        }
        val perms = listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        val toRequest = perms.filter {
            !com.yilai.stuff.core.StuffPermissionBroker.hasEffectivePermission(this, "shallowseek", it)
        }
        if (toRequest.isNotEmpty()) {
            com.yilai.stuff.core.requestStuffPermissionsDialog(
                activity = this,
                miniAppId = "shallowseek",
                permissions = toRequest.toTypedArray(),
                requestCode = 9004,
                onGranted = { chatViewModel.ensureConnected() },
                onDenied = { Toast.makeText(this, "Bluetooth permissions are required to connect", Toast.LENGTH_LONG).show() }
            )
        } else {
            chatViewModel.ensureConnected()
        }
    }
}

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
