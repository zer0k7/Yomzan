package io.yomzan.app.domain.model

import java.time.LocalDate
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class HabitDriftTest {
    private val today = LocalDate.of(2027, 1, 6)
    private val first = today.minusWeeks(4)
    private val minute = TimeUnit.MINUTES.toMillis(1)
    private fun history(vararg values: Int) = (0 until 28).associate { offset ->
        first.plusDays(offset.toLong()) to values[offset / 7] * minute
    }

    @Test fun detectsSustainedChangeAndResistsOutliers() {
        val days = history(30, 35, 40, 45) + mapOf(first to 900 * minute, today to 0L)
        val result = habitDrift(DriftMetric.SCREEN, today, days)
        assertEquals(DriftDirection.RISING, result.direction)
        assertEquals(15 * minute, result.change)
        assertEquals(28, result.readings)
        assertEquals(7, result.matched)
        assertEquals(first, result.weeks.first().start)
        assertEquals(DriftDirection.FALLING,
            habitDrift(DriftMetric.NIGHT, today, history(8, 6, 5, 3)).direction)
    }

    @Test fun rejectsReversalsSingleSpikesAndSmallChanges() {
        for (days in listOf(history(30, 50, 40, 60), history(15, 15, 15, 90),
            history(10, 11, 12, 13), history(400, 405, 410, 420))) {
            assertEquals(DriftDirection.MIXED, habitDrift(DriftMetric.SCREEN, today, days).direction)
        }
    }

    @Test fun matchesWeekdaysAcrossWeeksAndNeverFillsGaps() {
        val days = history(0, 10, 20, 30).toMutableMap()
        for (i in 0L..2L) days.remove(first.plusWeeks(i).plusDays(i))
        days[first.plusDays(3)] = 4 * minute
        days[first.plusDays(4)] = 6 * minute
        days[first.plusDays(5)] = 8 * minute
        val result = habitDrift(DriftMetric.SCREEN, today, days)
        assertEquals(4, result.matched)
        assertEquals(5 * minute, result.weeks.first().median)
        days.remove(first.plusDays(3))
        val sparse = habitDrift(DriftMetric.SCREEN, today, days)
        assertEquals(DriftDirection.INSUFFICIENT, sparse.direction)
        assertTrue(sparse.weeks.isEmpty())
    }

    @Test fun mobileUsesBytesAndSupportsZeroBaseline() {
        val unit = 1024L * 1024L
        fun mobile(last: Int) = habitDrift(DriftMetric.MOBILE, today,
            history(0, 10, 20, last).mapValues { it.value / minute * unit })
        assertEquals(DriftDirection.RISING, mobile(50).direction)
        assertEquals(DriftDirection.MIXED, mobile(49).direction)
    }

    @Test fun joinsOnlyAdjacentEveningAndMorningAcrossYearBoundary() {
        val morning = LocalDate.of(2027, 1, 1)
        val hours = mapOf(
            morning.minusDays(1) to MidnightHours(4 * minute, 20 * minute),
            morning to MidnightHours(15 * minute, 10 * minute),
            morning.plusDays(1) to MidnightHours(61 * minute, 0L),
            morning.plusDays(3) to MidnightHours(0L, 0L)
        )
        assertEquals(mapOf(morning to 35 * minute), nightTotals(hours))
    }
}
