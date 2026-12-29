package io.yomzan.app.data

import android.app.usage.NetworkStatsManager
import android.content.Context
import android.net.ConnectivityManager
import androidx.test.platform.app.InstrumentationRegistry
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.core.util.PermissionHelper
import io.yomzan.app.data.datasource.NetworkStatsDataSource
import io.yomzan.app.domain.model.DataFilter
import io.yomzan.app.domain.model.NetworkTypeFilter
import io.yomzan.app.domain.model.filtered
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Read-only device check. Never grants access, records app names, or modifies the user's Room database. */
class NetworkCounterDeviceTest {
    @Test
    // NetworkStatsManager uses the legacy transport IDs on our supported API levels.
    @Suppress("DEPRECATION")
    fun lastCompletedIstDayMatchesAndroidCounters() = runBlocking(Dispatchers.IO) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue("Usage Access is required for device-wide counters", PermissionHelper.hasUsageStatsPermission(context))
        val manager = context.getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager
        val end = DateTimeUtils.getStartOfDay()
        val start = DateTimeUtils.getStartOfDay(end - 1)
        val reading = NetworkStatsDataSource(context).getNetworkUsage(start, end, includeInsights = false)
        val wifi = requireNotNull(manager.querySummaryForDevice(ConnectivityManager.TYPE_WIFI, null, start, end))
        val mobile = requireNotNull(manager.querySummaryForDevice(ConnectivityManager.TYPE_MOBILE, null, start, end))
        assumeTrue("No traffic recorded yesterday", wifi.rxBytes + wifi.txBytes + mobile.rxBytes + mobile.txBytes > 0)
        assertEquals(wifi.rxBytes, reading.totalWifiRxBytes)
        assertEquals(wifi.txBytes, reading.totalWifiTxBytes)
        assertEquals(mobile.rxBytes, reading.totalMobileRxBytes)
        assertEquals(mobile.txBytes, reading.totalMobileTxBytes)
        val wifiOnly = reading.filtered(DataFilter(networkType = NetworkTypeFilter.WIFI))
        val mobileOnly = reading.filtered(DataFilter(networkType = NetworkTypeFilter.MOBILE))
        assertEquals(reading.grandTotalBytes, wifiOnly.grandTotalBytes + mobileOnly.grandTotalBytes)
    }
}
