package io.yomzan.app.domain.model

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class NetworkSelectionTest {
    private val plan = BillingPlan(LocalDate.of(2026, 1, 31), BillingInterval.MONTHLY, 10)
    private val today = plan.startMillis
    private val mb = BillingPlan.BYTES_PER_MB
    private val cycle = NetworkSelection(today = today, period = DataPeriod.BILLING_CYCLE)
    private val window = cycle.window(plan)
    private val budget = MobileBudget(window, 3_072 * mb, plan.allowanceBytes, today)

    @Test
    fun transportRetainsUnattributedDataButSearchOnlyCountsMatchingApps() {
        val row = DataUsageInfo("music", "Music", wifiRxBytes = 10, mobileRxBytes = 15)
        val summary = DailyDataUsageSummary(today, totalWifiRxBytes = 25, totalMobileRxBytes = 50,
            appUsageList = listOf(row))
        val reading = NetworkReading(window, cycle.period, summary, null, summary, today)
        val mobile = cycle.copy(filter = DataFilter(networkType = NetworkTypeFilter.MOBILE))
        val selected = requireNotNull(reading.snapshot(mobile, plan))
        assertEquals(50L, selected.summary.grandTotalBytes)
        assertEquals(15L, selected.summary.appUsageList.single().totalBytes)
        val search = mobile.copy(filter = mobile.filter.copy(searchQuery = "music"))
        val filtered = requireNotNull(reading.snapshot(search, plan))
        assertEquals(15L, filtered.summary.grandTotalBytes)
        assertEquals(50L, filtered.periodMobileBytes)
        assertEquals(0L, filtered.summary.totalWifiBytes)
    }

    @Test
    fun planUsesRealRenewalAndNeverSpendsTheEstimate() {
        val estimate = requireNotNull(budget.afterDownload("1.5", true))
        assertEquals(LocalDate.of(2026, 2, 27), window.lastDate)
        assertEquals(5_632 * mb, estimate.remaining)
        assertEquals(estimate.remaining / 28, estimate.dailyShare)
        assertEquals(estimate, budget.afterDownload("1536", false))
        assertEquals(estimate, budget.afterDownload("1,5", true))
        assertEquals(7_168 * mb, budget.remaining)
        assertEquals(0L, budget.afterDownload("7", true)?.remaining)
        assertEquals(1_024 * mb, budget.afterDownload("8", true)?.excess)
    }

    @Test
    fun invalidOrExpiredEstimatesAreNotDisplayed() {
        for (value in listOf("", "0", "-1", "NaN", "1.2345", "99999999999999999")) {
            assertNull(budget.afterDownload(value, true))
        }
        assertNull(budget.copy(asOf = window.end).afterDownload("10", false))
    }

    @Test
    fun navigationResetsHourAndRejectsStaleExports() {
        val day = cycle.switch(DataPeriod.DAY)
        val hourly = day.copy(filter = DataFilter(selectedHour = 7))
        val full = DailyDataUsageSummary(today, totalMobileRxBytes = 700)
        val partial = DailyDataUsageSummary(today, totalMobileRxBytes = 70)
        val reading = NetworkReading(day.window(plan), day.period, full, 7, partial, today)
        assertEquals(70L, reading.snapshot(hourly, plan)?.summary?.totalMobileBytes)
        assertNull(reading.snapshot(day, plan))
        assertNull(reading.snapshot(hourly.move(false, plan), plan))
        assertNull(hourly.move(false, plan).filter.selectedHour)
        assertEquals(cycle, cycle.move(false, plan).move(true, plan))
        assertEquals(cycle, cycle.move(true, plan))
    }

    @Test
    fun incompleteCountersDoNotOfferAnAllowanceForecast() {
        val summary = DailyDataUsageSummary(today, incomplete = true)
        val reading = NetworkReading(window, cycle.period, summary, null, summary, today)
        assertNull(reading.budget(UserSettings(billingPlan = plan)))
    }

    @Test
    fun separateUidsForOnePackageProduceASingleRowWithoutLosingTraffic() {
        val first = DataUsageInfo("mail", "Mail", wifiRxBytes = 150, mobileTxBytes = 50)
        val second = DataUsageInfo("mail", "Mail", wifiTxBytes = 120, mobileRxBytes = 80)
        val row = mergeNetworkApps(listOf(first, second)).single()
        assertEquals(400L, row.totalBytes)
        assertEquals(270L, row.wifiTotalBytes)
        assertEquals(130L, row.mobileTotalBytes)
    }

    @Test fun independentOptionalLimitsKeepCycleAndTraffic() {
        val unlimited = plan.copy(allowanceGb = 0)
        val prefs = UserSettings(billingPlan = unlimited)
        assertEquals(0, prefs.dailyGoalMinutes)
        assertEquals(0, prefs.dailyDataBudgetMb)
        assertFalse(UserSettings().billingPlan.hasAllowance)
        assertEquals(window, cycle.window(unlimited))
        assertFalse(CycleAlertPolicy.thresholdReached(Long.MAX_VALUE, unlimited))
        val usage = DailyDataUsageSummary(today, totalMobileRxBytes = mb)
        val reading = NetworkReading(window, cycle.period, usage, null, usage, today)
        assertEquals(mb, reading.snapshot(cycle, unlimited)?.summary?.totalMobileBytes)
        assertNull(reading.budget(prefs.copy(dailyDataBudgetMb = 500)))
        assertEquals(plan.allowanceBytes, reading.budget(prefs.copy(billingPlan = plan))?.allowance)
        val daily = reading.copy(period = DataPeriod.DAY, window = ReportWindow.dates(today))
        assertNull(daily.budget(prefs.copy(billingPlan = plan)))
        assertEquals(500 * mb, daily.budget(prefs.copy(dailyDataBudgetMb = 500))?.allowance)
        assertEquals(0, recordedGoals(0, plan.start, mapOf(plan.start.minusDays(1) to 0L)).goalsMetLastWeek)
    }
}
