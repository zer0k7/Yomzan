package io.yomzan.app.domain.model

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class PersonalExperimentTest {
    private val start = LocalDate.of(2028, 2, 27)
    private val goal = ExperimentGoal(ExperimentMetric.SCREEN, 60)
    private val minute = 60_000L

    @Test fun scheduledAndPartialDaysNeverCountEvenWithLiveReadings() {
        val values = mapOf(start to 0L, start.plusDays(1) to 5L)
        for (today in listOf(start.minusDays(1), start)) {
            val result = evaluateExperiment(goal, start, today, values)
            assertEquals(0, result.recorded)
            assertEquals(0, result.met)
            assertNull(result.change)
        }
        val next = evaluateExperiment(goal, start, start.plusDays(1), values)
        assertEquals(1, next.met)
        assertNull(next.change)
    }

    @Test fun matchesOnlyCompletePairsAndHandlesLeapDay() {
        val values = mapOf(start.minusWeeks(1) to 80 * minute,
            start to 60 * minute, start.plusDays(2) to 61 * minute,
            start.minusDays(6) to 70 * minute, start.plusWeeks(1) to 0L)
        val result = evaluateExperiment(goal, start, start.plusWeeks(1), values)
        assertTrue(result.finished)
        assertEquals(2, result.recorded)
        assertEquals(1, result.met)
        assertEquals(1, result.paired.size)
        assertEquals(-20 * minute, requireNotNull(result.change))
        assertEquals(LocalDate.of(2028, 3, 4), result.last)
    }

    @Test fun distinguishesAppReductionFromTimeInOtherApps() {
        val app = ExperimentGoal(ExperimentMetric.APP, 30, "reader", "Reader")
        val prior = start.minusWeeks(1)
        val report = evaluateExperiment(app, start, start.plusDays(1),
            mapOf(prior to 120 * minute, start to 30 * minute),
            mapOf(prior to 180 * minute, start to 165 * minute))
        assertEquals(-90 * minute, requireNotNull(report.change))
        assertEquals(75 * minute, requireNotNull(report.otherAppsChange))
    }

    @Test fun mobileCountsExactByteLimitAndZeroGoalRequiresRealZero() {
        val mobile = ExperimentGoal(ExperimentMetric.MOBILE, 1)
        val days = mapOf(start to BillingPlan.BYTES_PER_MB, start.plusDays(1) to BillingPlan.BYTES_PER_MB + 1,
            start.plusDays(2) to 0L)
        assertEquals(2, evaluateExperiment(mobile, start, start.plusWeeks(1), days).met)
        assertEquals(1, evaluateExperiment(mobile.copy(limit = 0), start, start.plusWeeks(1), days).met)
    }
}
