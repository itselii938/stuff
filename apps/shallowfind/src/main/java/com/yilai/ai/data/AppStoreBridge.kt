package com.yilai.ai.data

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Small helper for opening the companion App Store / Play Store / Files.
 *
 * It deliberately has no update check, download or install path. ShallowFind
 * does not update itself; the Stuff beta channel handles that.
 */
object AppStoreBridge {
    const val SHALLOWFIND_PACKAGE = "com.yilai.ai"
    const val WORKER_PACKAGE = "com.yilai.ai.worker"
    const val APPSTORE_PACKAGE = "com.yilai.appstore"
    const val APPSTORE_LITE_PACKAGE = "com.yilai.appstore.lite"
    const val PLAY_STORE_PACKAGE = "com.android.vending"
    const val DEFAULT_BASE_URL = "https://ota-wogongzuo.cloud.run"

    data class StoreAvailability(
        val hasWorker: Boolean,
        val hasAppStore: Boolean,
        val hasAppStoreLite: Boolean,
        val hasPlayStore: Boolean,
    )

    fun normalizeBaseUrl(raw: String?): String {
        val cleaned = raw?.trim()?.trimEnd('/').orEmpty()
        if (cleaned.isEmpty()) return DEFAULT_BASE_URL
        if (cleaned.contains("ota.wogongzuo.dev", ignoreCase = true)) return DEFAULT_BASE_URL
        return cleaned
    }

    fun detectStores(context: Context): StoreAvailability = StoreAvailability(
        // Device control ships inside this app now, so the capability is always present.
        // Individual tools still report back when a permission has not been granted.
        hasWorker = true,
        hasAppStore = isPackageInstalled(context, APPSTORE_PACKAGE),
        hasAppStoreLite = isPackageInstalled(context, APPSTORE_LITE_PACKAGE),
        hasPlayStore = isPackageInstalled(context, PLAY_STORE_PACKAGE),
    )

    fun isPackageInstalled(context: Context, packageName: String): Boolean =
        runCatching { context.packageManager.getPackageInfo(packageName, 0) }.isSuccess

    fun openPackage(context: Context, packageName: String): Boolean {
        val launch = context.packageManager.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return false
        return runCatching { context.startActivity(launch) }.isSuccess
    }

    fun openPlayStoreForApp(context: Context, packageName: String = SHALLOWFIND_PACKAGE): Boolean {
        val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(marketIntent) }.isSuccess) return true
        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$packageName")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(webIntent) }.isSuccess
    }

    fun openFilesApp(context: Context): Boolean {
        val candidates = listOf(
            Intent(DownloadManager.ACTION_VIEW_DOWNLOADS),
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_FILES),
            Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"),
        )
        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent) }.isSuccess) return true
        }
        return false
    }
}
