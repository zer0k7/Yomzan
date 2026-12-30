package io.yomzan.app

import android.app.usage.NetworkStatsManager
import android.content.Context
import android.net.ConnectivityManager
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import io.yomzan.app.core.util.AppIconHelper
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.core.util.PermissionHelper
import io.yomzan.app.data.datasource.NetworkStatsDataSource
import io.yomzan.app.data.local.YomzanDatabase
import io.yomzan.app.data.local.preferences.UserPreferencesRepository
import io.yomzan.app.data.repository.UsageStatsRepositoryImpl
import io.yomzan.app.domain.model.CustomAppOverride
import io.yomzan.app.domain.model.ReturnWindow
import io.yomzan.app.domain.model.TimelinePeriod
import io.yomzan.app.domain.model.journey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/** Reads a completed IST day on a device with usage access. No writes to the user's Room database. */
class MonitoringDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val end = DateTimeUtils.getStartOfDay()
    private val start = DateTimeUtils.getStartOfDay(end - 1)

    @Before fun checkAccess() {
        assumeTrue("Usage Access is required for device comparisons", PermissionHelper.hasUsageStatsPermission(context))
    }

    // NetworkStatsManager requires the legacy transport constants even on newer Android versions.
    @Suppress("DEPRECATION")
    @Test fun networkTotalsMatchAndroidCounters() = runBlocking(Dispatchers.IO) {
        val service = context.getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager
        val data = NetworkStatsDataSource(context).getNetworkUsage(start, end)
        fun total(transport: Int): Long {
            val bucket = requireNotNull(service.querySummaryForDevice(transport, null, start, end))
            return bucket.rxBytes + bucket.txBytes
        }
        val wifi = total(ConnectivityManager.TYPE_WIFI)
        val mobile = total(ConnectivityManager.TYPE_MOBILE)
        assumeTrue("No Android traffic available for yesterday", wifi + mobile > 0)
        assertEquals(wifi, data.totalWifiBytes)
        assertEquals(mobile, data.totalMobileBytes)
        assertEquals(wifi + mobile, data.grandTotalBytes)
        assertTrue(data.sleepDataLeaks.sumOf { it.sleepBytes } <= data.totalSleepBytes)
    }

    @Test fun realSessionsAgreeAcrossHoursReportsAndPerAppGoals() = runBlocking(Dispatchers.IO) {
        val db = Room.inMemoryDatabaseBuilder(context, YomzanDatabase::class.java).build()
        try {
            val repository = UsageStatsRepositoryImpl(context, db.usageDao(), db.appOverrideDao(),
                AppIconHelper(context), UserPreferencesRepository(context, db))
            repository.syncUsageForDate(start)
            val report = repository.getDailyUsage(start).first()
            assumeTrue("No activity available for yesterday", report.totalScreenTimeMillis > 0)
            assertTrue(report.totalScreenTimeMillis <= end - start)
            assertEquals(report.totalScreenTimeMillis, report.hourlySlots.sumOf { it.totalDurationMillis })
            val day = repository.getTimelineData(TimelinePeriod.DAY, start).first()
            val journey = day.journey(null)
            assertEquals(day.hourlySlots.sumOf { it.totalDurationMillis }, journey.active)
            assertTrue(day.visits.all { it.start >= start && it.end <= end && it.duration > 0 })
            assertTrue(day.visits.zipWithNext().all { (a, b) -> a.end <= b.start })
            val events = day.visits.groupBy { it.pkg }
            for ((interval, returns) in journey.returns) {
                assertTrue(returns.active <= journey.active)
                for (entry in returns.apps) {
                    val appEvents = events.getValue(entry.pkg)
                    for (visit in entry.visits) {
                        val previous = appEvents.last { it.end <= visit.stop.start }
                        assertEquals(visit.stop.start - previous.end, visit.away)
                        assertTrue(visit.away in 1..interval.millis)
                        assertEquals(visit.stop.active, appEvents.filter {
                            it.start >= visit.stop.start && it.end <= visit.stop.end
                        }.sumOf { it.duration })
                    }
                }
            }
            assertTrue(ReturnWindow.entries.map { journey.returns.getValue(it).count }
                .zipWithNext().all { (short, long) -> short <= long })
            day.hourlySlots.forEach { slot ->
                assertEquals(slot.totalDurationMillis, day.journey(slot.hour).active)
            }
            val app = report.apps.maxBy { it.totalTimeForegroundMillis }
            repository.saveAppOverride(CustomAppOverride(app.packageName, dailyLimitMinutes = 30))
            val detail = repository.getAppDetail(app.packageName, start).first()
            assertEquals(30, detail.dailyLimitMinutes)
            assertEquals(app.totalTimeForegroundMillis, detail.hourlySlots.sumOf { it.totalDurationMillis })
            assertEquals(30, repository.getDailyUsage(start).first().apps
                .single { it.packageName == app.packageName }.dailyLimitMinutes)
        } finally {
            db.close()
        }
    }
}
