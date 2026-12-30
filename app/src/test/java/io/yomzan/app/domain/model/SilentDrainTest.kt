package io.yomzan.app.domain.model

import io.yomzan.app.core.util.DateTimeUtils
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class SilentDrainTest {
    private val window = drainWindow(Instant.parse("2026-01-31T18:30:00Z").toEpochMilli())
    private val scan = DrainScan(window)
    private val first = window.start
    private val next = DateTimeUtils.getEndOfDay(first)
    private val used = setOf("used")
    private val traffic = mapOf("music" to MobileTransfer(600, 30), "used" to MobileTransfer(900, 500))

    @Test fun completedWeekChangesExactlyAtIstMidnight() {
        assertEquals(LocalDate.of(2026, 1, 25), window.firstDate)
        assertEquals(LocalDate.of(2026, 1, 31), window.lastDate)
        assertEquals(LocalDate.of(2026, 1, 30), drainWindow(window.end - 1).lastDate)
        scan.record(window.end, used, traffic)
        scan.record(first - 1, used, traffic)
        assertEquals(0, scan.report { it }.checked)
    }

    @Test fun countsOnlyMatchingPackageDaysAndKeepsUploadDirection() {
        scan.record(first, used, traffic)
        scan.record(next, setOf("music"), traffic)
        val report = scan.report { "Same label" }
        assertEquals(2, report.checked)
        assertEquals(2030L, report.totalBytes)
        assertEquals(listOf("used", "music"), report.apps.map { it.packageName })
        assertEquals(500L, report.apps.first().total.sent)
        assertEquals(600L, report.apps.last().total.received)
        assertEquals(setOf(next), report.apps.first().byDay.keys)
        assertEquals(630L, report.dailyBytes[first])
        assertEquals(1400L, report.dailyBytes[next])
    }

    @Test fun daySelectionReranksAndRestrictsEveryBreakdownToThatDay() {
        scan.record(first, used, mapOf("a" to MobileTransfer(100, 0), "b" to MobileTransfer(1, 0)))
        scan.record(next, used, mapOf("a" to MobileTransfer(1, 2), "b" to MobileTransfer(2, 9)))
        val report = scan.report { it }
        assertEquals(listOf("a", "b"), report.appsOn(null).map { it.packageName })
        val apps = report.appsOn(next)
        assertEquals(listOf("b", "a"), apps.map { it.packageName })
        assertEquals(MobileTransfer(2, 9), apps.first().total)
        assertEquals(report.dailyBytes[next], apps.sumOf { it.total.bytes })
        assertTrue(apps.all { it.byDay.keys == setOf(next) })
        assertEquals(115L, report.totalBytes)
    }

    @Test fun missingEvidenceIsNeverAZero() {
        scan.record(first, null, traffic)
        scan.record(next, emptySet(), traffic)
        scan.record(DateTimeUtils.getEndOfDay(next), used, null)
        val report = scan.report { it }
        assertEquals(7, report.dailyBytes.size)
        assertTrue(report.dailyBytes.values.all { it == null })
        assertTrue(report.apps.isEmpty())
    }

    @Test fun checkedZeroAndPartialCoverageStayDistinct() {
        scan.record(first, used, emptyMap())
        scan.record(next, used + "music", traffic)
        val report = scan.report { it }
        assertEquals(2, report.checked)
        assertEquals(0L, report.dailyBytes[first])
        assertEquals(0L, report.dailyBytes[next])
        assertTrue(report.apps.isEmpty())
    }

    @Test fun duplicateScansCannotDoubleCountAndTotalsStayLong() {
        val large = MobileTransfer(6_000_000_000L, 2_000_000_000L)
        repeat(2) { scan.record(first, used, mapOf("a" to large)) }
        scan.record(next, used, mapOf("a" to large, "b" to MobileTransfer(0, 0)))
        val report = scan.report { it }
        assertEquals(16_000_000_000L, report.totalBytes)
        assertEquals(2, report.apps.single().byDay.size)
        assertEquals(large + large, report.apps.single().total)
        assertEquals(report.totalBytes, report.dailyBytes.values.filterNotNull().sum())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNegativeCounters() { MobileTransfer(-1, 3) }

    @Test(expected = ArithmeticException::class)
    fun neverWrapsAnOverflowingCounter() { MobileTransfer(Long.MAX_VALUE, 1) }
}
