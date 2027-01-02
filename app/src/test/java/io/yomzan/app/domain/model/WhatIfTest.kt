package io.yomzan.app.domain.model

import org.junit.Assert.*
import org.junit.Test

class WhatIfTest {
    private val minute = 60_000L
    private val app = SimulationApp("a", "Reader", listOf(
        SimulationDay(1, 8 * minute, 80),
        SimulationDay(2, 60 * minute, 600),
        SimulationDay(3, 90 * minute, 900)
    ))

    @Test fun capsEachDayAndIncludesInactiveDaysInAverage() {
        val result = app.simulate(7, 30, 50, 7)
        assertEquals(68 * minute, result.gross)
        assertEquals(34 * minute, result.net)
        assertEquals(680L, requireNotNull(result.mobile))
        assertEquals(34 * minute, app.simulate(14, 30, 0, 7).net)
    }

    @Test fun switchingAppsOnlyChangesNetTime() {
        val reused = app.simulate(7, 30, 100, 7)
        assertEquals(0L, reused.net)
        assertEquals(680L, requireNotNull(reused.mobile))
        assertEquals(SimulationResult(0, 0, 0), app.simulate(7, 0, 0, 365))
    }

    @Test fun noDataEstimateFromPartialOrSparseHistory() {
        val partial = app.copy(days = app.days.dropLast(1) + app.days.last().copy(mobile = null))
        assertNull(partial.simulate(7, 30, 0, 7).mobile)
        assertNull(app.copy(days = app.days.take(2)).simulate(7, 30, 0, 30).mobile)
        assertEquals(68 * minute, partial.simulate(7, 30, 0, 7).net)
    }

    @Test fun zeroMobileIsValidAndFullCutNeverExceedsObservedTime() {
        val steady = app.copy(days = (1L..7L).map { SimulationDay(it, minute / 2, 0L) })
        assertEquals(1, steady.maxMinutes)
        val year = steady.simulate(7, 1, 0, 365)
        assertEquals(365 * minute / 2, year.net)
        assertEquals(0L, requireNotNull(year.mobile))
        assertEquals(15 * minute, steady.simulate(7, 1, 0, 30).net)
    }

    @Test(expected = IllegalArgumentException::class)
    fun insufficientScreenCoverageIsRejected() {
        app.simulate(6, 30, 0, 30)
    }
}
