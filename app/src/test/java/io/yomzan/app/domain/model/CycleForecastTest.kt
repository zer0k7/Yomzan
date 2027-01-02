package io.yomzan.app.domain.model

import io.yomzan.app.core.util.DateTimeUtils
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class CycleForecastTest {
    private val gb = 1024L * BillingPlan.BYTES_PER_MB
    private val start = LocalDate.of(2028, 1, 31)
    private val plan = BillingPlan(start, BillingInterval.EVERY_28_DAYS, 10)
    private fun history(today: LocalDate = start, amount: Long = gb) =
        (1L..56L).associate { today.minusDays(it) to amount }

    private fun reading(active: BillingPlan = plan, today: LocalDate = start,
                        todayBytes: Long = gb / 2, hour: Int = 12): NetworkReading {
        val zone = DateTimeUtils.IST_ZONE_ID
        val now = today.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        val window = active.windowAt(now)
        val days = generateSequence(window.firstDate) { it.plusDays(1) }.takeWhile { it <= today }.map {
            DailyDataUsageSummary(it.atStartOfDay(zone).toInstant().toEpochMilli(),
                totalMobileRxBytes = if (it == today) todayBytes else gb,
                totalWifiRxBytes = 8 * gb, totalHotspotBytes = gb / 4)
        }.toList()
        val summary = aggregateDays(window.start, days)
        return NetworkReading(window, DataPeriod.BILLING_CYCLE, summary, null, summary, now)
    }

    @Test fun noonAddsOnlyRemainingHoursAndNeverAddsHotspotOrWifiTwice() {
        val current = reading()
        val result = requireNotNull(cycleForecast(plan, current, history()))
        assertEquals(28, result.days.size)
        assertEquals(gb / 2, result.days.first().additionalBytes)
        assertEquals(28 * gb, requireNotNull(result.projectedTotal))
        assertEquals(start.plusDays(9), result.exhaustion)
        assertEquals(start.plusDays(7), result.exhaustionAfter(2 * gb))
        assertEquals(start, result.exhaustionAfter(9 * gb))
        assertEquals(gb / 2, result.used)
        assertEquals(start.plusDays(9), result.exhaustion)
        assertFalse(result.matches(current, plan.copy(allowanceGb = 20)))
        assertFalse(result.matches(current.copy(asOf = current.asOf + 1), plan))
    }

    @Test fun monthEndKeepsOriginalAnchorAfterLeapFebruary() {
        val monthly = plan.copy(interval = BillingInterval.MONTHLY, allowanceGb = 100)
        val leap = LocalDate.of(2028, 2, 29)
        val last = leap.minusDays(1)
        val prior = requireNotNull(cycleForecast(monthly, reading(monthly, last), history(last)))
        assertEquals(last, prior.days.single().date)
        assertEquals(29 * gb, requireNotNull(prior.projectedTotal))
        val current = requireNotNull(cycleForecast(monthly, reading(monthly, leap, 0L, 0), history(leap)))
        assertEquals(31, current.days.size)
        assertEquals(gb, current.days.first().additionalBytes)
        assertEquals(LocalDate.of(2028, 3, 30), current.days.last().date)
        assertNull(current.exhaustion)
    }

    @Test fun noCapAndZeroConsumptionNeverInventADeadline() {
        val unlimited = plan.copy(allowanceGb = 0)
        val result = requireNotNull(cycleForecast(unlimited, reading(unlimited), history()))
        assertEquals(28 * gb, requireNotNull(result.projectedTotal))
        assertNull(result.exhaustion)
        assertNull(result.exhaustionAfter(100 * gb))
        val zero = requireNotNull(cycleForecast(plan, reading(todayBytes = 0), history(amount = 0L)))
        assertEquals(0L, requireNotNull(zero.projectedTotal))
        assertNull(zero.exhaustion)
        assertEquals(CycleCoverage.SPENT, cycleForecast(plan, reading(todayBytes = 10 * gb), history())?.coverage)
    }

    @Test fun gapsIncompleteReportsAndPastCyclesStaySeparate() {
        val tomorrow = start.plusDays(1)
        val current = reading(today = tomorrow)
        assertEquals(CycleCoverage.LEARNING, cycleForecast(plan, reading(), emptyMap())?.coverage)
        assertEquals(CycleCoverage.INCOMPLETE, cycleForecast(plan, current, history(tomorrow) - start)?.coverage)
        assertEquals(CycleCoverage.INCOMPLETE, cycleForecast(plan, current, history(tomorrow, 0L))?.coverage)
        assertNull(cycleForecast(plan, current.copy(full = current.full.copy(incomplete = true)), history()))
        assertNull(cycleForecast(plan, current.copy(period = DataPeriod.DAY), history()))
        assertNull(cycleForecast(plan, current.copy(asOf = current.window.end), history()))
        assertNull(cycleForecast(plan, reading(today = start.minusDays(1)), history()))
    }

    @Test fun invalidDaysCannotTriggerAProjectionOrSpentStatus() {
        for (amount in listOf(gb, 10 * gb)) {
            val current = reading(todayBytes = amount)
            val point = current.full.multiDayDataPoints.single()
            val extra = point.copy(dateEpochMillis = current.window.end, mobileBytes = 0L)
            for (points in listOf(listOf(point, point), listOf(point, extra),
                listOf(point.copy(dateEpochMillis = point.dateEpochMillis + 1)))) {
                val invalid = current.copy(full = current.full.copy(multiDayDataPoints = points))
                assertEquals(CycleCoverage.INCOMPLETE, cycleForecast(plan, invalid, history())?.coverage)
            }
        }
    }

    @Test fun changedUsageSetsTheDailyRateWithoutRewritingMeasuredBytes() {
        val changed = history().mapValues { (date, _) ->
            if (date >= start.minusDays(8)) 2 * gb else gb
        }
        val result = requireNotNull(cycleForecast(plan, reading(), changed))
        assertEquals(ForecastMethod.ADAPTIVE, result.estimate?.method)
        assertEquals(gb / 2, result.used)
        assertEquals(gb, result.days.first().additionalBytes)
        assertTrue(result.days.drop(1).all { it.additionalBytes == 2 * gb })
        assertEquals(55 * gb + gb / 2, requireNotNull(result.projectedTotal))
    }

    @Test fun weekdayPatternIsFrozenAcrossFutureCalendar() {
        val weekly = history().mapValues { (date, _) ->
            if (date.dayOfWeek == start.dayOfWeek) 2 * gb else gb
        }
        val result = requireNotNull(cycleForecast(plan, reading(), weekly))
        assertEquals(ForecastMethod.WEEKDAY, result.estimate?.method)
        assertEquals(gb, result.days.first().additionalBytes)
        assertEquals(gb, result.days[1].additionalBytes)
        assertEquals(2 * gb, result.days[7].additionalBytes)
    }
}
