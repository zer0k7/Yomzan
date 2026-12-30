package io.yomzan.app

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import io.yomzan.app.data.local.YomzanDatabase
import io.yomzan.app.data.local.entity.AppUsageEntity
import io.yomzan.app.data.local.entity.DailyDataUsageEntity
import io.yomzan.app.data.local.entity.DailySummaryEntity
import io.yomzan.app.data.local.preferences.UserPreferencesRepository
import io.yomzan.app.data.repository.WeeklyReviewRepository
import io.yomzan.app.domain.model.ReviewWeek
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class WeeklyReviewDeviceTest {
    @Test fun roomKeepsRemovedAppsAndExcludesTodayAndUnpairedDays() = runBlocking(Dispatchers.IO) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, YomzanDatabase::class.java).build()
        try {
            val week = ReviewWeek(LocalDate.of(2027, 1, 3))
            val prefs = UserPreferencesRepository(context, db)
            prefs.updateDailyGoalMinutes(5)
            val usage = db.usageDao()
            val data = db.networkUsageDao()
            for ((date, millis) in listOf(week.previousStart to 60000L, week.window.start to 300000L,
                week.window.end to 900000L)) {
                val row = AppUsageEntity(dateStartEpochMillis = date, packageName = "removed.example",
                    appLabel = "Reader", foregroundTimeMillis = millis, launchCount = 8, isRemoved = true)
                usage.upsertDayUsageAndSummary(listOf(row), DailySummaryEntity(date, millis,
                    row.packageName, row.appLabel, 1))
            }
            data.insertDailySummary(DailyDataUsageEntity(week.window.start, 1, 2, 3, 4, 5, 9, 2, 12))
            val report = WeeklyReviewRepository(usage, data, prefs).observe(week).first()
            assertEquals(300000L, report.screen.total)
            assertEquals(240000L, report.screen.change)
            assertEquals(1, report.screen.met)
            assertEquals(8L, report.days.values.first().launches)
            assertEquals(9L, report.mobile.total)
            assertEquals(3L, report.wifi.total)
            assertNull(report.mobile.change)
        } finally {
            db.close()
        }
    }
}
