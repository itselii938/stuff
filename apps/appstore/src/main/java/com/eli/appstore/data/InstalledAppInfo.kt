package com.eli.appstore.data

import android.content.pm.PackageInfo

data class InstalledAppInfo(
    val packageInfo: PackageInfo,
    val label: String,
    val isEnabled: Boolean,
    val isHidden: Boolean,
    val isSuspended: Boolean,
    val isAutomatedKillActive: Boolean
)
