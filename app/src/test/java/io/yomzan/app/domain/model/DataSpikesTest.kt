package io.yomzan.app.domain.model

import io.yomzan.app.core.util.DateTimeUtils
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class DataSpikesTest {
    private val mb = BillingPlan.BYTES_PER_MB
    private val day = LocalDate.of(2026, 1, 1).atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()
    private val dates = comparisonDays(day)

    private fun measured(now: Long, vararg previous: Long) = SpikeApp("maps", "Maps", MobileTransfer(now, 0),
        dates.zip(previous.toList()).associate { (date, bytes) -> date to MobileTransfer(0, bytes) })

    @Test fun bothThresholdsAreInclusiveAndUseRawBytes() {
        val base = 25 * mb
        assertTrue(measured(2 * base, base, base, base).isSpike)
        assertFalse(measured(2 * base - 1, base, base, base).isSpike)
        assertFalse(measured(3 * base, 2 * base, 2 * base, 2 * base).isSpike)
        assertFalse(measured(base, 1, 1, 1).isSpike)
        assertTrue(measured(6000 * mb, 3000 * mb, 3000 * mb, 3000 * mb).isSpike)
    }

    @Test fun medianIgnoresIdleDaysAndLimitsOutliers() {
        assertNull(measured(100 * mb, 0, 0, 1, 2).usual)
        assertEquals(5L, measured(100 * mb, 2, 0, 5, 500 * mb).usual)
        assertEquals(6L, measured(100 * mb, 5, 6, 1, Long.MAX_VALUE).usual)
        val large = Long.MAX_VALUE
        assertEquals(large, measured(large, large, large - 1, large, large - 1).usual)
    }

    @Test fun flaggedRankingAndBarExportUseExactlyOneAppAndDay() {
        val today = mapOf("music" to MobileTransfer(mb, 71 * mb), "chat" to MobileTransfer(90 * mb, 0),
            "new" to MobileTransfer(500 * mb, 0), "idle" to MobileTransfer(0, 0))
        val history = dates.take(3).associateWith {
            mapOf("music" to MobileTransfer(5 * mb, mb), "chat" to MobileTransfer(40 * mb, 0))
        }
        val report = spikeReport(day, day + 1, today, history) { it }
        assertEquals(3, report.readableDays)
        assertEquals(3, report.apps.size)
        assertEquals(2, report.compared)
        assertEquals(listOf("music", "chat"), report.flagged.map { it.packageName })
        assertEquals(116 * mb, report.excess)
        val app = report.flagged.first()
        assertNull(app.previous[dates.last()])
        val export = report.snapshot(app, dates.first())
        assertEquals(ReportWindow.dates(dates.first()), export.window)
        assertEquals("music", export.summary.appUsageList.single().packageName)
        assertEquals(6 * mb, export.summary.grandTotalBytes)
        assertEquals(5 * mb, export.summary.totalMobileRxBytes)
        assertEquals(mb, export.summary.totalMobileTxBytes)
        assertEquals(NetworkTypeFilter.MOBILE, export.filter.networkType)
        assertEquals(72 * mb, report.snapshot(app, day).summary.grandTotalBytes)
        assertTrue(runCatching { report.snapshot(app, dates.last()) }.isFailure)
    }

    @Test fun comparesOnlyPriorCompletedIstDaysAndWholeMobileSelections() {
        assertEquals(7, dates.size)
        assertEquals(LocalDate.of(2025, 12, 25), DateTimeUtils.toZonedDateTime(dates.first()).toLocalDate())
        assertEquals(dates.drop(1) + day, dates.map { DateTimeUtils.getEndOfDay(it) })
        val state = NetworkSelection(today = day)
        assertEquals(day, state.spikeDay)
        assertEquals(dates.first(), state.pick(dates.first()).spikeDay)
        assertEquals(day, state.copy(filter = DataFilter(networkType = NetworkTypeFilter.MOBILE)).spikeDay)
        assertNull(state.switch(DataPeriod.WEEK).spikeDay)
        assertNull(state.copy(filter = DataFilter(selectedHour = 0)).spikeDay)
        assertNull(state.copy(filter = DataFilter(searchQuery = "maps")).spikeDay)
        assertNull(state.copy(filter = DataFilter(networkType = NetworkTypeFilter.WIFI)).spikeDay)
        assertNull(state.copy(filter = DataFilter(networkType = NetworkTypeFilter.HOTSPOT)).spikeDay)
    }
}
