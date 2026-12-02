package com.eli.launcher.model

import android.content.ComponentName
import android.net.Uri
import android.os.UserHandle
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntOffset

@Immutable
data class AppInfo(
    val label: String,
    val packageName: String,
    val appId: String = packageName,
    val uniqueKey: String = appId,
    val componentName: ComponentName? = null,
    val userHandle: UserHandle? = null,
    val isWorkProfile: Boolean = false,
    val iconBitmap: ImageBitmap? = null,
    val notificationCount: Int = 0,
    val isUninstallable: Boolean = true,
    val homeScreenPos: IntOffset? = null,
    val homeScreenPage: Int = 0
)

@Immutable
data class FileSearchResult(
    val displayName: String,
    val uri: Uri,
    val mimeType: String?
)
