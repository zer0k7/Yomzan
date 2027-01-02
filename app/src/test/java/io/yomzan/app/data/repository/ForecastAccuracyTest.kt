package io.yomzan.app.data.repository

import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.data.local.dao.ForecastRow
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ForecastAccuracyTest {
    private val today = LocalDate.of(2028, 3, 1).atStartOfDay(DateTimeUtils.IST_ZONE_ID)
    private val tomorrow = today.plusDays(1).toInstant().toEpochMilli()

    private fun day(offset: Long, predicted: Long, actual: Long?, late: Boolean = false): ForecastResult {
        val target = today.minusDays(offset).toInstant().toEpochMilli()
        val created = if (late) target else target - 1
        return ForecastResult(ForecastRow(target, "mobile", created, predicted, "AVERAGE",
            7, 0, null, null), actual)
    }

    @Test fun windowsUseCalendarDaysAndExcludeLateAndPendingPredictions() {
        val pending = day(0, 500, null)
        val report = MetricReport(null, 0, false, listOf(
            day(15, 999, 0), day(14, 4, 4), day(8, 20, 0), day(7, 0, 10),
            day(4, 300, null), day(3, 40, 0, late = true), day(1, 8, 0), pending
        ))
        val week = report.accuracy(tomorrow, 7)
        assertEquals(pending, week.pending)
        assertEquals(3, week.days.size)
        assertEquals(2, week.completed)
        assertEquals(1, week.under)
        assertEquals(1, week.over)
        assertEquals(9L, requireNotNull(week.meanError))
        val fortnight = report.accuracy(tomorrow, 14)
        assertEquals(4, fortnight.completed)
        assertEquals(1, fortnight.exact)
        assertEquals(10L, requireNotNull(fortnight.meanError))
    }

    @Test fun missingAndMeasuredZeroHaveDifferentScores() {
        val report = MetricReport(null, 0, false, listOf(day(1, 0, null), day(8, 0, 0)))
        assertNull(report.accuracy(tomorrow, 7).meanError)
        val review = report.accuracy(tomorrow, 14)
        assertEquals(0L, requireNotNull(review.meanError))
        assertEquals(1, review.exact)
        assertEquals(1L, review.peak)
    }
}
