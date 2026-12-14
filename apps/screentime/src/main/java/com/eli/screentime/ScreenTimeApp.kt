package com.eli.screentime

import android.app.Application
import android.os.UserManager
import com.eli.screentime.data.db.ScreenTimeDatabase
import com.eli.screentime.data.prefs.SettingsStore
import com.eli.screentime.data.rules.RuleRepository
import com.eli.screentime.data.usage.InstalledAppsProvider
import com.eli.screentime.data.usage.UsageRepository
import com.eli.screentime.service.UsageSyncWorker
import com.eli.screentime.service.WarningNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

open class ScreenTimeApp : Application() {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // Lazy so nothing touches Credential-Encrypted storage if process starts before unlock
    val database: ScreenTimeDatabase by lazy { ScreenTimeDatabase(this) }
    val settingsStore: SettingsStore by lazy { SettingsStore(this) }
    val installedAppsProvider: InstalledAppsProvider by lazy { InstalledAppsProvider(this) }
    val usageRepository: UsageRepository by lazy {
        UsageRepository(this, database, settingsStore, installedAppsProvider)
    }
    val ruleRepository: RuleRepository by lazy {
        RuleRepository(database, settingsStore)
    }
    val warningNotifier: WarningNotifier by lazy { WarningNotifier(this) }

    override fun onCreate() {
        super.onCreate()
        if (android.app.Application.getProcessName() != packageName) return
        // Creating notification channels is safe regardless of Direct Boot state. Still guarded:
        // this runs inside super.onCreate(), before the gate has had a chance to say anything, so a
        // throw here is a boot crash nothing can catch or report.
        runCatching { warningNotifier.ensureChannels() }

        if (isUserUnlocked()) {
            onUserUnlockedInit()
        }
    }

    fun isUserUnlocked(): Boolean {
        val um = getSystemService(UserManager::class.java)
        return um == null || um.isUserUnlocked
    }

    fun onUserUnlockedInit() {
        appScope.launch {
            runCatching {
                settingsStore.migrateLegacyLimitsIfNeeded(database)
                UsageSyncWorker.schedule(this@ScreenTimeApp)
            }
        }
    }
}
