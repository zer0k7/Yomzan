package io.yomzan.app.domain.model

import io.yomzan.app.core.util.DateTimeUtils
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.TimeUnit

class TrackingHealthTest {
    private val now = Instant.parse("2026-12-31T18:30:00Z").toEpochMilli()
    private val ok = SyncHistory().after(now, true, true, background = true)
    private val health = TrackingHealth(now, true, false, SyncSchedule.SCHEDULED, ok, emptyList())

    @Test fun completedDaysRollOverAtMidnightIst() {
        val days = healthDates(now)
        assertEquals(7, days.distinct().size)
        assertEquals(LocalDate.of(2026, 12, 25), DateTimeUtils.toZonedDateTime(days.first()).toLocalDate())
        assertEquals(LocalDate.of(2026, 12, 31), DateTimeUtils.toZonedDateTime(days.last()).toLocalDate())
        assertEquals(days.dropLast(1), healthDates(now - 1).drop(1))
        assertTrue(days.all { it < now && DateTimeUtils.getStartOfDay(it) == it })
    }

    @Test fun staleOrMissingReadingsNeverMoveSuccessForward() {
        for ((screen, network) in listOf(false to true, true to false, false to false)) {
            val partial = ok.after(now + 1, screen, network, background = true)
            assertEquals(now, partial.lastSuccess)
            assertEquals(now, partial.lastBackground)
            assertEquals(HealthStatus.INCOMPLETE, health.copy(history = partial).status)
        }
    }

    @Test fun foregroundRepairDoesNotConcealMissedBackgroundWork() {
        val due = now + TimeUnit.HOURS.toMillis(3)
        assertEquals(HealthStatus.CURRENT, health.copy(now = due - 1).status)
        val manual = ok.after(due, true, true, background = false)
        assertEquals(now, manual.lastBackground)
        assertEquals(due, manual.lastSuccess)
        assertEquals(HealthStatus.DELAYED, health.copy(now = due, history = manual).status)
        val resumed = manual.after(due, true, true, background = true)
        assertEquals(HealthStatus.CURRENT, health.copy(now = due, history = resumed).status)
    }

    @Test fun missingScheduleOrDeniedAccessOverridesEarlierSuccess() {
        val missing = health.copy(schedule = SyncSchedule.MISSING)
        assertEquals(HealthStatus.UNSCHEDULED, missing.status)
        assertEquals(HealthStatus.ACCESS_OFF, missing.copy(access = false, restricted = true).status)
        assertEquals(HealthStatus.RESTRICTED, health.copy(restricted = true).status)
        assertEquals(HealthStatus.RETRYING, health.copy(schedule = SyncSchedule.RETRYING).status)
        assertEquals(HealthStatus.UNKNOWN, health.copy(schedule = SyncSchedule.UNKNOWN).status)
    }

    @Test fun noLocalSyncOrClockRollbackCannotLookCurrent() {
        assertEquals(HealthStatus.WAITING, health.copy(history = SyncHistory()).status)
        assertEquals(HealthStatus.WAITING, health.copy(now = now - 1).status)
        assertNull(ok.after(now - 1, false, true, background = false).lastSuccess)
    }

    @Test fun gapsAreRetriedIndependentlyAndZeroIsAReading() {
        val empty = HealthDay(now, null, null)
        val partial = HealthRecord(150L, RecordStatus.LIMITED)
        val zero = HealthRecord(0L, RecordStatus.SAVED)
        assertTrue(empty.needsScreen && empty.needsNetwork)
        val mixed = empty.copy(screen = partial, network = zero)
        assertTrue(mixed.needsScreen)
        assertFalse(mixed.needsNetwork)
        assertFalse(mixed.copy(screen = zero).needsScreen)
    }
}
