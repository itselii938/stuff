package com.eli.launcher.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.eli.launcher.LauncherViewModel

@Composable
fun LauncherApp(
    viewModel: LauncherViewModel,
    isDefaultLauncher: Boolean,
    isAccessibilityEnabled: Boolean,
    isNotificationAccessEnabled: Boolean,
    onRequestDefault: () -> Unit
) {
    // Settings is now its own dedicated mini-app ("settings"), so holding/double-tapping
    // empty space never opens a settings panel.
    MainLayout(
        viewModel = viewModel,
        onOpenSettings = {},
        modifier = Modifier.fillMaxSize()
    )
}
