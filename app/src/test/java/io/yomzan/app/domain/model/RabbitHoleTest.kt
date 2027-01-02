package io.yomzan.app.domain.model

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.TimeUnit

class RabbitHoleTest {
    private val minute = TimeUnit.MINUTES.toMillis(1)
    private val end = TimeUnit.DAYS.toMillis(1)
    private fun day(visits: List<AppVisit>) = SessionDay(0, end, visits, emptyMap())
    private fun pair(block: Int, minutes: Int, gap: Long = 0): List<AppVisit> {
        val start = (block + 1) * 60 * minute
        return listOf(AppVisit("reader", start, start + minute, block),
            AppVisit("video", start + minute + gap, start + minutes * minute + gap, block))
    }

    @Test fun denominatorIncludesShortAndSingleAppStartsButNumeratorRequiresSwitches() {
        val visits = pair(0, 20) + pair(1, 24) + pair(2, 19) +
            AppVisit("reader", 250 * minute, 290 * minute, 3)
        val report = rabbitHoles(listOf(day(visits), day(visits)))
        val (app, sessions) = report.ranked(LongSessionWindow.TWENTY).single()
        assertEquals(4, report.count)
        assertEquals(4, app.sessions.size)
        assertEquals(listOf(24 * minute, 20 * minute), sessions.map { it.active })
        assertEquals(3, report.ranked(LongSessionWindow.TEN).single().second.size)
        assertTrue(report.ranked(LongSessionWindow.THIRTY).isEmpty())
    }

    @Test fun doesNotInflateDurationWithIdleGapsOrJoinAcrossLocks() {
        val visits = pair(0, 20, 20_000) + pair(1, 20, 20_001) +
            pair(2, 20).mapIndexed { i, visit -> visit.copy(block = 2 + i) }
        val report = rabbitHoles(listOf(day(visits)))
        val app = report.starts.single { it.pkg == "reader" }
        assertEquals(20 * minute, app.matches(LongSessionWindow.TWENTY).single().active)
        assertEquals(5, report.count)
        assertTrue(report.ranked(LongSessionWindow.TWENTY).isEmpty())
    }

    @Test fun clippedSessionsAndSparseEvidenceDoNotQualify() {
        val visits = listOf(AppVisit("reader", 0, minute, 0)) + pair(1, 20) + pair(2, 20) +
            AppVisit("reader", end - minute, end, 3)
        val report = rabbitHoles(listOf(day(visits)))
        assertEquals(2, report.count)
        assertTrue(report.ranked(LongSessionWindow.TWENTY).isEmpty())
        assertTrue(rabbitHoles(emptyList()).days.isEmpty())
    }
}
