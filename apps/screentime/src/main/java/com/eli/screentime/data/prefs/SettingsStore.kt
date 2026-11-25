package com.eli.screentime.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.eli.screentime.data.db.AppLimit
import com.eli.screentime.data.db.AppSettings
import com.eli.screentime.data.db.EnforcementMode
import com.eli.screentime.data.db.FocusSession
import com.eli.screentime.data.db.ScreenTimeDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.MessageDigest

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "screentime_settings")

class SettingsStore(private val context: Context) {

    private object Keys {
        val DAILY_GOAL_MINUTES = intPreferencesKey("daily_goal_minutes")
        val DAY_START_HOUR = intPreferencesKey("day_start_hour")
        val ENFORCEMENT_MODE = stringPreferencesKey("enforcement_mode")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val WARN_FIVE_MINUTES = booleanPreferencesKey("warn_five_minutes")
        val WARN_ONE_MINUTE = booleanPreferencesKey("warn_one_minute")
        val DAILY_GOAL_ALERT = booleanPreferencesKey("daily_goal_alert")
        val EXCLUDED_PACKAGES = stringSetPreferencesKey("excluded_packages")
        val SHORT_FORM_BUDGET_MINUTES = intPreferencesKey("short_form_budget_minutes")
        val MAX_GENTLE_SNOOZES = intPreferencesKey("max_gentle_snoozes")
        val FOCUS_END_MILLIS = longPreferencesKey("focus_end_millis")
        val FOCUS_PACKAGES = stringSetPreferencesKey("focus_packages")
        val FOCUS_GROUPS = stringSetPreferencesKey("focus_groups")
        val FOCUS_LABEL = stringPreferencesKey("focus_label")
        val LEGACY_MIGRATED = booleanPreferencesKey("legacy_v2_migrated")
        val LAST_GOAL_ALERT_DAY = stringPreferencesKey("last_goal_alert_day")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        val focusEnd = prefs[Keys.FOCUS_END_MILLIS] ?: 0L
        val focusSession = if (focusEnd > 0L) {
            FocusSession(
                endTimeMillis = focusEnd,
                packages = prefs[Keys.FOCUS_PACKAGES].orEmpty(),
                groupIds = prefs[Keys.FOCUS_GROUPS].orEmpty().mapNotNull { it.toLongOrNull() }.toSet(),
                label = prefs[Keys.FOCUS_LABEL] ?: "Focus Session"
            )
        } else null

        AppSettings(
            dailyGoalMinutes = prefs[Keys.DAILY_GOAL_MINUTES] ?: 180,
            dayStartHour = (prefs[Keys.DAY_START_HOUR] ?: 0).coerceIn(0, 5),
            enforcementMode = runCatching {
                EnforcementMode.valueOf(prefs[Keys.ENFORCEMENT_MODE] ?: EnforcementMode.STRICT.name)
            }.getOrDefault(EnforcementMode.STRICT),
            pinHash = prefs[Keys.PIN_HASH],
            warnFiveMinutes = prefs[Keys.WARN_FIVE_MINUTES] ?: true,
            warnOneMinute = prefs[Keys.WARN_ONE_MINUTE] ?: true,
            dailyGoalAlert = prefs[Keys.DAILY_GOAL_ALERT] ?: true,
            excludedPackages = prefs[Keys.EXCLUDED_PACKAGES].orEmpty(),
            shortFormDailyBudgetMinutes = prefs[Keys.SHORT_FORM_BUDGET_MINUTES] ?: 15,
            activeFocusSession = focusSession,
            maxGentleSnoozesPerDay = prefs[Keys.MAX_GENTLE_SNOOZES] ?: 2
        )
    }

    suspend fun getSettings(): AppSettings = settingsFlow.first()

    suspend fun setDailyGoalMinutes(minutes: Int) {
        context.settingsDataStore.edit { it[Keys.DAILY_GOAL_MINUTES] = minutes.coerceIn(15, 24 * 60) }
    }

    suspend fun setDayStartHour(hour: Int) {
        context.settingsDataStore.edit { it[Keys.DAY_START_HOUR] = hour.coerceIn(0, 5) }
    }

    suspend fun setEnforcementMode(mode: EnforcementMode) {
        context.settingsDataStore.edit { it[Keys.ENFORCEMENT_MODE] = mode.name }
    }

    suspend fun setPin(pin: String?) {
        context.settingsDataStore.edit {
            if (pin.isNullOrBlank()) {
                it.remove(Keys.PIN_HASH)
            } else {
                it[Keys.PIN_HASH] = hashPin(pin)
            }
        }
    }

    suspend fun verifyPin(pin: String): Boolean {
        val saved = getSettings().pinHash ?: return true
        return saved == hashPin(pin)
    }

    suspend fun setWarningPreferences(warn5m: Boolean, warn1m: Boolean, goalAlert: Boolean) {
        context.settingsDataStore.edit {
            it[Keys.WARN_FIVE_MINUTES] = warn5m
            it[Keys.WARN_ONE_MINUTE] = warn1m
            it[Keys.DAILY_GOAL_ALERT] = goalAlert
        }
    }

    suspend fun setExcludedPackages(packages: Set<String>) {
        context.settingsDataStore.edit { it[Keys.EXCLUDED_PACKAGES] = packages }
    }

    suspend fun toggleExcludedPackage(packageName: String) {
        context.settingsDataStore.edit { prefs ->
            val current = prefs[Keys.EXCLUDED_PACKAGES].orEmpty().toMutableSet()
            if (!current.add(packageName)) current.remove(packageName)
            prefs[Keys.EXCLUDED_PACKAGES] = current
        }
    }

    suspend fun setShortFormDailyBudgetMinutes(minutes: Int) {
        context.settingsDataStore.edit { it[Keys.SHORT_FORM_BUDGET_MINUTES] = minutes.coerceIn(1, 240) }
    }

    suspend fun setActiveFocusSession(session: FocusSession?) {
        context.settingsDataStore.edit { prefs ->
            if (session == null) {
                prefs.remove(Keys.FOCUS_END_MILLIS)
                prefs.remove(Keys.FOCUS_PACKAGES)
                prefs.remove(Keys.FOCUS_GROUPS)
                prefs.remove(Keys.FOCUS_LABEL)
            } else {
                prefs[Keys.FOCUS_END_MILLIS] = session.endTimeMillis
                prefs[Keys.FOCUS_PACKAGES] = session.packages
                prefs[Keys.FOCUS_GROUPS] = session.groupIds.map { it.toString() }.toSet()
                prefs[Keys.FOCUS_LABEL] = session.label
            }
        }
    }

    suspend fun getLastGoalAlertDay(): String? =
        context.settingsDataStore.data.first()[Keys.LAST_GOAL_ALERT_DAY]

    suspend fun setLastGoalAlertDay(dayKey: String) {
        context.settingsDataStore.edit { it[Keys.LAST_GOAL_ALERT_DAY] = dayKey }
    }

    /**
     * One-time automatic migration of limits saved by v2.0.0 in SharedPreferences("limits").
     * Safe to invoke after user unlock; idempotent.
     */
    suspend fun migrateLegacyLimitsIfNeeded(db: ScreenTimeDatabase) {
        val alreadyMigrated = context.settingsDataStore.data.first()[Keys.LEGACY_MIGRATED] ?: false
        if (alreadyMigrated) return

        runCatching {
            val legacy = context.getSharedPreferences("limits", Context.MODE_PRIVATE)
            legacy.all.forEach { (key, value) ->
                if (key.startsWith("limit_") && value is Int && value > 0) {
                    val pkg = key.removePrefix("limit_")
                    if (db.getAppLimit(pkg) == null) {
                        db.upsertAppLimit(
                            AppLimit(
                                packageName = pkg,
                                dailyLimitMinutes = value,
                                enabled = true
                            )
                        )
                    }
                }
            }
        }
        context.settingsDataStore.edit { it[Keys.LEGACY_MIGRATED] = true }
    }

    companion object {
        fun hashPin(pin: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val bytes = digest.digest("screentime_pin_v3:$pin".toByteArray(Charsets.UTF_8))
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }
}
