package io.yomzan.app.ui.settings

import io.yomzan.app.R
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.yomzan.app.core.updater.AppUpdateManager
import io.yomzan.app.data.local.YomzanDatabase
import io.yomzan.app.data.backup.eraseHistory
import io.yomzan.app.data.local.preferences.UserPreferencesRepository
import io.yomzan.app.domain.model.AccentColorPreset
import io.yomzan.app.domain.model.ThemeMode
import io.yomzan.app.domain.model.UserSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.map
import io.yomzan.app.domain.model.CustomAppOverride
import io.yomzan.app.domain.repository.UsageRepository
import kotlinx.coroutines.launch
import io.yomzan.app.worker.CycleAlert
import java.io.IOException
import kotlinx.coroutines.flow.first
import javax.inject.Inject

internal enum class GoalSave { IDLE, SAVING, SAVED, FAILED }

internal enum class AlertChange { IDLE, SAVING, BLOCKED, FAILED }

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val userPreferencesRepository: UserPreferencesRepository,
    private val appUpdateManager: AppUpdateManager,
    private val cycleAlert: CycleAlert,
    private val usage: UsageRepository,
    private val database: YomzanDatabase
) : ViewModel() {

    internal val overrides: StateFlow<Map<String, CustomAppOverride>?> = usage.getAllAppOverrides()
        .map { list -> list.associateBy { it.packageName } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    internal suspend fun saveAppGoal(value: CustomAppOverride) {
        val latest = usage.getAppOverride(value.packageName).first() ?: CustomAppOverride(value.packageName)
        usage.saveAppOverride(latest.copy(dailyLimitMinutes = value.dailyLimitMinutes))
    }

    val userSettings: StateFlow<UserSettings> = userPreferencesRepository.userSettingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    private val _alertChange = MutableStateFlow(AlertChange.IDLE)
    internal val alertChange = _alertChange.asStateFlow()

    fun setCycleAlertEnabled(enabled: Boolean) {
        if (_alertChange.value == AlertChange.SAVING) return
        _alertChange.value = AlertChange.SAVING
        viewModelScope.launch {
            _alertChange.value = try {
                if (cycleAlert.setEnabled(enabled)) AlertChange.IDLE else AlertChange.BLOCKED
            } catch (_: IOException) {
                AlertChange.FAILED
            } catch (_: SecurityException) {
                AlertChange.BLOCKED
            }
        }
    }

    private val _dataActionMessage = MutableStateFlow<Int?>(null)
    val dataActionMessage: StateFlow<Int?> = _dataActionMessage.asStateFlow()

    private val _erasing = MutableStateFlow(false)
    val erasing = _erasing.asStateFlow()
    private val _goalSave = MutableStateFlow(GoalSave.IDLE)
    internal val goalSave = _goalSave.asStateFlow()

    fun acknowledgeMessage() { _dataActionMessage.value = null }

    private fun updateAppearance(save: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                save()
            } catch (_: IOException) {
                _dataActionMessage.value = R.string.settings_save_failed
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) = updateAppearance { userPreferencesRepository.updateThemeMode(mode) }

    fun setAccentColor(accent: AccentColorPreset) = updateAppearance { userPreferencesRepository.updateAccentColor(accent) }

    fun resetGoalSave() {
        if (_goalSave.value != GoalSave.SAVING) _goalSave.value = GoalSave.IDLE
    }

    internal fun saveGoal(goal: DailyGoal, value: Int) {
        if (_goalSave.value == GoalSave.SAVING || (value != 0 && value !in goal.range)) return
        _goalSave.value = GoalSave.SAVING
        viewModelScope.launch {
            _goalSave.value = try {
                when (goal) {
                    DailyGoal.SCREEN -> userPreferencesRepository.updateDailyGoalMinutes(value)
                    DailyGoal.DATA -> userPreferencesRepository.updateDailyDataBudgetMb(value)
                }
                GoalSave.SAVED
            } catch (_: IOException) {
                GoalSave.FAILED
            }
        }
    }

    fun clearUsageData() {
        if (!_erasing.compareAndSet(false, true)) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                database.eraseHistory()
                cycleAlert.dismiss()
                _dataActionMessage.value = R.string.history_cleared
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _dataActionMessage.value = R.string.history_clear_failed
            } finally {
                _erasing.value = false
            }
        }
    }

    internal val updateState = appUpdateManager.updateState

    fun checkForUpdates() = appUpdateManager.openUpdates()
}
