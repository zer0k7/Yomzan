package io.yomzan.app.domain.model

import io.yomzan.app.core.util.DateTimeUtils
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class WeeklyReviewTest {
    private val today = LocalDate.of(2027, 1, 3)
    private val week = ReviewWeek(today)
    private val mb = BillingPlan.BYTES_PER_MB

    @Test fun lastSevenFullIstDatesAndNavigation() {
        assertEquals(LocalDate.of(2026, 12, 27), week.dates.first())
        assertEquals(today.minusDays(1), week.dates.last())
        assertEquals(7, week.dates.size)
        assertEquals(week.window.start, week.previous().window.end)
        assertEquals(week, week.previous().next(today))
        assertEquals(week, week.next(today))
        assertEquals(0, DateTimeUtils.toZonedDateTime(week.window.end).hour)
        assertEquals(19800, DateTimeUtils.toZonedDateTime(week.window.end).offset.totalSeconds)
    }

    @Test fun matchingWeekdaysAndIndependentCoverage() {
        val report = WeeklyReview(week, mapOf(
            today to ReviewDay(99999, 9999),
            today.minusDays(1) to ReviewDay(60000, 20 * mb, 0),
            today.minusDays(2) to ReviewDay(120000, null, null),
            today.minusDays(3) to ReviewDay(null, 10 * mb, mb),
            today.minusDays(8) to ReviewDay(120000, null, mb),
            today.minusDays(10) to ReviewDay(60000, 0, null)
        ), UserSettings(dailyGoalMinutes = 1, dailyDataBudgetMb = 10))
        assertEquals(WeekMetric(180000L, 2, -60000L, 1, 60000L, 1), report.screen)
        assertEquals(WeekMetric(30 * mb, 2, 10 * mb, 1, 10 * mb, 1), report.mobile)
        assertEquals(WeekMetric(mb, 2, -mb, 1, null, 0), report.wifi)
        assertEquals(today.minusDays(2), report.busiest)
    }

    @Test fun missingIsNotZeroAndDisabledGoalsStayOff() {
        assertTrue(WeeklyReview(week, emptyMap(), UserSettings()).empty)
        val report = WeeklyReview(week, mapOf(week.dates.first() to ReviewDay(0)), UserSettings())
        assertFalse(report.empty)
        assertNull(report.busiest)
        assertNull(report.screen.goal)
        assertNull(report.screen.change)
        assertNull(report.mobile.total)
        assertEquals(0L, report.screen.total)
    }
}
