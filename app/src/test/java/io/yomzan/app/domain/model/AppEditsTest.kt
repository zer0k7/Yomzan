package io.yomzan.app.domain.model

import org.junit.Assert.*
import org.junit.Test

class AppEditsTest {
    private val initial = CustomAppOverride("maps", AppCategory.UTILITIES, dailyLimitMinutes = 45)

    @Test fun changingGoalPreservesLatestCategoryAndFlags() {
        val latest = initial.copy(customCategory = AppCategory.OTHER, isWifiPreferred = true, isDistraction = true)
        val edits = AppEdits(initial, initial.copy(dailyLimitMinutes = null))
        assertEquals(latest.copy(dailyLimitMinutes = null), edits.applyTo(latest))
    }

    @Test fun editingPreferenceDoesNotLockAnAutomaticCategory() {
        val edits = AppEdits(initial, initial.copy(isDistraction = true))
        assertEquals(CustomAppOverride("maps", isDistraction = true), edits.applyTo(null))
    }

    @Test fun changedValuesCanBeSwitchedOff() {
        val flagged = initial.copy(isDistraction = true, isWifiPreferred = true)
        val after = initial.copy(customCategory = AppCategory.EDUCATION)
        assertEquals(after, AppEdits(flagged, after).applyTo(flagged))
    }

    @Test fun onlyExplicitOffAllowsAMissingGoal() {
        assertTrue(DailyAppGoal.validDraft(null))
        listOf("", "0", "1450", "1.6").forEach { assertFalse(DailyAppGoal.validDraft(it)) }
        listOf("1", "60", "1440").forEach { assertTrue(DailyAppGoal.validDraft(it)) }
    }
}
