package io.yomzan.app.ui.onboarding

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.yomzan.app.core.util.PermissionHelper
import io.yomzan.app.data.local.preferences.UserPreferencesRepository
import io.yomzan.app.domain.model.AccentColorPreset
import io.yomzan.app.domain.model.ThemeMode
import io.yomzan.app.domain.model.UserSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

enum class SetupSave { IDLE, SAVING, FAILED }

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val userPreferencesRepository: UserPreferencesRepository,
    private val savedState: SavedStateHandle
) : ViewModel() {

    private companion object { const val STEP_KEY = "setup_step" }

    val currentStep = savedState.getStateFlow(STEP_KEY, OnboardingStep.WELCOME)
    private val save = MutableStateFlow(SetupSave.IDLE)
    val saveState = save.asStateFlow()

    val userSettings: StateFlow<UserSettings> = userPreferencesRepository.userSettingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = UserSettings()
        )

    fun advance(from: OnboardingStep) {
        if (currentStep.value != from || save.value == SetupSave.SAVING) return
        savedState[STEP_KEY] = OnboardingStep.entries.getOrNull(from.ordinal + 1) ?: return
    }

    fun previousStep() {
        if (save.value == SetupSave.SAVING) return
        save.value = SetupSave.IDLE
        savedState[STEP_KEY] = OnboardingStep.entries.getOrNull(currentStep.value.ordinal - 1) ?: return
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            userPreferencesRepository.updateThemeMode(mode)
        }
    }

    fun setAccentColor(accent: AccentColorPreset) {
        viewModelScope.launch {
            userPreferencesRepository.updateAccentColor(accent)
        }
    }

    fun completeOnboarding(context: Context) {
        if (currentStep.value != OnboardingStep.APPEARANCE || save.value == SetupSave.SAVING) return
        if (!PermissionHelper.hasUsageStatsPermission(context)) {
            savedState[STEP_KEY] = OnboardingStep.USAGE_ACCESS
            return
        }
        save.value = SetupSave.SAVING
        viewModelScope.launch {
            try {
                userPreferencesRepository.setOnboardingCompleted(true)
            } catch (_: IOException) {
                save.value = SetupSave.FAILED
            }
        }
    }
}
