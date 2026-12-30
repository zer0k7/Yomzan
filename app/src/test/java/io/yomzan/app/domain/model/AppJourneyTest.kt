package io.yomzan.app.domain.model

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class AppJourneyTest {
    private val window = TimelineSelection(LocalDate.of(2026, 12, 31)).window
    private val start = window.start
    private val base = TimelineData(TimelinePeriod.DAY, start, window.end, 0, 0, emptyList(), emptyList())
    private fun visit(app: String, from: Long, to: Long, block: Int = 0) =
        AppVisit(app, start + from, start + to, block)

    @Test fun locksBreakEvenInstantSwitchesAndGapsAreExcluded() {
        val journey = base.copy(visits = listOf(
            visit("a", 0, 1000), visit("b", 21000, 22000), visit("c", 22000, 24000, 1),
            visit("d", 44001, 45001, 1)
        )).journey(null)
        assertEquals(5000L, journey.active)
        assertEquals(1, journey.switches)
        assertEquals(listOf(listOf("d"), listOf("c"), listOf("a", "b")),
            journey.sessions.map { it.stops.map(JourneyStop::pkg) })
    }

    @Test fun repeatedVisitsMergeOnlyWithinASessionAndCountTimeOnce() {
        val journey = base.copy(visits = listOf(
            visit("a", 0, 2000), visit("a", 5000, 6000), visit("a", 6001, 8001, 1)
        )).journey(null)
        assertEquals(0, journey.switches)
        assertEquals(2, journey.sessions.size)
        assertEquals(3000L, journey.sessions.last().stops.single().active)
        assertEquals(5000L, journey.active)
        assertTrue(journey.patterns.isEmpty())
    }

    @Test fun pairsAreDirectionalAndOnlyCountTimeInTheDestination() {
        val events = listOf(visit("a", 0, 1000), visit("b", 1000, 5000), visit("a", 5000, 6000),
            visit("b", 6000, 8000), visit("b", 9000, 10000))
        val journey = base.copy(visits = events).journey(null)
        assertEquals(3, journey.switches)
        val pattern = journey.patterns.single()
        assertEquals("a", pattern.from)
        assertEquals("b", pattern.to)
        assertEquals(listOf(start + 1000, start + 6000), pattern.visits.map { it.start })
        assertEquals(7000L, pattern.active)
        assertEquals(9000L, journey.active)
    }

    @Test fun hourClipsBothEndsWithoutInventingAnIncomingSwitch() {
        val hour = 3_600_000L
        val events = listOf(visit("a", 0, hour - 10), visit("b", hour - 10, hour + 400),
            visit("c", hour + 400, 2 * hour + 300))
        val data = base.copy(visits = events)
        val selected = data.journey(1)
        assertEquals(hour, selected.active)
        assertEquals(1, selected.switches)
        assertEquals(JourneyStop("b", start + hour, 400), selected.sessions.single().stops.first())
        assertTrue(data.journey(3).sessions.isEmpty())
        assertEquals(data.journey(null).active, (0..23).sumOf { data.journey(it).active })
    }

    @Test fun expiredEventsCannotFabricateASequenceFromSavedTotals() {
        val saved = AppUsageInfo("old", "Old app", 10000, isRemoved = true)
        val oldDay = base.copy(totalDurationMillis = 10000, topApps = listOf(saved))
        assertTrue(oldDay.journey(null).sessions.isEmpty())
        val part = oldDay.copy(visits = listOf(visit("old", 100, 300))).journey(null)
        assertTrue(part.partial)
        assertEquals(saved, part.apps["old"])
        assertEquals(200L, part.active)
    }

    @Test fun istDayDoesNotIncludeTheFollowingMidnight() {
        val events = listOf(AppVisit("a", start - 1500, start + 200, 0),
            AppVisit("b", window.end - 500, window.end + 200, 1),
            AppVisit("c", window.end, window.end + 1000, 2))
        val journey = base.copy(visits = events).journey(null)
        assertEquals(700L, journey.active)
        assertEquals(2, journey.sessions.size)
    }

    @Test fun returnWindowsIncludeExactBoundariesAndIgnoreLongerBreaks() {
        val visits = listOf(
            visit("a", 0, 1000), visit("a", 61000, 62000), visit("a", 362000, 363000),
            visit("a", 1263000, 1264000), visit("a", 2164001, 2165001)
        )
        val reports = base.copy(visits = visits).journey(null).returns
        assertEquals(1, reports.getValue(ReturnWindow.ONE).count)
        assertEquals(2, reports.getValue(ReturnWindow.FIVE).count)
        val full = reports.getValue(ReturnWindow.FIFTEEN)
        assertEquals(3000L, full.active)
        assertEquals(listOf(900000L, 300000L, 60000L), full.apps.single().visits.map { it.away })
    }

    @Test fun mergedVisitsUseActualEndAndExcludeGapsFromTimeBack() {
        val visits = listOf(visit("a", 0, 1000), visit("a", 21000, 22000),
            visit("b", 22000, 82000), visit("a", 82000, 83000), visit("a", 84000, 85500))
        val report = base.copy(visits = visits).journey(null).returns.getValue(ReturnWindow.ONE)
        assertEquals(1, report.count)
        assertEquals(60000L, report.apps.single().visits.single().away)
        assertEquals(2500L, report.active)
    }

    @Test fun returnsCrossLocksAndRankByTimeWithoutDoubleCounting() {
        val visits = listOf(visit("a", 0, 1000), visit("a", 1000, 2000, 1),
            visit("b", 2000, 3000, 1), visit("a", 3000, 4000, 1),
            visit("b", 4000, 12000, 1), visit("a", 13000, 14000, 2))
        val report = base.copy(visits = visits).journey(null).returns.getValue(ReturnWindow.ONE)
        assertEquals(listOf("b", "a"), report.apps.map { it.pkg })
        assertEquals(3, report.count)
        assertEquals(10000L, report.active)
        assertEquals(listOf(9000L, 1000L), report.apps.last().visits.map { it.away })
    }

    @Test fun selectedHourNeedsBothVisitsAndCountsOnlyTheOverlap() {
        val hour = 3600000L
        val visits = listOf(visit("a", hour - 2000, hour - 1000), visit("b", hour - 1000, hour + 1000),
            visit("a", hour + 1000, hour + 3000), visit("b", hour + 3000, hour * 2 + 1000))
        val timeline = base.copy(visits = visits, totalDurationMillis = 3 * hour)
        assertEquals(2, timeline.journey(null).returns.getValue(ReturnWindow.ONE).count)
        val selected = timeline.journey(1)
        assertTrue(selected.partial)
        val report = selected.returns.getValue(ReturnWindow.ONE)
        assertEquals("b", report.apps.single().pkg)
        assertEquals(hour - 3000, report.active)
        assertEquals(0, timeline.journey(2).returns.getValue(ReturnWindow.FIFTEEN).count)
    }
}
