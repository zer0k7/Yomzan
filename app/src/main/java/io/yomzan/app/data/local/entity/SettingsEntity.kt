package io.yomzan.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import io.yomzan.app.domain.model.*
import java.time.LocalDate

@Entity(tableName = "user_settings")
data class SettingsEntity(
    @PrimaryKey val id: Int = 1,
    val theme: String,
    val accent: String,
    val onboarded: Boolean,
    val screenMinutes: Int,
    val dataMb: Int,
    val startDay: Long,
    val interval: String,
    val allowanceGb: Int,
    val warning: Boolean,
    val lastAlert: Long?
) {
    fun settings() = UserSettings(
        themeMode = ThemeMode.valueOf(theme),
        accentColor = AccentColorPreset.valueOf(accent),
        isOnboardingCompleted = onboarded,
        dailyGoalMinutes = screenMinutes,
        dailyDataBudgetMb = dataMb,
        billingPlan = BillingPlan(LocalDate.ofEpochDay(startDay), BillingInterval.valueOf(interval), allowanceGb),
        cycleAlertEnabled = warning && allowanceGb > 0
    )

    companion object {
        fun from(value: UserSettings, lastAlert: Long?) = SettingsEntity(
            theme = value.themeMode.name, accent = value.accentColor.name,
            onboarded = value.isOnboardingCompleted, screenMinutes = value.dailyGoalMinutes,
            dataMb = value.dailyDataBudgetMb, startDay = value.billingPlan.start.toEpochDay(),
            interval = value.billingPlan.interval.name, allowanceGb = value.billingPlan.allowanceGb,
            warning = value.cycleAlertEnabled, lastAlert = lastAlert
        )
    }
}
