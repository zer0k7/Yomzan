package io.yomzan.app.data.export

import io.yomzan.app.data.local.entity.AppDataUsageEntity
import io.yomzan.app.data.local.entity.AppUsageEntity
import io.yomzan.app.data.local.entity.DailyDataUsageEntity
import org.junit.Assert.*
import org.junit.Test
import java.io.StringWriter
import java.time.LocalDate

class CombinedHistoryTest {
    private val date = LocalDate.of(2026, 1, 31)
    private val app = AppUsageEntity(0, 0, "music", "Music", 90_000, 3, category = "ENTERTAINMENT")
    private val traffic = AppDataUsageEntity(0, 0, "music", "Music", 10, 5, 3, 2)
    private val hotspot = AppDataUsageEntity(0, 0, "hotspot", "Hotspot", mobileRxBytes = 30, isHotspot = true)
    private val device = DailyDataUsageEntity(0, 10, 5, 15, 38, 2, 40, 30, 55)

    @Test fun joinsByPackageAndCountsTetheringOnlyOnce() {
        val day = SavedDay(date, listOf(app), listOf(hotspot, traffic), device)
        val history = CombinedHistory().apply { add(day) }
        assertEquals(55L, history.days.single().bytes)
        assertEquals(40L, history.mobile)
        assertEquals(5L, history.unassignedMobile)
        assertEquals(0L, history.unassignedWifi)
        assertEquals(20L, history.apps.getValue("music").bytes)
        val csv = StringWriter().apply { historyHeader(); day.writeCsv(this) }.toString().trim().lines()
        assertEquals(4, csv.size)
        assertTrue(csv[1].contains("\"90000\",\"3\",\"10\",\"5\",\"3\",\"2\",\"ENTERTAINMENT\""))
        assertTrue(csv[2].endsWith("\"true\""))
        assertTrue(csv[3].contains("\"0\",\"0\",\"5\",\"0\",\"UNASSIGNED\""))
    }

    @Test fun preservesDeviceOnlyTrafficAcrossDays() {
        val history = CombinedHistory()
        repeat(2) { history.add(SavedDay(date.plusDays(it.toLong()), emptyList(), emptyList(), device)) }
        assertEquals(30L, history.unassignedWifi)
        assertEquals(80L, history.unassignedMobile)
        assertTrue(history.apps.isEmpty())
        assertTrue(history.days.all { it.time == null })
    }

    @Test fun skipsMissingDaysAndPreservesOneSidedRecords() {
        val history = CombinedHistory()
        history.add(SavedDay(date, emptyList(), emptyList(), null))
        history.add(SavedDay(date.plusDays(1), listOf(app), emptyList(), null))
        history.add(SavedDay(date.plusDays(2), emptyList(), listOf(traffic), null))
        assertEquals(2, history.days.size)
        assertNull(history.days.first().bytes)
        assertNull(history.days.last().time)
        assertEquals(15L, history.wifi)
        assertEquals(90_000L, history.apps.getValue("music").time)
    }

    @Test fun keepsRemovedAppsAndEscapesSpreadsheetInput() {
        val removed = app.copy(isRemoved = true, appLabel = "=A1,Music")
        val day = SavedDay(date.plusDays(1), listOf(removed), emptyList(), null)
        val history = CombinedHistory().apply {
            add(SavedDay(date, listOf(app), listOf(traffic), null))
            add(day)
        }
        assertTrue(history.apps.getValue("music").removed)
        assertEquals(6L, history.apps.getValue("music").launches)
        assertEquals(180_000L, history.apps.getValue("music").time)
        assertTrue(StringWriter().apply { day.writeCsv(this) }.toString().contains("\"'=A1,Music\",\"true\""))
    }
}
