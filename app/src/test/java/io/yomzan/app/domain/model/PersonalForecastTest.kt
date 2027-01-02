package io.yomzan.app.domain.model

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class PersonalForecastTest {
    private val target = LocalDate.of(2026, 3, 1)
    private fun history(count: Int, value: (Int) -> Long) =
        (2 until count + 2).associate { target.minusDays(it.toLong()) to value(it) }

    @Test fun requiresSevenCompleteDaysIncludingYesterday() {
        assertNull(PersonalForecast.predict(history(6) { 0L }, target))
        assertNull(PersonalForecast.predict(history(20) { 1L } - target.minusDays(2), target))
        val zero = requireNotNull(PersonalForecast.predict(history(7) { 0L }, target))
        assertEquals(0L, zero.value)
        assertNull(zero.validationError)
    }

    @Test fun ignoresTodayFutureAndExpiredInputsAndCountsEachDateOnce() {
        val clean = history(60) { 300L }
        val contaminated = clean + mapOf(target to 900L, target.minusDays(1) to 8000L,
            target.plusDays(1) to 500L, target.minusDays(80) to 600L)
        val result = requireNotNull(PersonalForecast.predict(contaminated, target))
        assertEquals(PersonalForecast.predict(clean, target), result)
        assertEquals(28, result.observations)
        assertEquals(300L, result.value)
        assertEquals(ForecastMethod.AVERAGE, result.method)
        assertEquals(0L, requireNotNull(result.validationError))
    }

    @Test fun weekdayLearnsRepeatedPatternFromPastTrials() {
        val pattern = history(56) { if (it % 7 == 0) 900L else 100L }
        val result = requireNotNull(PersonalForecast.predict(pattern, target))
        assertEquals(ForecastMethod.WEEKDAY, result.method)
        assertEquals(900L, result.value)
        assertEquals(14, result.comparisons)
        assertEquals(0L, requireNotNull(result.validationError))
        assertTrue(requireNotNull(result.baselineError) > 0L)
    }

    @Test fun trendMustOutperformSimpleAverage() {
        val trend = history(56) { (60 - it) * 100L }
        val result = requireNotNull(PersonalForecast.predict(trend, target))
        assertEquals(ForecastMethod.RECENT, result.method)
        assertTrue(requireNotNull(result.validationError) < requireNotNull(result.baselineError))
    }

    @Test fun sustainedChangesInEitherDirectionUseTheLatestMedianAfterTwoTrials() {
        for ((before, after) in listOf(100L to 120L, 100L to 150L, 100L to 70L, 100L to 0L, 0L to 100L)) {
            val changed = history(56) { if (it <= 9) after else before }
            val result = requireNotNull(PersonalForecast.predict(changed, target))
            assertEquals(ForecastMethod.ADAPTIVE, result.method)
            assertEquals(after, result.value)
            assertEquals(14, result.comparisons)
            assertTrue(requireNotNull(result.validationError) < requireNotNull(result.baselineError))
            val partial = changed + mapOf(target.minusDays(1) to before, target to before)
            assertEquals(result, PersonalForecast.predict(partial, target))
        }
    }

    @Test fun isolatedPeaksGapsSmallChangesAndShortRunsDoNotTriggerAdaptation() {
        val shifted = history(56) { if (it <= 9) 200L else 100L }
        for (input in listOf(
            history(56) { if (it == 2) 10_000L else 100L },
            history(56) { if (it <= 9) 119L else 100L },
            history(56) { if (it <= 8) 200L else 100L },
            shifted - target.minusDays(5),
            shifted - target.minusDays(14),
            shifted + (target.minusDays(2) to 100L)
        )) {
            assertNotEquals(ForecastMethod.ADAPTIVE, requireNotNull(PersonalForecast.predict(input, target)).method)
        }
    }

    @Test fun medianResistsOneLargeDownloadAndDoesNotPersistAfterTheReturnToNormal() {
        val changed = history(56) { if (it <= 10) 200L else 100L }
        val spike = changed + (target.minusDays(2) to 100_000L)
        val result = requireNotNull(PersonalForecast.predict(spike, target))
        assertEquals(ForecastMethod.ADAPTIVE, result.method)
        assertEquals(200L, result.value)
        val returned = spike + (target.minusDays(1) to 100L)
        assertNotEquals(ForecastMethod.ADAPTIVE, PersonalForecast.predict(returned, target.plusDays(1))?.method)
    }

    @Test fun showsTotalChangeAcrossAllAppsAndRequiresOppositeDirections() {
        val decrease = AppTimeDelta("First", -90L)
        val increase = AppTimeDelta("Second", 55L)
        val changes = listOf(decrease, increase, AppTimeDelta("Third", 20L))
        assertEquals(TimeShift(decrease, increase, -15L), timeShift(changes, -15L))
        assertNull(timeShift(listOf(increase), 55L))
    }
}
