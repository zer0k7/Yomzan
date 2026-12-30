package io.yomzan.app

import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.net.ConnectivityManager
import androidx.test.platform.app.InstrumentationRegistry
import io.yomzan.app.core.util.AppIconHelper
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.core.util.PermissionHelper
import io.yomzan.app.data.datasource.NetworkStatsDataSource
import io.yomzan.app.data.repository.DataSpikeRepository
import io.yomzan.app.domain.model.comparisonDays
import io.yomzan.app.domain.model.snapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class DataSpikeDeviceTest {
    // NetworkStatsManager needs the mobile transport constant. API 26 requires integer package flags.
    @Suppress("DEPRECATION")
    @Test fun completedDayAndEverySelectableBarMatchAndroidCounters() = runBlocking(Dispatchers.IO) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue("Requires Usage Access", PermissionHelper.hasUsageStatsPermission(context))
        val day = DateTimeUtils.getStartOfDay(DateTimeUtils.getStartOfDay() - 1)
        val report = DataSpikeRepository(context, NetworkStatsDataSource(context), AppIconHelper(context)).scan(day)
        assumeTrue("Requires mobile traffic from an eligible app yesterday", report.apps.isNotEmpty())
        val service = context.getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager
        val pm = context.packageManager
        for (date in comparisonDays(day) + day) {
            val apps = report.apps.filter { date == day || it.previous[date] != null }
            if (apps.isEmpty()) continue
            val stats = requireNotNull(service.querySummary(ConnectivityManager.TYPE_MOBILE, null,
                date, DateTimeUtils.getEndOfDay(date)))
            val raw = mutableMapOf<Int, Pair<Long, Long>>()
            try {
                val bucket = NetworkStats.Bucket()
                while (stats.hasNextBucket()) {
                    assertTrue(stats.getNextBucket(bucket))
                    val (rx, tx) = raw[bucket.uid] ?: (0L to 0L)
                    raw[bucket.uid] = (rx + bucket.rxBytes) to (tx + bucket.txBytes)
                }
            } finally {
                stats.close()
            }
            for (app in apps) {
                val info = pm.getPackageInfo(app.packageName, 0)
                val uid = requireNotNull(info.applicationInfo).uid
                assertTrue(info.firstInstallTime <= date)
                assertEquals(app.packageName, pm.getPackagesForUid(uid)?.singleOrNull())
                val (rx, tx) = raw.getValue(uid)
                val snapshot = report.snapshot(app, date)
                assertEquals(date, snapshot.window.start)
                assertEquals(rx, snapshot.summary.totalMobileRxBytes)
                assertEquals(tx, snapshot.summary.totalMobileTxBytes)
                assertEquals(rx + tx, snapshot.summary.appUsageList.single().totalBytes)
            }
        }
    }
}
