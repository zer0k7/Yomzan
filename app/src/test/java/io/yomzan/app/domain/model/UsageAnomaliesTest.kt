package io.yomzan.app.domain.model

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class UsageAnomaliesTest {
    private val day = LocalDate.of(2028, 3, 1)
    private val dates = comparisonDates(day)
    private val hour = 3_600_000L
    private val mb = BillingPlan.BYTES_PER_MB

    @Test fun comparesOnlyTheSameWeekdayAndRequiresBothThresholds() {
        val history = dates.associateWith { hour } + mapOf(
            day.minusDays(1) to 20 * hour, day.plusDays(1) to 10 * hour, day.minusWeeks(5) to 9 * hour)
        fun result(value: Long) = usageAnomalies(day, history + (day to value),
            emptyMap(), emptyMap()).totals.first()
        assertTrue(result(hour + hour / 2).unusual)
        assertFalse(result(hour + hour / 2 - 1).unusual)
        assertEquals(dates, result(hour).prior.keys.toList())
        assertFalse(UsageComparison(AnomalyMetric.SCREEN, 4 * hour,
            dates.associateWith { 3 * hour }).unusual)
        assertFalse(UsageComparison(AnomalyMetric.SCREEN, 2 * hour,
            history.filterKeys { it in dates } + (dates.first() to 2 * hour)).unusual)
    }

    @Test fun measuredZeroMissingAndPartialHistoryStayDistinct() {
        val prior = dates.take(3).associateWith { 0L }
        fun checkMobile(readings: Map<LocalDate, Long>) =
            usageAnomalies(day, emptyMap(), readings, emptyMap()).totals.last()
        val spike = prior + (day to 100 * mb)
        assertTrue(checkMobile(spike).unusual)
        assertFalse(checkMobile(prior + (day to 100 * mb - 1)).unusual)
        assertNull(checkMobile(spike - dates.first()).median)
        assertNull(checkMobile(prior).actual)
        assertFalse(checkMobile(prior).unusual)
        assertFalse(checkMobile(prior + (day to 0L)).unusual)
    }

    @Test fun appsMatchByPackageAndOnlyVerifiedAbsencesCountAsZero() {
        val removed = AppObservation("Reader", hour / 4, true)
        val prior = dates.take(3).associateWith { mapOf("other" to removed) }
        val apps = prior + (day to mapOf("reader" to removed, "small" to removed.copy(millis = hour / 4 - 1)))
        val report = usageAnomalies(day, emptyMap(), emptyMap(), apps)
        assertEquals(removed, report.apps.single().app)
        assertEquals(0L, requireNotNull(report.apps.single().median))
        assertEquals(1, report.count)
        assertTrue(usageAnomalies(day, emptyMap(), emptyMap(), apps - dates.first()).apps.isEmpty())
        assertFalse(usageAnomalies(day, emptyMap(), emptyMap(), prior).appsVerified)
    }
}
