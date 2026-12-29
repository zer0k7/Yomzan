package io.yomzan.app.data.local.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.yomzan.app.core.util.Constants
import io.yomzan.app.domain.model.AccentColorPreset
import io.yomzan.app.domain.model.BillingInterval
import io.yomzan.app.domain.model.BillingPlan
import io.yomzan.app.domain.model.ThemeMode
import io.yomzan.app.domain.model.UserSettings
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import io.yomzan.app.domain.model.CycleAlertPolicy
import io.yomzan.app.domain.model.ReportWindow

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = Constants.DATASTORE_NAME)

class UserPreferencesRepository(private val context: Context) {

    private object PreferencesKeys {
        val UPDATE_CHECK_DAY = longPreferencesKey("update_check_ist_day")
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

    val userSettingsFlow: Flow<UserSettings> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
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

            UserSettings(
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

    suspend fun checkedForUpdatesOn(day: Long): Boolean =
        context.dataStore.data.first()[PreferencesKeys.UPDATE_CHECK_DAY] == day

    suspend fun recordUpdateCheck(day: Long, availableVersion: String?): Boolean {
        var firstPrompt = false
        context.dataStore.edit { prefs ->
            prefs[PreferencesKeys.UPDATE_CHECK_DAY] = day
            if (availableVersion != null && prefs[PreferencesKeys.UPDATE_SHOWN] != availableVersion) {
                prefs[PreferencesKeys.UPDATE_SHOWN] = availableVersion
                firstPrompt = true
            }
        }
        return firstPrompt
    }

    suspend fun updateThemeMode(themeMode: ThemeMode) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.THEME_MODE] = themeMode.name
        }
    }

    suspend fun updateAccentColor(accentColor: AccentColorPreset) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.ACCENT_COLOR] = accentColor.name
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.ONBOARDING_COMPLETED] = completed
        }
    }

    // Screen Time Budgets
    suspend fun updateDailyGoalMinutes(minutes: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.DAILY_GOAL_MINUTES] = minutes
        }
    }

    // Network & Data Budgets
    suspend fun updateDailyDataBudgetMb(budgetMb: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.DAILY_DATA_BUDGET_MB] = budgetMb
        }
    }

    suspend fun setCycleAlertEnabled(enabled: Boolean) {
        context.dataStore.edit { it[PreferencesKeys.CYCLE_ALERT_ENABLED] = enabled }
    }

    suspend fun lastCycleAlertAt(): Long? = context.dataStore.data.first()[PreferencesKeys.LAST_CYCLE_ALERT]

    // Claim before posting. A retry or process restart must never send a second warning.
    suspend fun claimCycleAlert(window: ReportWindow, now: Long): Boolean {
        var claimed = false
        context.dataStore.edit { prefs ->
            if (CycleAlertPolicy.isEligible(
                    prefs[PreferencesKeys.CYCLE_ALERT_ENABLED] == true, window, now,
                    prefs[PreferencesKeys.LAST_CYCLE_ALERT]
                )
            ) {
                prefs[PreferencesKeys.LAST_CYCLE_ALERT] = now
                claimed = true
            }
        }
        return claimed
    }

    suspend fun updateBillingPlan(plan: BillingPlan) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.BILLING_START] = plan.start.toEpochDay()
            preferences[PreferencesKeys.BILLING_INTERVAL] = plan.interval.name
            preferences[PreferencesKeys.MONTHLY_DATA_BUDGET_GB] = plan.allowanceGb
            if (!plan.hasAllowance) preferences[PreferencesKeys.CYCLE_ALERT_ENABLED] = false
            preferences.remove(PreferencesKeys.BILLING_CYCLE_START_DAY)
        }
    }
}
