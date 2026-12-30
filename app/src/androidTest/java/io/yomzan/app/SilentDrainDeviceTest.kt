package io.yomzan.app

import android.app.usage.NetworkStats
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
import io.yomzan.app.data.local.entity.AppUsageEntity
import io.yomzan.app.data.local.entity.DailySummaryEntity
import io.yomzan.app.data.local.preferences.UserPreferencesRepository
import io.yomzan.app.data.repository.SilentDrainRepository
import io.yomzan.app.data.repository.UsageStatsRepositoryImpl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class SilentDrainDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = DateTimeUtils.getStartOfDay()

    @Test fun rejectsUnverifiedOrInconsistentDaysAndKeepsShortVisits() = runBlocking(Dispatchers.IO) {
        val db = Room.inMemoryDatabaseBuilder(context, YomzanDatabase::class.java).build()
        try {
            val dao = db.usageDao()
            val day = DateTimeUtils.getStartOfDay(today - 1)
            val rows = listOf(
                AppUsageEntity(dateStartEpochMillis = day, packageName = "brief", appLabel = "A", foregroundTimeMillis = 1),
                AppUsageEntity(dateStartEpochMillis = day, packageName = "opened", appLabel = "B",
                    foregroundTimeMillis = 0, launchCount = 1)
            )
            val summary = DailySummaryEntity(day, 1, "brief", "A", 2)
            assertNull(dao.activePackagesForDrain(day))
            dao.upsertDayUsageAndSummary(rows, summary)
            assertNull(dao.activePackagesForDrain(day))
            val complete = summary.copy(hasFullEventWindow = true)
            dao.insertOrUpdateSummary(complete.copy(activeAppsCount = 3))
            assertNull(dao.activePackagesForDrain(day))
            dao.insertOrUpdateSummary(complete.copy(totalScreenTimeMillis = 2))
            assertNull(dao.activePackagesForDrain(day))
            dao.insertOrUpdateSummary(complete)
            assertEquals(setOf("brief", "opened"), dao.activePackagesForDrain(day))
        } finally {
            db.close()
        }
    }

    // Android's network history API needs legacy transport constants and API 26 uses integer flags.
    @Suppress("DEPRECATION")
    @Test fun eachReportedTransferMatchesAndroidAndHasNoRecordedActivity() = runBlocking(Dispatchers.IO) {
        assumeTrue("Requires Usage Access", PermissionHelper.hasUsageStatsPermission(context))
        val db = Room.inMemoryDatabaseBuilder(context, YomzanDatabase::class.java).build()
        try {
            val dao = db.usageDao()
            val icons = AppIconHelper(context)
            val usage = UsageStatsRepositoryImpl(context, dao, db.appOverrideDao(), icons, UserPreferencesRepository(context, db))
            val report = SilentDrainRepository(context, usage, dao, NetworkStatsDataSource(context), icons).scan(today)
            assumeTrue("Requires matching completed days", report.checked > 0)
            val service = context.getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager
            val pm = context.packageManager
            var verified = 0L
            for ((day, bytes) in report.dailyBytes) {
                if (bytes == null) continue
                val activity = dao.getUsageForDateDirect(day)
                val matched = report.apps.filter { day in it.byDay }
                val counters = requireNotNull(service.querySummary(ConnectivityManager.TYPE_MOBILE, null,
                    day, DateTimeUtils.getEndOfDay(day)))
                val raw = mutableMapOf<Int, Pair<Long, Long>>()
                try {
                    val bucket = NetworkStats.Bucket()
                    while (counters.hasNextBucket()) {
                        assertTrue(counters.getNextBucket(bucket))
                        val (rx, tx) = raw[bucket.uid] ?: (0L to 0L)
                        raw[bucket.uid] = (rx + bucket.rxBytes) to (tx + bucket.txBytes)
                    }
                } finally {
                    counters.close()
                }
                var daily = 0L
                for (app in matched) {
                    assertFalse(activity.any { it.packageName == app.packageName &&
                        (it.foregroundTimeMillis > 0 || it.launchCount > 0) })
                    val info = pm.getPackageInfo(app.packageName, 0)
                    val uid = requireNotNull(info.applicationInfo).uid
                    assertTrue(info.firstInstallTime <= day)
                    assertTrue(pm.getPackagesForUid(uid)?.singleOrNull() == app.packageName)
                    val (rx, tx) = raw.getValue(uid)
                    val transfer = app.byDay.getValue(day)
                    assertEquals(rx, transfer.received)
                    assertEquals(tx, transfer.sent)
                    daily += rx + tx
                }
                assertEquals(bytes, daily)
                verified += daily
            }
            assertEquals(verified, report.totalBytes)
            assumeTrue("Requires at least one matching transfer", verified > 0)
        } finally {
            db.close()
        }
    }
}
