package io.yomzan.app.domain.usecase

import io.yomzan.app.domain.model.BillingInterval
import io.yomzan.app.domain.model.BillingPlan
import io.yomzan.app.domain.model.CycleAlertPolicy
import io.yomzan.app.domain.model.UserSettings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CycleAlertPolicyTest {
    private val plan = BillingPlan(LocalDate.of(2025, 1, 31), BillingInterval.MONTHLY, 1)
    private val window = plan.windowAt(plan.startMillis)

    @Test
    fun silentByDefaultAndWhenDisabled() {
        assertFalse(UserSettings().cycleAlertEnabled)
        assertFalse(CycleAlertPolicy.isEligible(false, window, window.start, null))
    }

    @Test
    fun firstByteAtNinetyPercentIncludingFractionalAndLargeThresholds() {
        for (gb in listOf(1, 50, BillingPlan.ALLOWANCE_RANGE.last)) {
            val budget = plan.copy(allowanceGb = gb)
            val threshold = Math.ceil(budget.allowanceBytes * 0.9).toLong()
            assertFalse(CycleAlertPolicy.thresholdReached(threshold - 1, budget))
            assertTrue(CycleAlertPolicy.thresholdReached(threshold, budget))
            assertTrue(CycleAlertPolicy.thresholdReached(budget.allowanceBytes + 1, budget))
        }
    }

    @Test
    fun dismissalRetryAndReenablingDoNotPermitRepeats() {
        val sent = window.start
        assertTrue(CycleAlertPolicy.isEligible(true, window, sent, null))
        assertFalse(CycleAlertPolicy.isEligible(true, window, sent, sent))
        assertFalse(CycleAlertPolicy.isEligible(false, window, sent + 1, sent))
        assertFalse(CycleAlertPolicy.isEligible(true, window, window.end - 1, sent))
    }

    @Test
    fun editingPlanDoesNotRepeatAnAlertInsideItsNewDates() {
        val sent = plan.copy(start = LocalDate.of(2025, 2, 15)).startMillis
        val edited = BillingPlan(LocalDate.of(2025, 2, 1), BillingInterval.EVERY_28_DAYS, 5)
        assertFalse(CycleAlertPolicy.isEligible(true, edited.windowAt(sent), sent + 1, sent))
    }

    @Test
    fun renewalUnlocksNewWindowAndRejectsExpiredWork() {
        for (interval in BillingInterval.entries) {
            val budget = plan.copy(interval = interval)
            val current = budget.windowAt(budget.startMillis)
            val next = budget.windowAt(current.end)
            assertFalse(CycleAlertPolicy.isEligible(true, current, current.end, null))
            assertFalse(CycleAlertPolicy.isEligible(true, next, current.end - 1, null))
            assertTrue(CycleAlertPolicy.isEligible(true, next, current.end, current.end - 1))
            assertFalse(CycleAlertPolicy.isEligible(true, next, current.end, current.end))
        }
    }
}
