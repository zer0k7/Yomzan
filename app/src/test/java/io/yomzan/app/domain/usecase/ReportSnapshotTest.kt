package io.yomzan.app.domain.usecase

import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.data.export.writeReportCsv
import io.yomzan.app.domain.model.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringWriter
import java.time.LocalDate

class ReportSnapshotTest {
    private fun day(date: String) =
        LocalDate.parse(date).atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()

    @Test
    fun pickerRepresentsTheSelectedIndianDayInUtc() {
        val start = day("2024-01-01")
        val picked = pickerDate(start)
        assertEquals("2024-01-01T00:00:00Z", java.time.Instant.ofEpochMilli(picked).toString())
        assertEquals(start, DateTimeUtils.getStartOfDay(picked))
    }

    @Test
    fun billingCycleClampsEachBoundaryIndependently() {
        val cycle = ReportWindow.forData(DataPeriod.BILLING_CYCLE, day("2024-03-15"), BillingPlan.monthly(31))
        assertEquals(day("2024-02-29"), cycle.start)
        assertEquals(day("2024-03-31"), cycle.end)
        assertEquals("2024-03-30", cycle.lastDate.toString())
    }

    @Test
    fun weekLabelAndCsvExcludeTheFollowingMonday() {
        val week = ReportWindow.forData(DataPeriod.WEEK, day("2024-03-16"), BillingPlan.monthly())
        assertEquals(day("2024-03-11"), week.start)
        assertEquals(day("2024-03-18"), week.end)
        assertEquals("2024-03-17", week.lastDate.toString())
        assertTrue(week.label.endsWith("17 Mar 2024"))
    }

    @Test
    fun networkTotalsAndCsvUseOnlyVisibleAppsAndTransport() {
        val window = ReportWindow.dates(day("2020-04-25"))
        val filter = DataFilter(searchQuery = "mail", networkType = NetworkTypeFilter.WIFI, selectedHour = 6)
        val apps = listOf(
            DataUsageInfo("mail", "Mail", wifiRxBytes = 101, mobileRxBytes = 200),
            DataUsageInfo("hidden", "Other", wifiRxBytes = 500)
        )
        val data = DailyDataUsageSummary(window.start, appUsageList = apps).filtered(filter)
        assertEquals(101L, data.grandTotalBytes)
        assertEquals(0L, data.totalMobileBytes)
        val csv = StringWriter().apply { writeReportCsv(ReportSnapshot.Network(window, data, filter)) }.toString()
        assertTrue(csv.contains("\"2020-04-25\",\"2020-04-25\",\"6\",\"mail\""))
        assertFalse(csv.contains("hidden"))
        assertFalse(csv.contains("\"200\""))
    }

    @Test
    fun aggregateKeepsRemovedAppsAndDoesNotCountHotspotTwice() {
        val first = day("2024-01-01")
        val last = day("2024-01-02")
        val days = listOf(first, last).map {
            DailyDataUsageSummary(it, totalMobileRxBytes = 50, totalHotspotBytes = 20, appUsageList = listOf(
                DataUsageInfo("old", "Removed", mobileRxBytes = 30, isRemoved = true),
                DataUsageInfo("shared", "Hotspot", mobileRxBytes = 20, isHotspot = true)
            ))
        }
        val combined = aggregateDays(first, days)
        assertEquals(100L, combined.grandTotalBytes)
        assertEquals(40L, combined.totalHotspotBytes)
        assertEquals(60L, combined.appUsageList.single { it.isRemoved }.totalBytes)
        assertEquals(listOf(first, last), combined.multiDayDataPoints.map { it.dateEpochMillis })
    }

    @Test
    fun hourlyExportUsesOnlyTappedSlotAndEscapesLabels() {
        val date = day("2024-01-01")
        val hourly = AppUsageInfo("example.hour", "=Test, \"quoted\"", 123)
        val daily = AppUsageInfo("example.day", "Day", 999)
        val data = TimelineData(TimelinePeriod.DAY, date, DateTimeUtils.getEndOfDay(date),
            999, 1, emptyList(), listOf(daily), listOf(HourlyUsageSlot(0, 123, appBreakdown = listOf(hourly))))
        val csv = StringWriter().apply { writeReportCsv(data.snapshot(0)) }.toString()
        assertTrue(csv.contains("\"'=Test, \"\"quoted\"\"\""))
        assertTrue(csv.contains("example.hour"))
        assertFalse(csv.contains("example.day"))
        assertEquals(listOf(daily), data.snapshot(null).apps)
    }
}
