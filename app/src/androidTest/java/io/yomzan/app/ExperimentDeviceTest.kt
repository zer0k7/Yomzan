package io.yomzan.app

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.data.backup.eraseHistory
import io.yomzan.app.data.local.YomzanDatabase
import io.yomzan.app.data.local.dao.ExperimentRow
import io.yomzan.app.data.local.entity.AppUsageEntity
import io.yomzan.app.data.local.entity.DailySummaryEntity
import io.yomzan.app.data.repository.*
import io.yomzan.app.domain.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ExperimentDeviceTest {
    @Test fun persistenceCoverageOverlapAndErasure() = runBlocking(Dispatchers.IO) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, YomzanDatabase::class.java).build()
        try {
            val intelligence = IntelligenceRepository(db)
            val repository = ExperimentRepository(db)
            val today = DateTimeUtils.nowInIst().toLocalDate()
            val tomorrow = today.plusDays(1)
            val goal = ExperimentGoal(ExperimentMetric.SCREEN, 90)
            assertTrue(runCatching { repository.start(goal, tomorrow) }.isFailure)
            intelligence.report(LearningAction.ENABLE)
            repository.start(goal, tomorrow)
            assertTrue(runCatching { repository.start(goal, tomorrow) }.isFailure)
            assertEquals(goal, ExperimentRepository(db).read(null).report?.goal)
            repository.delete(tomorrow)
            val start = today.minusWeeks(1)
            db.intelligenceDao().startExperiment(ExperimentRow(start.toEpochDay(),
                ExperimentMetric.APP.name, 0, "reader", "Reader"))
            val day = start.atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()
            val other = AppUsageEntity(dateStartEpochMillis = day, packageName = "other",
                appLabel = "Other", foregroundTimeMillis = 1000)
            val summary = DailySummaryEntity(day, 1000, null, null, 1, hasFullEventWindow = true)
            db.usageDao().insertOrUpdateSummary(summary)
            assertEquals(0, requireNotNull(repository.read(start).report).recorded)
            db.usageDao().upsertDayUsageAndSummary(listOf(other), summary)
            assertEquals(1, requireNotNull(repository.read(start).report).met)
            repository.start(goal, tomorrow)
            assertEquals(listOf(tomorrow, start), repository.read(null).starts)
            intelligence.report(LearningAction.DELETE)
            assertTrue(db.intelligenceDao().experiments().isEmpty())
            assertNotNull(db.usageDao().getSummaryForDate(day))
            intelligence.report(LearningAction.ENABLE)
            repository.start(goal, tomorrow)
            db.eraseHistory()
            assertTrue(db.intelligenceDao().experiments().isEmpty())
        } finally {
            db.close()
        }
    }
}
