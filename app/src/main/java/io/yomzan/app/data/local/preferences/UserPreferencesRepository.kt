package io.yomzan.app.data.local.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.room.withTransaction
import io.yomzan.app.data.local.YomzanDatabase
import io.yomzan.app.data.local.entity.SettingsEntity
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.yomzan.app.core.util.Constants
import io.yomzan.app.core.updater.UpdatePolicy
import io.yomzan.app.domain.model.AccentColorPreset
import io.yomzan.app.domain.model.BillingInterval
import io.yomzan.app.domain.model.BillingPlan
import io.yomzan.app.domain.model.ThemeMode
import io.yomzan.app.domain.model.UserSettings
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import io.yomzan.app.domain.model.CycleAlertPolicy
import io.yomzan.app.domain.model.ReportWindow

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = Constants.DATASTORE_NAME)

class UserPreferencesRepository(private val context: Context, private val database: YomzanDatabase) {
    private val dao = database.settingsDao()

    private object PreferencesKeys {
        val UPDATE_CHECK_AT = longPreferencesKey("update_check_at")
        val RELEASE_ALERTS = booleanPreferencesKey("release_alerts")
        val UPDATE_SHOWN = stringPreferencesKey("update_version_shown")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_COLOR = stringPreferencesKey("accent_color")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        // Screen Time Budgets
        val DAILY_GOAL_MINUTES = intPreferencesKey("daily_screen_time_goal_minutes")
        // Network & Data Budgets
        val DAILY_DATA_BUDGET_MB = intPreferencesKey("daily_data_budget_mb")
        val MONTHLY_DATA_BUDGET_GB = intPreferencesKey("monthly_data_budget_gb")
        // Older releases defaulted several unrelated alerts to on. Never inherit those flags.
        val CYCLE_ALERT_ENABLED = booleanPreferencesKey("cycle_alert_enabled")
        val LAST_CYCLE_ALERT = longPreferencesKey("last_cycle_alert_at")
        val BILLING_START = longPreferencesKey("billing_start_epoch_day")
        val BILLING_INTERVAL = stringPreferencesKey("billing_interval")
        val BILLING_CYCLE_START_DAY = intPreferencesKey("billing_cycle_start_day")
    }

    // The singleton row is also the migration marker. A racing first read cannot overwrite a restore.
    internal suspend fun initialize() {
        if (dao.current() != null) return
        val preferences = context.dataStore.data.first()
        dao.initialize(SettingsEntity.from(legacySettings(preferences), preferences[PreferencesKeys.LAST_CYCLE_ALERT]))
    }

    val userSettingsFlow: Flow<UserSettings> = flow {
        initialize()
        emitAll(dao.observe().map { it.settings() })
    }

    private fun legacySettings(preferences: Preferences): UserSettings {
        val themeModeString = preferences[PreferencesKeys.THEME_MODE] ?: ThemeMode.DARK.name
        val themeMode = try {
            ThemeMode.valueOf(themeModeString)
        } catch (_: Exception) {
            ThemeMode.DARK
        }

        val accentColorString = preferences[PreferencesKeys.ACCENT_COLOR] ?: AccentColorPreset.SAPPHIRE.name
        val accentColor = try {
            AccentColorPreset.valueOf(accentColorString)
        } catch (_: Exception) {
            AccentColorPreset.SAPPHIRE
        }

        val warning = preferences[PreferencesKeys.CYCLE_ALERT_ENABLED] == true
        // Earlier versions could enable the warning without saving the default plan.
        val allowance = preferences[PreferencesKeys.MONTHLY_DATA_BUDGET_GB]
            ?.coerceIn(0, BillingPlan.ALLOWANCE_RANGE.last)
            ?: if (warning) BillingPlan.LEGACY_ALLOWANCE_GB else 0
        val plan = preferences[PreferencesKeys.BILLING_START]?.let { epochDay ->
            val interval = BillingInterval.entries.find { it.name == preferences[PreferencesKeys.BILLING_INTERVAL] }
                ?: BillingInterval.MONTHLY
            BillingPlan(LocalDate.ofEpochDay(epochDay), interval, allowance)
        } ?: BillingPlan.monthly(preferences[PreferencesKeys.BILLING_CYCLE_START_DAY] ?: 1, allowance)

        return UserSettings(
            themeMode = themeMode,
            accentColor = accentColor,
            isOnboardingCompleted = preferences[PreferencesKeys.ONBOARDING_COMPLETED] ?: false,
            // Screen Time Budgets
            dailyGoalMinutes = preferences[PreferencesKeys.DAILY_GOAL_MINUTES] ?: 0,
            // Network & Data Budgets
            dailyDataBudgetMb = preferences[PreferencesKeys.DAILY_DATA_BUDGET_MB] ?: 0,
            billingPlan = plan,
            cycleAlertEnabled = plan.hasAllowance && warning
        )
    }

    // Device-specific delivery settings stay out of transferable usage backups.
    val releaseAlerts = context.dataStore.data.map { it[PreferencesKeys.RELEASE_ALERTS] == true }

    suspend fun setReleaseAlerts(enabled: Boolean) {
        context.dataStore.edit { it[PreferencesKeys.RELEASE_ALERTS] = enabled }
    }

    suspend fun lastUpdateCheck(): Long? = context.dataStore.data.first()[PreferencesKeys.UPDATE_CHECK_AT]

    suspend fun lastUpdateShown(): String? = context.dataStore.data.first()[PreferencesKeys.UPDATE_SHOWN]

    suspend fun recordUpdateCheck(time: Long, availableVersion: String?): Boolean {
        var firstPrompt = false
        context.dataStore.edit { prefs ->
            prefs[PreferencesKeys.UPDATE_CHECK_AT] = time
            if (availableVersion != null && UpdatePolicy.shouldAnnounce(availableVersion, prefs[PreferencesKeys.UPDATE_SHOWN])) {
                prefs[PreferencesKeys.UPDATE_SHOWN] = availableVersion
                firstPrompt = true
            }
        }
        return firstPrompt
    }

    private suspend fun edit(change: (SettingsEntity) -> SettingsEntity) {
        try {
            initialize()
            database.withTransaction {
                val current = checkNotNull(dao.current())
                val updated = change(current)
                if (updated != current) dao.save(updated)
            }
        } catch (error: android.database.SQLException) {
            throw IOException(error)
        }
    }

    suspend fun updateThemeMode(themeMode: ThemeMode) = edit { it.copy(theme = themeMode.name) }

    suspend fun updateAccentColor(accentColor: AccentColorPreset) = edit { it.copy(accent = accentColor.name) }

    suspend fun setOnboardingCompleted(completed: Boolean) = edit { it.copy(onboarded = completed) }

    suspend fun updateDailyGoalMinutes(minutes: Int) = edit { it.copy(screenMinutes = minutes) }

    suspend fun updateDailyDataBudgetMb(budgetMb: Int) = edit { it.copy(dataMb = budgetMb) }

    suspend fun setCycleAlertEnabled(enabled: Boolean) = edit { it.copy(warning = enabled && it.allowanceGb > 0) }

    suspend fun lastCycleAlertAt(): Long? {
        initialize()
        return dao.current()?.lastAlert
    }

    suspend fun claimCycleAlert(window: ReportWindow, now: Long): Boolean {
        var claimed = false
        edit {
            claimed = CycleAlertPolicy.isEligible(it.warning, window, now, it.lastAlert)
            if (claimed) it.copy(lastAlert = now) else it
        }
        return claimed
    }

    suspend fun updateBillingPlan(plan: BillingPlan) = edit {
        it.copy(startDay = plan.start.toEpochDay(), interval = plan.interval.name,
            allowanceGb = plan.allowanceGb, warning = plan.hasAllowance && it.warning)
    }
}
