package com.yilai.minios.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.yilai.minios.LauncherViewModel

@Composable
fun LauncherApp(
    viewModel: LauncherViewModel,
    isDefaultLauncher: Boolean,
    isAccessibilityEnabled: Boolean,
    isNotificationAccessEnabled: Boolean,
    onRequestDefault: () -> Unit,
    homeNonce: Int = 0
) {
    // Settings is now its own dedicated mini-app ("settings"), so holding/double-tapping
    // empty space never opens a settings panel.
    MainLayout(
        viewModel = viewModel,
        onOpenSettings = {},
        modifier = Modifier.fillMaxSize(),
        homeNonce = homeNonce
    )
}
