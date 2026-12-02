package com.eli.screentime.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.UserManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import com.eli.screentime.ScreenTimeApp
import com.eli.screentime.data.db.ShortFormAction
import com.eli.screentime.data.db.ShortFormRule
import com.eli.screentime.data.db.TimeUtils
import com.eli.screentime.data.shortform.ShortFormDetector
import com.eli.screentime.data.shortform.ShortFormPlatform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Lean, Direct-Boot-safe, event-driven AccessibilityService.
 *
 * Key properties:
 * - Zero 1-second background polling: computes exact remaining quota on app entry and schedules
 *   a single coroutine delay for 5m warning, 1m warning, and hard cutoff.
 * - Direct Boot safe: guards against CE storage access if ever bound before user unlock.
 * - Launcher & screen-off aware: clears active package, cancels timers, and dismisses overlay
 *   immediately when returning to Home or turning off the screen.
 * - Context-aware short-form blocker: dynamically enables TYPE_WINDOW_CONTENT_CHANGED only when
 *   at least one ShortFormRule is enabled, and only inspects targeted ViewIds on matching packages.
 */
class ScreenTimeService : AccessibilityService() {

    private var serviceScope: CoroutineScope? = null
    private var overlayController: BlockingOverlayController? = null
    private var screenReceiver: BroadcastReceiver? = null
    private var unlockReceiver: BroadcastReceiver? = null
    private var isInitialized = false

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var currentPackage: String? = null

    @Volatile
    private var isScreenInteractive: Boolean = true

    @Volatile
    private var activeShortFormRules: Map<String, ShortFormRule> = emptyMap()

    @Volatile
    private var shortFormPackages: Set<String> = emptySet()

    @Volatile
    private var lastShortFormCheckMillis: Long = 0L

    @Volatile
    private var lastBackActionMillis: Long = 0L

    private var enforcementJob: Job? = null
    private var shortFormTickerJob: Job? = null
    private var activeShortFormPlatform: ShortFormPlatform? = null

    // Tracks recent Mindful Pause approvals so switching briefly doesn't re-prompt immediately
    private val mindfulApprovals = ConcurrentHashMap<String, Long>()

    @Volatile
    private var sessionApprovedPackage: String? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        isRunning = true

        val um = getSystemService(UserManager::class.java)
        if (um != null && !um.isUserUnlocked) {
            registerUnlockReceiver()
            return
        }
        initializeAfterUnlock()
    }

    private fun registerUnlockReceiver() {
        if (unlockReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_USER_UNLOCKED) {
                    unregisterUnlockReceiver()
                    initializeAfterUnlock()
                }
            }
        }
        unlockReceiver = receiver
        registerReceiver(receiver, IntentFilter(Intent.ACTION_USER_UNLOCKED), RECEIVER_NOT_EXPORTED)
    }

    private fun unregisterUnlockReceiver() {
        unlockReceiver?.let { runCatching { unregisterReceiver(it) } }
        unlockReceiver = null
    }

    private fun initializeAfterUnlock() {
        if (isInitialized) return
        isInitialized = true

        val app = applicationContext as? ScreenTimeApp ?: return
        app.onUserUnlockedInit()

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        serviceScope = scope

        overlayController = BlockingOverlayController(
            service = this,
            onGoHome = {
                currentPackage?.let { mindfulApprovals.remove(it) }
                sessionApprovedPackage = null
                currentPackage = null
                cancelActiveJobs()
                performGlobalAction(GLOBAL_ACTION_HOME)
            }
        )

        val pm = getSystemService(PowerManager::class.java)
        isScreenInteractive = pm?.isInteractive ?: true

        registerScreenStateReceiver()

        // Reactively track rule / settings mutations (e.g., user turns on Focus Mode, edits a limit,
        // or toggles Short-Form blocking in Settings)
        scope.launch {
            app.database.changeVersion.collectLatest {
                refreshShortFormConfig(app)
                recheckCurrentPackageIfActive()
            }
        }
        scope.launch {
            app.settingsStore.settingsFlow.collectLatest {
                recheckCurrentPackageIfActive()
            }
        }
    }

    private fun registerScreenStateReceiver() {
        if (screenReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        isScreenInteractive = false
                        cancelActiveJobs()
                        mainHandler.post { overlayController?.hide() }
                    }
                    Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                        isScreenInteractive = true
                        recheckCurrentPackageIfActive()
                    }
                }
            }
        }
        screenReceiver = receiver
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED)
    }

    private fun refreshShortFormConfig(app: ScreenTimeApp) {
        val rules = app.ruleRepository.getShortFormRules().filterValues { it.enabled }
        activeShortFormRules = rules
        val enabledPlatforms = rules.keys.mapNotNull { ShortFormPlatform.byId(it) }
        val targetPkgs = enabledPlatforms.flatMap { it.packages }.toSet()
        shortFormPackages = targetPkgs

        // Dynamically configure AccessibilityServiceInfo so TYPE_WINDOW_CONTENT_CHANGED has zero cost when unused
        mainHandler.post {
            runCatching {
                val info = serviceInfo ?: return@runCatching
                val baseEvents = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                info.eventTypes = if (targetPkgs.isNotEmpty()) {
                    baseEvents or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                } else {
                    baseEvents
                }
                info.flags = AccessibilityServiceInfo.DEFAULT or
                    if (targetPkgs.isNotEmpty()) AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS else 0
                info.notificationTimeout = if (targetPkgs.isNotEmpty()) 250 else 100
                serviceInfo = info
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!isInitialized || event == null || !isScreenInteractive) return
        val app = applicationContext as? ScreenTimeApp ?: return
        val pkg = event.packageName?.toString() ?: return

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                handleWindowStateChanged(app, pkg, event.className?.toString())
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                if (pkg in shortFormPackages && pkg == currentPackage) {
                    val now = System.currentTimeMillis()
                    if (now - lastShortFormCheckMillis >= SHORT_FORM_THROTTLE_MS) {
                        lastShortFormCheckMillis = now
                        inspectShortFormFeed(app, pkg, event.className?.toString())
                    }
                }
            }
        }
    }

    private fun handleWindowStateChanged(app: ScreenTimeApp, pkg: String, className: String?) {
        // 0. Ignore window events emitted by our own TYPE_ACCESSIBILITY_OVERLAY attaching/focusing,
        // otherwise attaching the Mindful Pause / Block overlay immediately self-dismisses in a loop!
        if (pkg == packageName && overlayController?.isShowing == true) {
            val isOverlayWindow = className == null ||
                className.startsWith("android.widget.") ||
                className.startsWith("android.view.")
            if (isOverlayWindow) return
        }

        // 1. Returning to Home launcher or opening Screen Time itself immediately clears enforcement & overlay
        val launchers = app.installedAppsProvider.getLauncherPackages()
        if (pkg == packageName || pkg in launchers) {
            if (currentPackage != null || overlayController?.isShowing == true) {
                currentPackage = null
                sessionApprovedPackage = null
                cancelActiveJobs()
                mainHandler.post { overlayController?.hide() }
            }
            return
        }

        // 2. Ignore transient OS chrome (SystemUI, IME keyboards, permission dialogs, Samsung Edge panel)
        val nonCountable = app.installedAppsProvider.getNonCountablePackages()
        if (pkg in nonCountable) {
            return
        }

        // 3. Check Tier-1 fast-path short-form detection immediately on window class change (e.g. WeChat Channels!)
        if (pkg in shortFormPackages) {
            inspectShortFormFeed(app, pkg, className)
        } else {
            stopShortFormTicker()
        }

        // 4. If user switched to a different app, cancel previous countdown and evaluate the new app
        if (currentPackage != pkg) {
            currentPackage = pkg
            if (sessionApprovedPackage != pkg) {
                sessionApprovedPackage = null
            }
            enforcementJob?.cancel()
            mainHandler.post { overlayController?.hide() }
            scheduleEvaluationFor(app, pkg)
        }
    }

    private fun recheckCurrentPackageIfActive() {
        val pkg = currentPackage ?: return
        if (!isScreenInteractive) return
        val app = applicationContext as? ScreenTimeApp ?: return
        enforcementJob?.cancel()
        scheduleEvaluationFor(app, pkg)
    }

    private fun scheduleEvaluationFor(app: ScreenTimeApp, pkg: String) {
        val scope = serviceScope ?: return
        enforcementJob = scope.launch {
            val settings = app.settingsStore.getSettings()
            val now = System.currentTimeMillis()
            val liveWindow = app.usageRepository.getLiveTodayUsageMapSync(
                dayStartHour = settings.dayStartHour,
                excludedPackages = settings.excludedPackages,
                nowMillis = now
            )

            // Check daily screen time goal alert (once per logical day)
            val dayKey = TimeUtils.dayKey(TimeUtils.logicalDateFor(now, settings.dayStartHour))
            app.warningNotifier.clearDayCacheIfNeeded(dayKey)
            if (settings.dailyGoalAlert && liveWindow.totalUsageMillis >= settings.dailyGoalMinutes * 60_000L) {
                val lastGoalDay = app.settingsStore.getLastGoalAlertDay()
                if (lastGoalDay != dayKey) {
                    app.settingsStore.setLastGoalAlertDay(dayKey)
                    app.warningNotifier.notifyDailyGoalReached(dayKey, liveWindow.totalUsageMillis, settings.dailyGoalMinutes)
                }
            }

            val usageMap = liveWindow.apps.mapValues { it.value.usageMillis }
            val eval = app.ruleRepository.evaluatePackage(pkg, usageMap, now)

            if (!isActive || currentPackage != pkg || !isScreenInteractive) return@launch

            val appLabel = app.installedAppsProvider.getAppLabel(pkg)

            if (eval.isBlockedNow) {
                val icon = app.installedAppsProvider.loadIconBitmap(pkg)
                withContext(Dispatchers.Main) {
                    if (currentPackage == pkg && isScreenInteractive) {
                        overlayController?.showBlocked(
                            evaluation = eval,
                            appLabel = appLabel,
                            appIcon = icon,
                            onSnoozeFiveMinutes = {
                                scope.launch {
                                    if (app.ruleRepository.grantGentleSnooze(pkg, 5)) {
                                        scheduleEvaluationFor(app, pkg)
                                    }
                                }
                            }
                        )
                    }
                }
                return@launch
            }

            // Optional Mindful Launch Pause (if configured for this app and not recently approved)
            val approvedAt = mindfulApprovals[pkg] ?: 0L
            val isApprovedThisSession = sessionApprovedPackage == pkg
            if (eval.requiresMindfulPause && !isApprovedThisSession && (now - approvedAt) > MINDFUL_APPROVAL_TTL_MS) {
                val icon = app.installedAppsProvider.loadIconBitmap(pkg)
                val todayOpens = (liveWindow.apps[pkg]?.launches ?: 0).coerceAtLeast(1)
                withContext(Dispatchers.Main) {
                    if (currentPackage == pkg && isScreenInteractive) {
                        overlayController?.showMindfulPause(
                            packageName = pkg,
                            appLabel = appLabel,
                            appIcon = icon,
                            todayOpens = todayOpens,
                            todayUsageMillis = eval.usedMillis,
                            onContinue = {
                                sessionApprovedPackage = pkg
                                mindfulApprovals[pkg] = System.currentTimeMillis()
                                scheduleEvaluationFor(app, pkg)
                            }
                        )
                    }
                }
                return@launch
            }

            // Not blocked right now -> hide any stale overlay
            withContext(Dispatchers.Main) { overlayController?.hide() }

            // If no finite limit applies to this app, go completely idle (0% CPU until next app switch!)
            val remaining = eval.remainingMillis ?: return@launch
            if (remaining <= 0L) {
                scheduleEvaluationFor(app, pkg)
                return@launch
            }

            // Event-driven single-shot schedule: 5m warning -> 1m warning -> exact cutoff re-evaluation
            var waitLeft = remaining
            val fiveMinMs = 5L * 60_000L
            val oneMinMs = 60_000L

            if (settings.warnFiveMinutes && waitLeft > fiveMinMs) {
                delay(waitLeft - fiveMinMs)
                if (!isActive || currentPackage != pkg || !isScreenInteractive) return@launch
                app.warningNotifier.notifyLimitWarning(dayKey, pkg, appLabel, 5)
                waitLeft = fiveMinMs
            }

            if (settings.warnOneMinute && waitLeft > oneMinMs) {
                delay(waitLeft - oneMinMs)
                if (!isActive || currentPackage != pkg || !isScreenInteractive) return@launch
                app.warningNotifier.notifyLimitWarning(dayKey, pkg, appLabel, 1)
                waitLeft = oneMinMs
            }

            if (waitLeft > 0L) {
                delay(waitLeft)
            }
            if (!isActive || currentPackage != pkg || !isScreenInteractive) return@launch

            // Re-evaluate live right at cutoff to confirm and show blocking screen
            scheduleEvaluationFor(app, pkg)
        }
    }

    private fun inspectShortFormFeed(app: ScreenTimeApp, pkg: String, className: String?) {
        val candidates = ShortFormPlatform.platformsForPackage(pkg)
            .filter { activeShortFormRules[it.id]?.enabled == true }
        if (candidates.isEmpty()) {
            stopShortFormTicker()
            return
        }

        // Tier-1: fast className check (zero view tree traversal)
        var detectedPlatform: ShortFormPlatform? = candidates.firstOrNull { platform ->
            ShortFormDetector.detectFromWindowClass(platform, pkg, className)
        }

        // Tier-2: targeted findAccessibilityNodeInfosByViewId check
        if (detectedPlatform == null) {
            val root = runCatching { rootInActiveWindow }.getOrNull()
            detectedPlatform = candidates.firstOrNull { platform ->
                ShortFormDetector.detectFromRootNode(platform, pkg, root)
            }
        }

        if (detectedPlatform == null) {
            stopShortFormTicker()
            return
        }

        val rule = activeShortFormRules[detectedPlatform.id] ?: return
        when (rule.action) {
            ShortFormAction.BLOCK_IMMEDIATELY -> {
                stopShortFormTicker()
                triggerShortFormBack(detectedPlatform.displayName)
            }
            ShortFormAction.DAILY_BUDGET -> {
                startShortFormBudgetTicker(app, detectedPlatform)
            }
        }
    }

    private fun startShortFormBudgetTicker(app: ScreenTimeApp, platform: ShortFormPlatform) {
        if (activeShortFormPlatform == platform && shortFormTickerJob?.isActive == true) return
        stopShortFormTicker()
        activeShortFormPlatform = platform
        val scope = serviceScope ?: return
        shortFormTickerJob = scope.launch {
            val budgetSeconds = app.settingsStore.getSettings().shortFormDailyBudgetMinutes * 60
            var usedSeconds = app.ruleRepository.getTodayShortFormSeconds()
            if (usedSeconds >= budgetSeconds) {
                triggerShortFormBack("${platform.displayName} (daily short-form budget used)")
                return@launch
            }
            var unsaved = 0
            while (isActive && isScreenInteractive && activeShortFormPlatform == platform) {
                delay(1_000L)
                usedSeconds++
                unsaved++
                if (unsaved >= 5 || usedSeconds >= budgetSeconds) {
                    usedSeconds = app.ruleRepository.recordShortFormSeconds(unsaved)
                    unsaved = 0
                }
                if (usedSeconds >= budgetSeconds) {
                    triggerShortFormBack("${platform.displayName} (daily short-form budget used)")
                    break
                }
            }
            if (unsaved > 0) {
                app.ruleRepository.recordShortFormSeconds(unsaved)
            }
        }
    }

    private fun stopShortFormTicker() {
        activeShortFormPlatform = null
        shortFormTickerJob?.cancel()
        shortFormTickerJob = null
    }

    private fun triggerShortFormBack(label: String) {
        val now = System.currentTimeMillis()
        if (now - lastBackActionMillis < BACK_ACTION_DEBOUNCE_MS) return
        lastBackActionMillis = now
        mainHandler.post {
            performGlobalAction(GLOBAL_ACTION_BACK)
            Toast.makeText(applicationContext, "$label blocked", Toast.LENGTH_SHORT).show()
        }
    }

    private fun cancelActiveJobs() {
        enforcementJob?.cancel()
        enforcementJob = null
        stopShortFormTicker()
    }

    override fun onInterrupt() {
        cancelActiveJobs()
        mainHandler.post { overlayController?.hide() }
    }

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        unregisterUnlockReceiver()
        screenReceiver?.let { runCatching { unregisterReceiver(it) } }
        screenReceiver = null
        cancelActiveJobs()
        serviceScope?.cancel()
        serviceScope = null
        overlayController?.hide()
        overlayController = null
    }

    companion object {
        @Volatile
        var isRunning: Boolean = false
            private set

        private const val SHORT_FORM_THROTTLE_MS = 450L
        private const val BACK_ACTION_DEBOUNCE_MS = 1_200L
        private const val MINDFUL_APPROVAL_TTL_MS = 5L * 60_000L
    }
}
