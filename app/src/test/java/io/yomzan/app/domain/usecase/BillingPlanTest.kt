package io.yomzan.app.domain.usecase

import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.data.export.writeReportCsv
import io.yomzan.app.domain.model.*
import org.junit.Assert.*
import org.junit.Test
import java.io.StringWriter
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

class BillingPlanTest {
    private val first = LocalDate.of(2026, 12, 27)
    private val monthly = BillingPlan(first, BillingInterval.MONTHLY, 40)
    private val fourWeeks = monthly.copy(interval = BillingInterval.EVERY_28_DAYS)

    @Test
    fun sameStartHasDistinctRenewals() {
        val month = monthly.windowAt(monthly.startMillis)
        val fixed = fourWeeks.windowAt(fourWeeks.startMillis)
        assertEquals(first, month.firstDate)
        assertEquals(first, fixed.firstDate)
        assertEquals(LocalDate.of(2027, 1, 26), month.lastDate)
        assertEquals(LocalDate.of(2027, 1, 23), fixed.lastDate)
        assertEquals(28, DateTimeUtils.getDaysInRange(fixed.start, fixed.end).size)
        assertEquals(40L * 1024 * 1024 * 1024, fourWeeks.allowanceBytes)
    }

    @Test
    fun newCycleStartsAtExactIndianMidnight() {
        val renewal = Instant.parse("2027-01-23T18:30:00Z").toEpochMilli()
        assertEquals(first, fourWeeks.windowAt(renewal - 1).firstDate)
        assertEquals(renewal, fourWeeks.windowAt(renewal).start)
        assertEquals(first.plusDays(28), fourWeeks.windowAt(renewal).firstDate)
    }

    @Test
    fun everyDayBelongsToExactlyOneCycleAndNavigationIsReversible() {
        for (interval in BillingInterval.entries) {
            for (day in 28..31) {
                val plan = BillingPlan(LocalDate.of(2024, 1, day), interval, 1)
                for (offset in -400L..800L) {
                    val date = plan.start.plusDays(offset)
                    val time = date.atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()
                    val range = ReportWindow.forData(DataPeriod.BILLING_CYCLE, time, plan)
                    assertTrue(time in range.start until range.end)
                    assertEquals(range.start, plan.windowAt(range.start - 1).end)
                    assertEquals(range.end, plan.windowAt(range.end).start)
                    assertEquals(range, plan.windowAt(range.end - 1))
                    if (interval == BillingInterval.EVERY_28_DAYS) {
                        assertEquals(27L, ChronoUnit.DAYS.between(range.firstDate, range.lastDate))
                    }
                }
            }
        }
    }

    @Test
    fun legacyDay31DoesNotDriftAfterFebruary() {
        val plan = BillingPlan.monthly(31, 30, LocalDate.of(2025, 3, 2))
        assertEquals(31, plan.start.dayOfMonth)
        val feb = plan.windowAt(plan.windowAt(plan.startMillis).end)
        assertEquals(LocalDate.of(2025, 2, 28), feb.firstDate)
        assertEquals(LocalDate.of(2025, 3, 31), plan.windowAt(feb.end).firstDate)
        assertEquals(30, plan.allowanceGb)
    }

    @Test
    fun allowanceIncludesTodayAndShowsOverageWithoutClippingPercent() {
        val window = fourWeeks.windowAt(fourWeeks.startMillis)
        val budget = MobileBudget(window, 200, 3000, window.start)
        assertEquals(28L, budget.daysLeft)
        assertEquals(100L, budget.dailyShare)
        assertNull(budget.projectedExhaustion)
        assertEquals(2800L, budget.copy(asOf = window.end - 1).dailyShare)
        val over = budget.copy(used = 4500)
        assertEquals(150, over.percent)
        assertEquals(1500L, over.overage)
        assertEquals(0L, over.remaining)
        assertEquals(1f, over.progress, 0f)
        assertFalse(budget.copy(asOf = window.end).active)
    }

    @Test
    fun calendarMonthAndCycleAreIndependentAndExportUsesInclusiveDates() {
        val cycle = ReportWindow.forData(DataPeriod.BILLING_CYCLE, fourWeeks.startMillis, fourWeeks)
        val month = ReportWindow.forData(DataPeriod.MONTH, fourWeeks.startMillis, fourWeeks)
        assertEquals(1, month.firstDate.dayOfMonth)
        assertEquals(31, month.lastDate.dayOfMonth)
        val summary = DailyDataUsageSummary(cycle.start, totalMobileRxBytes = 600,
            appUsageList = listOf(DataUsageInfo("one", "One", mobileRxBytes = 150)))
        val source = ReportSnapshot.Network(cycle, summary, DataFilter())
        val filter = DataFilter(searchQuery = "one")
        val filtered = source.copy(summary = summary.filtered(filter), filter = filter)
        assertEquals(600L, filtered.periodMobileBytes)
        assertEquals(150L, filtered.summary.totalMobileBytes)
        val csv = StringWriter().apply { writeReportCsv(filtered) }.toString()
        assertTrue(csv.contains("2026-12-27"))
        assertTrue(csv.contains("2027-01-23"))
        assertFalse(csv.contains("2027-01-24"))
    }
}
