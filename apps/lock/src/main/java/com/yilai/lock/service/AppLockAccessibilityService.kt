package com.yilai.lock.service

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import com.yilai.lock.data.LockPreferences
import com.yilai.lock.data.UnlockSessionManager
import com.yilai.lock.ui.lock.LockActivity
import com.yilai.lock.ui.lock.LockUiRegistry
import com.yilai.lock.ui.lock.PopupLockActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AppLockAccessibilityService : AccessibilityService() {

    private lateinit var preferences: LockPreferences
    private var screenReceiver: BroadcastReceiver? = null
    private var cachedImePackages: Set<String> = emptySet()
    private var lastImeRefreshElapsedMs: Long = 0L
    private var lastConfigRevision: Long = -1L
    private val mainHandler = Handler(Looper.getMainLooper())
    private val dismissedPopupPromptPackages = LinkedHashSet<String>()

    private data class AppWindowSnapshot(
        val windowId: Int,
        val packageName: String,
        val bounds: Rect,
        val isFocused: Boolean,
        val isPopupOrMultiWindow: Boolean
    )

    override fun onServiceConnected() {
        super.onServiceConnected()
        preferences = LockPreferences.getInstance(this)
        lastConfigRevision = preferences.revision.value
        activeInstance = this
        _isRunning.value = true
        publishRunningStatus(this, true)
        refreshImePackages(force = true)
        registerScreenReceiver()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val eventType = event.eventType
        if (eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            eventType != AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) {
            return
        }

        if (!::preferences.isInitialized) {
            preferences = LockPreferences.getInstance(this)
            lastConfigRevision = preferences.revision.value
        }
        preferences.reloadIfChanged()
        syncConfigRevision()

        if (!preferences.isLockerEnabled.value) {
            dismissedPopupPromptPackages.clear()
            OverlayShieldManager.hideAll()
            return
        }

        // Never track foreground apps (e.g. showWhenLocked media controls like Samsung Music)
        // or launch lock screens while the device is locked or asleep.
        if (isDeviceLockedOrAsleep()) {
            OverlayShieldManager.hideAll()
            return
        }

        val appWindows = captureApplicationWindows()
        evaluateWindows(
            appWindows = appWindows,
            eventPackage = if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                event.packageName?.toString()?.takeIf { it.isNotBlank() }
            } else {
                null
            },
            eventWindowId = if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                event.windowId
            } else {
                -1
            },
            eventType = eventType
        )
    }

    override fun onInterrupt() {
        OverlayShieldManager.hideAll()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun evaluateWindows(
        appWindows: List<AppWindowSnapshot>,
        eventPackage: String?,
        eventWindowId: Int,
        eventType: Int
    ) {
        val lockedPackages = preferences.lockedPackages.value
        val graceMs = preferences.relockMode.value.graceMs

        // Ignore noisy system overlays from the Stuff lock UI while it is starting/active,
        // while keeping bounded shields synced to any moved/resized locked pop-ups underneath.
        val externalWindows = appWindows.filterNot { isIgnoredPackage(it.packageName) }
        val nonLockVisiblePackages = externalWindows
            .map { it.packageName }
            .filterNot { it == packageName && UnlockSessionManager.isLockUiStartingOrActive() }
            .toSet()

        // Once a pop-up app is closed or dismissed, allow it to auto-prompt on next open.
        dismissedPopupPromptPackages.retainAll(nonLockVisiblePackages)

        syncLockedPopupShields(externalWindows, lockedPackages)

        val lockUiActive = UnlockSessionManager.isLockUiStartingOrActive()
        val focusedSnapshot = externalWindows.firstOrNull { it.isFocused }

        val targetSnapshot = when {
            focusedSnapshot != null &&
                !(focusedSnapshot.packageName == packageName && lockUiActive) -> focusedSnapshot
            eventPackage != null && !isIgnoredPackage(eventPackage) -> {
                externalWindows.firstOrNull {
                    (eventWindowId != -1 && it.windowId == eventWindowId) ||
                        it.packageName == eventPackage
                }
            }
            else -> null
        }

        val focusedPackageForTracking = targetSnapshot?.packageName ?: eventPackage?.takeIf {
            !isIgnoredPackage(it)
        }

        if (focusedPackageForTracking == packageName && lockUiActive) {
            return
        }

        if (!lockUiActive && (nonLockVisiblePackages.isNotEmpty() || focusedPackageForTracking != null)) {
            if (focusedPackageForTracking == packageName) {
                UnlockSessionManager.syncVisiblePackages(
                    visiblePackages = nonLockVisiblePackages,
                    focusedPackage = packageName,
                    graceMs = graceMs
                )
            } else if (focusedPackageForTracking != null) {
                // Only count non-lock event as a real app switch when it corresponds to an app window.
                val isRealAppWindow = targetSnapshot != null ||
                    focusedPackageForTracking == UnlockSessionManager.lastForegroundPackage() ||
                    eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                if (isRealAppWindow) {
                    UnlockSessionManager.syncVisiblePackages(
                        visiblePackages = nonLockVisiblePackages + focusedPackageForTracking,
                        focusedPackage = focusedPackageForTracking,
                        graceMs = graceMs
                    )
                } else {
                    UnlockSessionManager.syncVisiblePackages(
                        visiblePackages = nonLockVisiblePackages,
                        focusedPackage = focusedSnapshot?.packageName,
                        graceMs = graceMs
                    )
                }
            } else {
                UnlockSessionManager.syncVisiblePackages(
                    visiblePackages = nonLockVisiblePackages,
                    focusedPackage = null,
                    graceMs = graceMs
                )
            }
        }

        if (lockUiActive) return

        // Check newly opened/focused locked pop-up or full-screen app.
        val candidate = when {
            targetSnapshot != null &&
                targetSnapshot.packageName != packageName &&
                targetSnapshot.packageName in lockedPackages -> targetSnapshot
            else -> externalWindows.firstOrNull {
                it.packageName != packageName &&
                    it.packageName in lockedPackages &&
                    it.isPopupOrMultiWindow &&
                    !UnlockSessionManager.isUnlocked(it.packageName) &&
                    it.packageName !in dismissedPopupPromptPackages
            }
        }

        if (candidate != null) {
            val pkg = candidate.packageName
            if (UnlockSessionManager.isUnlocked(pkg)) return
            if (candidate.isPopupOrMultiWindow) {
                if (pkg in dismissedPopupPromptPackages) return
                if (!UnlockSessionManager.shouldLaunchLock(pkg)) return
                launchPopupLockUi(pkg)
            } else {
                if (!UnlockSessionManager.shouldLaunchLock(pkg)) return
                launchFullScreenLockUi(pkg)
            }
            return
        }

        // Fallback if window snapshot did not contain a freshly opened full-screen window yet.
        if (eventPackage != null &&
            eventPackage != packageName &&
            eventPackage in lockedPackages &&
            !isIgnoredPackage(eventPackage) &&
            isApplicationWindow(eventWindowId) &&
            !UnlockSessionManager.isUnlocked(eventPackage) &&
            UnlockSessionManager.shouldLaunchLock(eventPackage)
        ) {
            launchFullScreenLockUi(eventPackage)
        }
    }

    private fun syncLockedPopupShields(
        externalWindows: List<AppWindowSnapshot>,
        lockedPackages: Set<String>
    ) {
        val shieldTargets = LinkedHashMap<String, Rect>()
        for (window in externalWindows) {
            if (window.packageName == packageName) continue
            if (!window.isPopupOrMultiWindow) continue
            if (window.packageName !in lockedPackages) continue
            if (UnlockSessionManager.isUnlocked(window.packageName)) continue
            if (window.bounds.width() <= 0 || window.bounds.height() <= 0) continue
            shieldTargets[window.packageName] = window.bounds
        }

        if (shieldTargets.isEmpty()) {
            OverlayShieldManager.hideAllPopupShields()
        } else {
            OverlayShieldManager.syncPopupShields(this, shieldTargets) { pkg ->
                requestPopupUnlock(pkg)
            }
        }
    }

    private fun requestPopupUnlock(pkg: String) {
        if (!::preferences.isInitialized || !preferences.isLockerEnabled.value) return
        if (pkg !in preferences.lockedPackages.value) return
        if (UnlockSessionManager.isUnlocked(pkg)) {
            OverlayShieldManager.hidePopupShield(pkg)
            return
        }
        dismissedPopupPromptPackages.remove(pkg)
        UnlockSessionManager.onLockUiHidden(pkg)
        if (!UnlockSessionManager.shouldLaunchLock(pkg)) return
        launchPopupLockUi(pkg)
    }

    private fun captureApplicationWindows(): List<AppWindowSnapshot> {
        val windowList = runCatching { windows }.getOrNull() ?: return emptyList()
        if (windowList.isEmpty()) return emptyList()

        val displayBounds = runCatching {
            getSystemService(WindowManager::class.java)?.currentWindowMetrics?.bounds
        }.getOrNull()

        val snapshots = ArrayList<AppWindowSnapshot>(windowList.size)
        for (window in windowList) {
            if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val rootPkg = runCatching { window.root?.packageName?.toString() }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: continue
            val bounds = Rect()
            window.getBoundsInScreen(bounds)
            val isPopup = isPopupOrMultiWindowBounds(bounds, displayBounds)
            snapshots.add(
                AppWindowSnapshot(
                    windowId = window.id,
                    packageName = rootPkg,
                    bounds = bounds,
                    isFocused = window.isFocused,
                    isPopupOrMultiWindow = isPopup
                )
            )
        }
        return snapshots
    }

    private fun isPopupOrMultiWindowBounds(bounds: Rect, displayBounds: Rect?): Boolean {
        if (displayBounds == null) return false
        if (bounds.isEmpty || displayBounds.isEmpty) return false
        val widthRatio = bounds.width().toFloat() / displayBounds.width().toFloat()
        val heightRatio = bounds.height().toFloat() / displayBounds.height().toFloat()
        return widthRatio < POPUP_WIDTH_RATIO_THRESHOLD || heightRatio < POPUP_HEIGHT_RATIO_THRESHOLD
    }

    private fun isDeviceLockedOrAsleep(): Boolean {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (km?.isKeyguardLocked == true) return true
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        return pm?.isInteractive == false
    }

    private fun syncConfigRevision() {
        val revision = preferences.revision.value
        if (lastConfigRevision == -1L) {
            lastConfigRevision = revision
            return
        }
        if (revision == lastConfigRevision) return
        lastConfigRevision = revision
        dismissedPopupPromptPackages.clear()
        // The settings UI runs in a different process, so its UnlockSessionManager is
        // not ours. Any preference write invalidates the in-memory unlocks here.
        UnlockSessionManager.clearAll()
        OverlayShieldManager.hideAll()
    }

    private fun isApplicationWindow(windowId: Int): Boolean {
        if (windowId == -1) return true
        val windowList = runCatching { windows }.getOrNull() ?: return true
        if (windowList.isEmpty()) return true
        val window = windowList.firstOrNull { it.id == windowId } ?: return true
        return window.type == AccessibilityWindowInfo.TYPE_APPLICATION
    }

    private fun launchPopupLockUi(pkg: String) {
        val intent = PopupLockActivity.createIntent(this, pkg).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            )
        }
        runCatching {
            startActivity(intent)
        }.onFailure {
            UnlockSessionManager.onLockUiHidden(pkg)
        }
    }

    private fun launchFullScreenLockUi(pkg: String) {
        OverlayShieldManager.hidePopupShield(pkg)
        if (preferences.useOverlayShield.value && Settings.canDrawOverlays(this)) {
            OverlayShieldManager.show(this)
        }

        val lockIntent = LockActivity.createIntent(this, pkg).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
        }

        runCatching {
            startActivity(lockIntent)
        }.onFailure {
            // Fail closed: never leave the protected app usable just because the lock
            // activity could not be started.
            OverlayShieldManager.hide()
            UnlockSessionManager.onLockUiHidden(pkg)
            goHome()
        }
    }

    private fun goHome() {
        if (performGlobalAction(GLOBAL_ACTION_HOME)) return
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { startActivity(homeIntent) }
    }

    private fun cleanup() {
        _isRunning.value = false
        publishRunningStatus(this, false)
        if (activeInstance === this) {
            activeInstance = null
        }
        dismissedPopupPromptPackages.clear()
        OverlayShieldManager.hideAll()
        mainHandler.removeCallbacksAndMessages(null)
        screenReceiver?.let { receiver ->
            runCatching { unregisterReceiver(receiver) }
        }
        screenReceiver = null
    }

    private fun registerScreenReceiver() {
        if (screenReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        dismissedPopupPromptPackages.clear()
                        UnlockSessionManager.clearAll(keepForeground = false)
                        LockUiRegistry.dismissActive()
                        OverlayShieldManager.hideAll()
                    }

                    Intent.ACTION_USER_PRESENT -> {
                        mainHandler.postDelayed(
                            { relockAfterScreenUnlock() },
                            USER_PRESENT_RELOCK_DELAY_MS
                        )
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED)
        screenReceiver = receiver
    }

    /**
     * Re-evaluates settled application windows after keyguard unlock. Retries briefly while the
     * lock-screen dismissal animation settles so we never judge stale `showWhenLocked` windows
     * (like a lock-screen media player) when the user actually landed on Home.
     */
    private fun relockAfterScreenUnlock(retry: Int = 0) {
        if (!preferences.isLockerEnabled.value) return

        if (isDeviceLockedOrAsleep()) {
            if (retry < KEYGUARD_RETRY_LIMIT) {
                mainHandler.postDelayed(
                    { relockAfterScreenUnlock(retry + 1) },
                    KEYGUARD_RETRY_DELAY_MS
                )
            }
            return
        }

        val appWindows = captureApplicationWindows().filterNot { isIgnoredPackage(it.packageName) }
        val focused = appWindows.firstOrNull { it.isFocused }
        if (focused == null || focused.packageName in NOISY_SYSTEM_PACKAGES) {
            if (retry < KEYGUARD_RETRY_LIMIT) {
                mainHandler.postDelayed(
                    { relockAfterScreenUnlock(retry + 1) },
                    KEYGUARD_RETRY_DELAY_MS
                )
                return
            }
        }

        evaluateWindows(
            appWindows = appWindows,
            eventPackage = null,
            eventWindowId = -1,
            eventType = AccessibilityEvent.TYPE_WINDOWS_CHANGED
        )
    }

    private fun isIgnoredPackage(pkg: String): Boolean {
        if (pkg in NOISY_SYSTEM_PACKAGES) return true
        refreshImePackages(force = false)
        return pkg in cachedImePackages
    }

    private fun refreshImePackages(force: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastImeRefreshElapsedMs < IME_CACHE_TTL_MS) return
        lastImeRefreshElapsedMs = now
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        cachedImePackages = imm.enabledInputMethodList
            .map { it.packageName }
            .toSet()
    }

    companion object {
        private const val IME_CACHE_TTL_MS = 30_000L
        private const val USER_PRESENT_RELOCK_DELAY_MS = 250L
        private const val KEYGUARD_RETRY_LIMIT = 6
        private const val KEYGUARD_RETRY_DELAY_MS = 200L
        private const val POPUP_WIDTH_RATIO_THRESHOLD = 0.90f
        private const val POPUP_HEIGHT_RATIO_THRESHOLD = 0.80f

        private val NOISY_SYSTEM_PACKAGES = setOf(
            "android",
            "com.android.systemui",
            "com.android.biometrics",
            "com.samsung.android.biometrics.app.setting",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.google.android.gms",
            "com.samsung.android.app.cocktailbarservice",
            "com.android.intentresolver",
            "com.samsung.android.incallui",
            "com.android.incallui"
        )

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        @Volatile
        private var activeInstance: AppLockAccessibilityService? = null

        fun navigateHome(): Boolean {
            return activeInstance?.performGlobalAction(GLOBAL_ACTION_HOME) == true
        }

        fun onPopupUnlocked(pkg: String) {
            val instance = activeInstance ?: return
            instance.mainHandler.post {
                instance.dismissedPopupPromptPackages.remove(pkg)
                OverlayShieldManager.hidePopupShield(pkg)
            }
        }

        fun onPopupPromptDismissed(pkg: String) {
            val instance = activeInstance ?: return
            instance.mainHandler.post {
                instance.dismissedPopupPromptPackages.add(pkg)
            }
        }

        private const val STATUS_FILE_NAME = "lock_service_running"

        private fun publishRunningStatus(context: Context, running: Boolean) {
            runCatching {
                val statusFile = java.io.File(context.applicationContext.filesDir, STATUS_FILE_NAME)
                if (running) {
                    statusFile.writeText("1")
                } else {
                    statusFile.delete()
                }
            }
        }

        fun isRunningCrossProcess(context: Context): Boolean {
            if (_isRunning.value) return true
            if (!isEnabledInSettings(context)) return false
            return runCatching {
                val statusFile = java.io.File(context.applicationContext.filesDir, STATUS_FILE_NAME)
                statusFile.exists() && statusFile.readText().trim() == "1"
            }.getOrDefault(false)
        }

        fun isEnabledInSettings(context: Context): Boolean {
            val expectedComponent = ComponentName(context, AppLockAccessibilityService::class.java)
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            return enabledServices.split(':').any { entry ->
                ComponentName.unflattenFromString(entry) == expectedComponent
            }
        }
    }
}
