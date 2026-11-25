package com.eli.screentime.data.usage

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import android.view.inputmethod.InputMethodManager
import com.eli.screentime.data.db.InstalledApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Discovers user-launchable installed apps (including real system apps like YouTube, Chrome,
 * Samsung Internet), dynamically resolves active home launchers & keyboards to exclude,
 * and caches app labels + scaled Bitmaps off the main thread.
 */
class InstalledAppsProvider(private val context: Context) {

    private val pm: PackageManager = context.packageManager
    private val labelCache = LruCache<String, String>(250)
    private val iconCache = LruCache<String, Bitmap>(120)

    @Volatile
    private var cachedInstalledApps: List<InstalledApp>? = null

    @Volatile
    private var cachedLauncherPackages: Set<String>? = null

    fun invalidateCache() {
        cachedInstalledApps = null
        cachedLauncherPackages = null
    }

    /**
     * Packages that represent OS chrome/navigation rather than user apps:
     * all installed home launchers (including Samsung One UI Home), SystemUI, IME keyboards, and self.
     */
    fun getNonCountablePackages(): Set<String> {
        val result = mutableSetOf(
            context.packageName,
            "com.android.systemui",
            "android",
            "com.google.android.gms",
            "com.google.android.permissioncontroller",
            "com.android.permissioncontroller",
            "com.samsung.android.lool",
            "com.samsung.android.app.cocktailbarservice" // Samsung Edge panel
        )
        result.addAll(getLauncherPackages())
        result.addAll(getKeyboardPackages())
        return result
    }

    fun getLauncherPackages(): Set<String> {
        cachedLauncherPackages?.let { return it }
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = runCatching {
            pm.queryIntentActivities(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
        }.getOrDefault(emptyList())
        val pkgs = resolved.mapNotNull { it.activityInfo?.packageName }.toMutableSet()
        // Common fallback launchers in case query returns only active default
        pkgs.add("com.sec.android.app.launcher")
        pkgs.add("com.google.android.apps.nexuslauncher")
        pkgs.add("com.android.launcher3")
        cachedLauncherPackages = pkgs
        return pkgs
    }

    private fun getKeyboardPackages(): Set<String> {
        return runCatching {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.enabledInputMethodList?.map { it.packageName }?.toSet().orEmpty()
        }.getOrDefault(emptySet())
    }

    suspend fun getLaunchableApps(forceRefresh: Boolean = false): List<InstalledApp> = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            cachedInstalledApps?.let { return@withContext it }
        }
        val nonCountable = getNonCountablePackages()
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = runCatching {
            pm.queryIntentActivities(mainIntent, 0)
        }.getOrDefault(emptyList())

        val seen = HashSet<String>()
        val list = mutableListOf<InstalledApp>()
        for (ri in activities) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg in nonCountable || !seen.add(pkg)) continue
            val appInfo = ri.activityInfo.applicationInfo
            val label = getAppLabel(pkg, appInfo)
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            list.add(InstalledApp(packageName = pkg, label = label, isSystemApp = isSystem))
        }
        val sorted = list.sortedBy { it.label.lowercase() }
        cachedInstalledApps = sorted
        sorted
    }

    fun getAppLabel(packageName: String, appInfo: ApplicationInfo? = null): String {
        labelCache.get(packageName)?.let { return it }
        val label = runCatching {
            val info = appInfo ?: pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info).toString().ifBlank { packageName }
        }.getOrDefault(packageName)
        labelCache.put(packageName, label)
        return label
    }

    fun getCachedIconBitmap(packageName: String): Bitmap? = iconCache.get(packageName)

    suspend fun loadIconBitmap(packageName: String, sizePx: Int = 96): Bitmap? = withContext(Dispatchers.IO) {
        iconCache.get(packageName)?.let { return@withContext it }
        val bmp = runCatching {
            val drawable = pm.getApplicationIcon(packageName)
            drawableToBitmap(drawable, sizePx)
        }.getOrNull()
        if (bmp != null) {
            iconCache.put(packageName, bmp)
        }
        bmp
    }

    fun loadIconBitmapSync(packageName: String, sizePx: Int = 96): Bitmap? {
        iconCache.get(packageName)?.let { return it }
        val bmp = runCatching {
            val drawable = pm.getApplicationIcon(packageName)
            drawableToBitmap(drawable, sizePx)
        }.getOrNull()
        if (bmp != null) iconCache.put(packageName, bmp)
        return bmp
    }

    private fun drawableToBitmap(drawable: Drawable, targetSize: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            val b = drawable.bitmap
            if (b.width <= targetSize * 2 && b.height <= targetSize * 2) return b
            return Bitmap.createScaledBitmap(b, targetSize, targetSize, true)
        }
        val width = drawable.intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(targetSize) ?: targetSize
        val height = drawable.intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(targetSize) ?: targetSize
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }
}
