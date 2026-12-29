package io.yomzan.app.domain.model

import io.yomzan.app.core.util.DateTimeUtils
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class AnalyticsReportTest {
    private val today = LocalDate.of(2026, 1, 2)
    private val selection = ReportSelection(today)
    private val reader = AppUsageInfo("io.reader", "Reader", 60_000, 2, category = AppCategory.EDUCATION)
    private val chat = AppUsageInfo("io.chat", "Chat", 40_000, 6, category = AppCategory.COMMUNICATION)
    private fun date(day: LocalDate) = day.atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()

    @Test
    fun weeklyComparisonSpansYearAndExcludesTodayAndUnmatchedDays() {
        val history = ReportHistory(selection, mapOf(
            today to listOf(reader),
            today.minusDays(7) to listOf(chat),
            today.minusDays(1) to listOf(reader),
            today.minusDays(8) to listOf(chat),
            today.minusDays(4) to listOf(chat)
        ))
        val analysis = history.analyze(ReportFilter(), ReportMetric.TIME)
        assertEquals(3, analysis.recordedDays)
        assertEquals(1, analysis.matchedDays)
        assertEquals(20_000L, analysis.difference)
        assertEquals(160_000L, analysis.totalTime)
        assertEquals(listOf(60_000L, -40_000L), analysis.changes.map { it.difference })
        assertEquals(today.minusDays(6), selection.window.firstDate)
        assertEquals(selection.window.start, selection.previous.end)
    }

    @Test
    fun filtersApplySymmetricallyToBaselineExportAndRanking() {
        val history = ReportHistory(selection, mapOf(
            today.minusDays(1) to listOf(reader, chat),
            today.minusDays(8) to listOf(reader.copy(launchCount = 1), chat)
        ))
        val launches = history.analyze(ReportFilter(), ReportMetric.LAUNCHES)
        assertEquals("Chat", launches.snapshot.apps.first().appLabel)
        val filter = ReportFilter("  REad  ", AppCategory.EDUCATION)
        val filtered = history.analyze(filter, ReportMetric.LAUNCHES)
        assertEquals(1L, filtered.difference)
        assertEquals(2L, filtered.launches)
        assertEquals(60_000L, filtered.totalTime)
        assertEquals(filter, filtered.snapshot.filter)
        assertEquals(reader.packageName, filtered.snapshot.apps.single().packageName)
    }

    @Test
    fun arbitraryIstRangeIsInclusiveAndClampedToToday() {
        val custom = selection.dates(date(today.plusDays(3)), date(today.minusDays(3)))
        assertEquals(4L, custom.days)
        assertEquals(today, custom.window.lastDate)
        assertEquals(today.minusDays(7), custom.previous.firstDate)
        assertEquals(1L, selection.dates(date(today), date(today)).days)
    }

    @Test
    fun removedAppsRetainHistoryAndZeroLaunchDaysDoNotDivideByZero() {
        val old = reader.copy(isRemoved = true, launchCount = 0)
        val data = ReportHistory(selection, mapOf(today to listOf(old), today.minusDays(2) to listOf(old)))
            .analyze(ReportFilter(selectedCategory = AppCategory.REMOVED), ReportMetric.LAUNCHES)
        assertEquals(120_000L, data.totalTime)
        assertEquals(0L, data.launches)
        assertEquals(0L, data.snapshot.apps.single().avgSessionDurationMillis)
        assertTrue(data.changes.isEmpty())
        assertEquals(0, data.matchedDays)
    }
}
