package io.yomzan.app

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.data.backup.eraseHistory
import io.yomzan.app.data.local.YomzanDatabase
import io.yomzan.app.data.local.dao.MidnightRow
import io.yomzan.app.domain.model.DriftMetric
import io.yomzan.app.data.local.entity.DailyDataUsageEntity
import io.yomzan.app.data.local.entity.DailySummaryEntity
import io.yomzan.app.data.local.entity.AppDataUsageEntity
import io.yomzan.app.data.local.entity.AppUsageEntity
import io.yomzan.app.domain.model.simulate
import io.yomzan.app.data.repository.IntelligenceRepository
import io.yomzan.app.data.repository.LearningAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class IntelligenceDeviceTest {
    @Test fun anomaliesUseVerifiedAppTotalsAndRespectPause() = runBlocking(Dispatchers.IO) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, YomzanDatabase::class.java).build()
        try {
            val repository = IntelligenceRepository(db)
            val yesterday = DateTimeUtils.nowInIst().toLocalDate().minusDays(1)
            for (week in 0L..4L) {
                val day = yesterday.minusWeeks(week).atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()
                val rows = if (week == 0L) listOf(AppUsageEntity(dateStartEpochMillis = day,
                    packageName = "reader", appLabel = "Reader", foregroundTimeMillis = 3_600_000))
                    else emptyList()
                val count = if (week == 2L) 1 else rows.size
                db.usageDao().upsertDayUsageAndSummary(rows, DailySummaryEntity(day,
                    rows.sumOf { it.foregroundTimeMillis }, null, null, count, hasFullEventWindow = true))
            }
            assertNull(repository.report().anomalies)
            val result = requireNotNull(repository.report(LearningAction.ENABLE).anomalies)
            assertEquals(3, result.appDays)
            assertEquals(2, result.count)
            assertEquals("Reader", result.apps.single().app?.label)
            assertNull(repository.report(LearningAction.PAUSE).anomalies)
        } finally {
            db.close()
        }
    }

    @Test fun simulationUsesOnlyReconciledDaysAndDoesNotWriteGoalsOrUsage() = runBlocking(Dispatchers.IO) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, YomzanDatabase::class.java).build()
        try {
            val repository = IntelligenceRepository(db)
            val today = DateTimeUtils.nowInIst().toLocalDate()
            for (offset in 0L..10L) {
                val day = today.minusDays(offset).atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()
                val app = AppUsageEntity(dateStartEpochMillis = day, packageName = "reader",
                    appLabel = "Reader", foregroundTimeMillis = 3_600_000)
                val rows = if (offset == 7L) emptyList() else listOf(app)
                val total = if (offset == 8L) 1L else rows.sumOf { it.foregroundTimeMillis }
                val expectedCount = if (offset == 10L) rows.size + 1 else rows.size
                db.usageDao().upsertDayUsageAndSummary(rows,
                    DailySummaryEntity(day, total, null, null, expectedCount, hasFullEventWindow = offset != 9L))
                db.networkUsageDao().insertDailySummary(DailyDataUsageEntity(day, 900, 0, 900,
                    80, 20, 100, 0, 100, DateTimeUtils.getEndOfDay(day)))
                db.networkUsageDao().insertAppUsages(listOf(AppDataUsageEntity(dateStartEpochMillis = day,
                    packageName = "reader", appLabel = "Reader", wifiRxBytes = 900,
                    mobileRxBytes = 80, mobileTxBytes = 20)))
            }
            assertTrue(runCatching { repository.simulation() }.isFailure)
            repository.report(LearningAction.ENABLE)
            val before = db.usageDao().getAllSummariesDirect()
            val settings = db.settingsDao().current()
            val history = repository.simulation()
            assertEquals(7, history.dates.size)
            val result = history.apps.single().simulate(history.dates.size, 30, 50, 7)
            assertEquals(90 * 60_000L, result.net)
            assertEquals(300L, requireNotNull(result.mobile))
            assertEquals(before, db.usageDao().getAllSummariesDirect())
            assertEquals(settings, db.settingsDao().current())
            repository.report(LearningAction.PAUSE)
            assertTrue(runCatching { repository.simulation() }.isFailure)
        } finally {
            db.close()
        }
    }

    @Test fun equalMissingTimeInBothWeeksCannotValidateAComparison() = runBlocking(Dispatchers.IO) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, YomzanDatabase::class.java).build()
        try {
            val today = DateTimeUtils.nowInIst().toLocalDate()
            for (offset in 1L..14L) {
                val day = today.minusDays(offset).atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()
                val pkg = if (offset <= 7) "reader" else "video"
                val row = AppUsageEntity(dateStartEpochMillis = day, packageName = pkg,
                    appLabel = pkg, foregroundTimeMillis = 3_600_000)
                val total = if (offset == 1L || offset == 8L) 3_660_000L else 3_600_000L
                db.usageDao().upsertDayUsageAndSummary(listOf(row),
                    DailySummaryEntity(day, total, null, null, 1, hasFullEventWindow = true))
            }
            val report = IntelligenceRepository(db).report(LearningAction.ENABLE)
            assertEquals(12, report.pairedDays)
            assertNull(report.shift)
        } finally {
            db.close()
        }
    }

    @Test fun nightReadingsRespectConsentCoverageAndDeletion() = runBlocking(Dispatchers.IO) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, YomzanDatabase::class.java).build()
        try {
            val repository = IntelligenceRepository(db)
            val dao = db.intelligenceDao()
            val today = DateTimeUtils.nowInIst().toLocalDate()
            suspend fun save(offset: Long, complete: Boolean = true) {
                val day = today.minusDays(offset).atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()
                val summary = DailySummaryEntity(day, 600, null, null, 0, hasFullEventWindow = complete)
                db.usageDao().upsertDayUsageAndSummary(emptyList(), summary, MidnightRow(day, 200, 100, 600))
            }
            save(3)
            assertTrue(dao.midnightReadings(0, Long.MAX_VALUE).isEmpty())
            repository.report(LearningAction.ENABLE)
            save(3, complete = false)
            save(2)
            save(2)
            save(1)
            assertEquals(2, dao.midnightReadings(0, Long.MAX_VALUE).size)
            assertEquals(1, repository.report().trends.single { it.metric == DriftMetric.NIGHT }.readings)
            repository.report(LearningAction.PAUSE)
            save(4)
            assertEquals(2, dao.midnightReadings(0, Long.MAX_VALUE).size)
            repository.report(LearningAction.DELETE)
            assertTrue(dao.midnightReadings(0, Long.MAX_VALUE).isEmpty())
            assertEquals(4, db.usageDao().getTotalDaysTracked())
        } finally {
            db.close()
        }
    }

    @Test fun optInSeparateCoverageFrozenPredictionsAndErasure() = runBlocking(Dispatchers.IO) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, YomzanDatabase::class.java).build()
        try {
            val repository = IntelligenceRepository(db)
            val dao = db.intelligenceDao()
            val today = DateTimeUtils.nowInIst().toLocalDate()
            fun day(offset: Long) = today.minusDays(offset).atStartOfDay(DateTimeUtils.IST_ZONE_ID)
                .toInstant().toEpochMilli()
            fun screen(offset: Long, amount: Long) =
                DailySummaryEntity(day(offset), amount, null, null, 0, hasFullEventWindow = offset > 0)
            fun mobile(offset: Long, complete: Boolean) =
                DailyDataUsageEntity(day(offset), 0, 0, 0, 90, 10, 100, 0, 100,
                    if (complete) day(offset - 1) else day(offset))
            for (offset in 0L..7L) {
                db.usageDao().insertOrUpdateSummary(screen(offset, if (offset == 0L) 9000 else 600))
                db.networkUsageDao().insertDailySummary(mobile(offset, offset > 1))
            }
            repository.learn()
            assertTrue(dao.history(0L, Long.MAX_VALUE).isEmpty())
            val initial = repository.report(LearningAction.ENABLE)
            val saved = requireNotNull(initial.screen?.tomorrow)
            assertEquals(day(-1), saved.target)
            assertEquals(600L, saved.predicted)
            assertNull(initial.mobile?.tomorrow)
            db.usageDao().insertOrUpdateSummary(screen(1, 900))
            db.networkUsageDao().insertDailySummary(mobile(1, true))
            repository.report(LearningAction.PAUSE)
            repository.learn()
            assertEquals(listOf(saved), dao.history(0L, Long.MAX_VALUE))
            val resumed = repository.report(LearningAction.ENABLE)
            assertEquals(saved, resumed.screen?.tomorrow)
            assertEquals(100L, requireNotNull(resumed.mobile?.tomorrow).predicted)
            dao.record(saved.copy(target = day(1), created = day(2)))
            val evaluated = requireNotNull(repository.report().screen)
            assertEquals(300L, requireNotNull(evaluated.meanError))
            repository.report(LearningAction.DELETE)
            assertNull(dao.enabled())
            assertTrue(dao.history(0L, Long.MAX_VALUE).isEmpty())
            assertNotNull(db.usageDao().getSummaryForDate(day(1)))
            repository.report(LearningAction.ENABLE)
            db.eraseHistory()
            assertTrue(dao.history(0L, Long.MAX_VALUE).isEmpty())
            assertNull(dao.enabled())
        } finally {
            db.close()
        }
    }
}
