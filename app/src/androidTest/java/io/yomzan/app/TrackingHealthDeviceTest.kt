package io.yomzan.app

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import io.yomzan.app.core.util.AppIconHelper
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.core.util.PermissionHelper
import io.yomzan.app.data.datasource.NetworkStatsDataSource
import io.yomzan.app.data.local.YomzanDatabase
import io.yomzan.app.data.local.entity.DailyDataUsageEntity
import io.yomzan.app.data.local.entity.DailySummaryEntity
import io.yomzan.app.data.local.preferences.UserPreferencesRepository
import io.yomzan.app.data.repository.NetworkUsageRepositoryImpl
import io.yomzan.app.data.repository.TrackingHealthRepository
import io.yomzan.app.data.repository.UsageStatsRepositoryImpl
import io.yomzan.app.domain.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

/** Read the actual permission and scheduler, keeping all test records in a temporary Room database. */
class TrackingHealthDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun observedWeekReflectsRoomChangesAndDeviceAccess() = runBlocking(Dispatchers.IO) {
        val db = Room.inMemoryDatabaseBuilder(context, YomzanDatabase::class.java).build()
        try {
            val screen = UsageStatsRepositoryImpl(context, db.usageDao(), db.appOverrideDao(),
                AppIconHelper(context), UserPreferencesRepository(context, db))
            val data = NetworkUsageRepositoryImpl(NetworkStatsDataSource(context), db.networkUsageDao(), db.appOverrideDao())
            val tracking = TrackingHealthRepository(context, db, screen, data)
            val initial = withTimeout(10_000L) { tracking.observe().first() }
            assertEquals(PermissionHelper.hasUsageStatsPermission(context), initial.access)
            if (!initial.access) assertEquals(HealthStatus.ACCESS_OFF, initial.status)
            assertEquals(healthDates(initial.now), initial.days.map { it.start })
            assertTrue(initial.days.all { it.screen == null && it.network == null })

            val day = initial.days.last().start
            val end = DateTimeUtils.getEndOfDay(day)
            val summary = DailySummaryEntity(day, 1800L, null, null, 1, end, false)
            db.usageDao().insertOrUpdateSummary(summary)
            val counters = DailyDataUsageEntity(day, 1, 2, 3, 10, 20, 30, 0, 33, day)
            db.networkUsageDao().insertDailySummary(counters)
            val partial = withTimeout(10_000L) { tracking.observe().first() }.days.last()
            assertEquals(HealthRecord(1800, RecordStatus.LIMITED), partial.screen)
            assertEquals(HealthRecord(33, RecordStatus.LIMITED), partial.network)

            db.usageDao().insertOrUpdateSummary(summary.copy(hasFullEventWindow = true))
            db.networkUsageDao().insertDailySummary(counters.copy(lastUpdatedEpochMillis = end))
            val complete = withTimeout(10_000L) { tracking.observe().first() }.days.last()
            assertFalse(complete.needsScreen)
            assertFalse(complete.needsNetwork)
        } finally {
            db.close()
        }
    }
}
