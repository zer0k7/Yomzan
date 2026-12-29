package io.yomzan.app.domain.model

import io.yomzan.app.core.util.DateTimeUtils
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class TimelineSelectionTest {
    private val today = LocalDate.of(2026, 1, 2)
    private val current = TimelineSelection(today)

    @Test
    fun forwardFromEndOfPriorMonthReachesPartialCurrentMonth() {
        val past = current.select(today.minusDays(2), TimelinePeriod.MONTH)
        assertTrue(past.canAdvance)
        val next = past.move(true)
        assertEquals(today, next.date)
        assertFalse(next.canAdvance)
        assertEquals(next, next.move(true))
    }

    @Test
    fun weekEndsExclusivelyEvenAcrossNewYear() {
        val week = current.select(today, TimelinePeriod.WEEK)
        assertEquals(LocalDate.of(2025, 12, 29), week.window.firstDate)
        assertEquals(LocalDate.of(2026, 1, 4), week.window.lastDate)
        assertEquals(week.window.start, week.move(false).window.end)
        assertEquals(0, DateTimeUtils.toZonedDateTime(week.window.end).hour)
    }

    @Test
    fun pinnedHistoryStaysPutAtMidnightAndTodayFollowsClock() {
        val previous = current.move(false).copy(hour = 7)
        val tomorrow = today.plusDays(1)
        assertEquals(previous.date, previous.atDay(tomorrow).date)
        val rolled = current.copy(hour = 22).atDay(tomorrow)
        assertEquals(tomorrow, rolled.date)
        assertNull(rolled.hour)
    }

    @Test
    fun changingWindowsClearsHourAndRejectsPreviousSnapshot() {
        val picked = current.copy(hour = 9)
        val old = TimelineData(picked.period, picked.window.start, picked.window.end, 0, 0, emptyList(), emptyList())
        assertTrue(picked.matches(old))
        assertFalse(picked.move(false).matches(old))
        val next = picked.select(today, TimelinePeriod.YEAR)
        assertNull(next.hour)
        assertFalse(next.matches(old))
        assertEquals(today, picked.select(today.plusDays(20)).date)
    }

    @Test
    fun hourLookupUsesClockHourAndKeepsSavedControlsInDetails() {
        val row = AppUsageInfo("reader", "Reader", 10_000, isWifiPreferred = true, dailyLimitMinutes = 45)
        val data = TimelineData(current.period, current.window.start, current.window.end, 42_000, 1, emptyList(),
            listOf(row.copy(totalTimeForegroundMillis = 42_000)),
            listOf(HourlyUsageSlot(15, 10_000, appBreakdown = listOf(row))))
        val hour = requireNotNull(data.snapshot(15).detailFor(row.packageName))
        assertEquals(10_000L, hour.todayForegroundMillis)
        assertEquals(45, hour.dailyLimitMinutes)
        assertTrue(hour.isWifiPreferred)
        assertEquals(42_000L, data.snapshot(null).detailFor(row.packageName)?.todayForegroundMillis)
        assertNull(data.snapshot(0).detailFor(row.packageName))
    }
}
