package io.yomzan.app.domain.model

import org.junit.Assert.*
import org.junit.Test

class UsageAccountingTest {
    private val usage = mutableMapOf<String, Long>()
    private val sessions = ForegroundSessions(100, 500) { name, start, end ->
        usage[name] = usage.getOrDefault(name, 0L) + end - start
    }

    @Test fun foregroundSwitchAndLatePauseNeverOverlap() {
        sessions.resume("a", "A", 100)
        sessions.resume("b", "B", 180)
        sessions.pause("a", "A", 185)
        sessions.finish(250)
        assertEquals(mapOf("a" to 80L, "b" to 70L), usage)
    }

    @Test fun activityTransitionWithinAppIsOneVisit() {
        assertTrue(sessions.resume("a", "A", 110))
        assertFalse(sessions.resume("a", "B", 130))
        sessions.pause("a", "A", 140)
        sessions.pause("a", "B", 200)
        assertEquals(90L, usage["a"])
    }

    @Test fun sessionSpanningMidnightClipsToWindowAndDoesNotInventLaunch() {
        assertFalse(sessions.resume("a", null, 50))
        sessions.finish(600)
        assertEquals(400L, usage["a"])
        assertFalse(sessions.resume("b", null, 500))
    }

    @Test fun screenOffClosesSessionsAndIgnoresBackgroundResumes() {
        sessions.resume("a", "A", 105)
        sessions.lock(145, false)
        assertFalse(sessions.resume("b", "B", 150))
        sessions.wake()
        sessions.resume("a", "A", 220)
        sessions.finish(270)
        assertEquals(mapOf("a" to 90L), usage)
    }

    @Test fun wakeAndUnlockCountSeparatelyAndIgnoreDuplicates() {
        assertTrue(sessions.wake())
        assertFalse(sessions.wake())
        assertTrue(sessions.unlock())
        assertFalse(sessions.unlock())
        sessions.lock(250, true)
        assertFalse(sessions.resume("lock", null, 260))
        assertTrue(sessions.unlock())
    }

    @Test fun nightDataBelongsOnlyToTheUidThatUsedIt() {
        val mb = 1024L * 1024
        val day = DataUsageInfo("day", "Day", wifiRxBytes = 100 * mb)
        val night = DataUsageInfo("night", "Night", mobileTxBytes = mb)
        val records = overnightUsage(mapOf(7 to day, 8 to night), mapOf(8 to mb, 9 to mb))
        assertEquals("night", records.single().app.packageName)
        assertEquals(mb, records.single().sleepBytes)
        assertEquals(50f, records.single().percentageOfNight)
        assertTrue(overnightUsage(mapOf(7 to day), emptyMap()).isEmpty())
    }

    @Test fun appGoalsCanBeClearedAndTrackOveragesWithoutClamping() {
        listOf("", "1", "1440").forEach { assertTrue(DailyAppGoal.valid(it)) }
        listOf("0", "-2", "1441", "5.5", "abc").forEach { assertFalse(DailyAppGoal.valid(it)) }
        assertEquals(-60_000L, DailyAppGoal.remaining(1, 120_000L))
    }

    @Test fun streaksBreakOnUnrecordedDaysAndExcludeUnfinishedToday() {
        val today = java.time.LocalDate.of(2026, 3, 1)
        val records = listOf(0L, 1L, 3L, 4L, 5L, 8L, 35L).associate { today.minusDays(it) to 60_000L }
        val result = recordedGoals(1, today, records)
        assertEquals(1, result.goalStreakDays)
        assertEquals(3, result.bestGoalStreakDays)
        assertEquals(4, result.goalsMetLastWeek)
        assertEquals(5, result.goalsMetLastMonth)
        assertEquals(0, recordedGoals(1, today, mapOf(today.minusDays(1) to 60_001L)).goalStreakDays)
    }
}
