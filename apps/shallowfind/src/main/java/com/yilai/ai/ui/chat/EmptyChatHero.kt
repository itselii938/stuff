package com.yilai.ai.ui.chat

import androidx.compose.foundation.layout.fillMaxWidth
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffStateView
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.yilai.ai.bluetooth.LMStudioBleClient

@Composable
fun EmptyChatHero(
    connectionState: LMStudioBleClient.ConnectionStatus,
    modifier: Modifier = Modifier,
    isTempChat: Boolean = false,
    textingMode: Boolean = false,
    greeting: String = "Start a chat.",
    needsLocalModel: Boolean = false,
    onOpenSettings: () -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {

        Spacer(Modifier.height(14.dp))

        Text(
            text = when {
                needsLocalModel -> "No local model yet."
                isTempChat -> "Temporary Chat"
                else -> greeting
            },
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )

        if (needsLocalModel) {
            StuffStateView(
                state = StuffScreenState.Empty(
                    glyph = Icons.Rounded.Memory,
                    message = "Add a model in Settings to chat on this device. Audio dictation is already installed.",
                    actionLabel = "Open model settings",
                    onAction = onOpenSettings,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(Modifier.height(6.dp))

    }
}
