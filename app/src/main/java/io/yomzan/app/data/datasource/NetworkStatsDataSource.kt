package io.yomzan.app.data.datasource

import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import dagger.hilt.android.qualifiers.ApplicationContext
import io.yomzan.app.core.util.PermissionHelper
import io.yomzan.app.domain.model.AppCategory
import io.yomzan.app.domain.model.CategoryDataShare
import io.yomzan.app.domain.model.DailyDataUsageSummary
import io.yomzan.app.domain.model.DataUsageInfo
import io.yomzan.app.domain.model.HourlyDataPoint
import io.yomzan.app.domain.model.MobileTransfer
import io.yomzan.app.domain.model.mergeNetworkApps
import io.yomzan.app.domain.model.overnightUsage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NetworkStatsDataSource @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val networkStatsManager by lazy {
        context.getSystemService(Context.NETWORK_STATS_SERVICE) as? NetworkStatsManager
    }

    private val packageManager: PackageManager by lazy {
        context.packageManager
    }

    private companion object {
        const val HOUR_MS = 3_600_000L
        const val NIGHT_HOURS = 7
    }

    // NetworkStatsManager uses legacy transport constants for device-wide mobile history.
    @Suppress("DEPRECATION")
    internal fun mobileByUid(start: Long, end: Long): Map<Int, MobileTransfer>? {
        val manager = networkStatsManager ?: return null
        val totals = mutableMapOf<Int, MobileTransfer>()
        val available = readBuckets(manager, ConnectivityManager.TYPE_MOBILE, start, end) { uid, rx, tx ->
            val transfer = MobileTransfer(rx, tx)
            if (transfer.bytes > 0L) totals[uid] = totals[uid]?.plus(transfer) ?: transfer
        }
        if (!available) return null
        // Do not present missing UID counters as a measured zero.
        val device = manager.querySummaryForDevice(ConnectivityManager.TYPE_MOBILE, null, start, end) ?: return null
        val total = MobileTransfer(device.rxBytes, device.txBytes)
        if (totals.isEmpty() != (total.bytes == 0L)) return null
        return totals
    }

    private fun readBuckets(
        manager: NetworkStatsManager, transport: Int, start: Long, end: Long,
        collect: (Int, Long, Long) -> Unit
    ): Boolean {
        val stats = manager.querySummary(transport, null, start, end) ?: return false
        try {
            val bucket = NetworkStats.Bucket()
            while (stats.hasNextBucket()) {
                if (!stats.getNextBucket(bucket)) return false
                collect(bucket.uid, bucket.rxBytes, bucket.txBytes)
            }
        } finally {
            stats.close()
        }
        return true
    }

    fun isInstalled(packageName: String): Boolean = try {
        packageManager.getApplicationInfo(packageName, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    suspend fun getNetworkUsage(
        startTimeMillis: Long,
        endTimeMillis: Long,
        includeInsights: Boolean = true
    ): DailyDataUsageSummary = withContext(Dispatchers.IO) {
        val manager = networkStatsManager
        if (manager == null || !PermissionHelper.hasUsageStatsPermission(context)) {
            return@withContext DailyDataUsageSummary(dateEpochMillis = startTimeMillis, incomplete = true)
        }

        val through = minOf(System.currentTimeMillis(), endTimeMillis)
        if (through <= startTimeMillis) return@withContext DailyDataUsageSummary(startTimeMillis)
        var wifiTotalRx = 0L
        var wifiTotalTx = 0L
        var mobileTotalRx = 0L
        var mobileTotalTx = 0L
        var hotspotRx = 0L
        var hotspotTx = 0L

        var wifiAvailable = false
        var mobileAvailable = false
        // 1. Device summaries
        try {
            val wifiSummary = manager.querySummaryForDevice(
                ConnectivityManager.TYPE_WIFI,
                null,
                startTimeMillis,
                through
            )
            wifiTotalRx = wifiSummary.rxBytes
            wifiTotalTx = wifiSummary.txBytes
            wifiAvailable = true
        } catch (_: Exception) { }

        try {
            val mobileSummary = manager.querySummaryForDevice(
                ConnectivityManager.TYPE_MOBILE,
                null,
                startTimeMillis,
                through
            )
            mobileTotalRx = mobileSummary.rxBytes
            mobileTotalTx = mobileSummary.txBytes
            mobileAvailable = true
        } catch (_: Exception) { }

        // Data map keyed by UID
        data class UidData(
            var wifiRx: Long = 0L,
            var wifiTx: Long = 0L,
            var mobileRx: Long = 0L,
            var mobileTx: Long = 0L
        )

        val uidMap = mutableMapOf<Int, UidData>()

        // Some devices expose UID buckets even if the device-level query is unavailable.
        val wifiApps = try {
            readBuckets(manager, ConnectivityManager.TYPE_WIFI, startTimeMillis, through) { uid, rx, tx ->
                val entry = uidMap.getOrPut(uid) { UidData() }
                entry.wifiRx += rx
                entry.wifiTx += tx
            }
        } catch (_: Exception) { false }
        val mobileApps = try {
            readBuckets(manager, ConnectivityManager.TYPE_MOBILE, startTimeMillis, through) { uid, rx, tx ->
                val entry = uidMap.getOrPut(uid) { UidData() }
                entry.mobileRx += rx
                entry.mobileTx += tx
            }
        } catch (_: Exception) { false }
        if (wifiTotalRx + wifiTotalTx == 0L) {
            wifiTotalRx = uidMap.values.sumOf { it.wifiRx }
            wifiTotalTx = uidMap.values.sumOf { it.wifiTx }
        }
        if (mobileTotalRx + mobileTotalTx == 0L) {
            mobileTotalRx = uidMap.values.sumOf { it.mobileRx }
            mobileTotalTx = uidMap.values.sumOf { it.mobileTx }
        }

        // 4. Convert UIDs to App records
        val appUsageList = mutableListOf<DataUsageInfo>()

        val appsByUid = mutableMapOf<Int, DataUsageInfo>()
        for ((uid, data) in uidMap) {
            ensureActive()
            val totalBytes = data.wifiRx + data.wifiTx + data.mobileRx + data.mobileTx
            if (totalBytes <= 0) continue

            when (uid) {
                NetworkStats.Bucket.UID_TETHERING -> {
                    hotspotRx += data.mobileRx + data.wifiRx
                    hotspotTx += data.mobileTx + data.wifiTx
                    appUsageList.add(
                        DataUsageInfo(
                            packageName = "system.tethering.hotspot",
                            appLabel = "Mobile Hotspot & Tethering",
                            wifiRxBytes = data.wifiRx,
                            wifiTxBytes = data.wifiTx,
                            mobileRxBytes = data.mobileRx,
                            mobileTxBytes = data.mobileTx,
                            isRemoved = false,
                            isHotspot = true,
                            category = AppCategory.SYSTEM
                        )
                    )
                }
                NetworkStats.Bucket.UID_REMOVED -> {
                    appUsageList.add(
                        DataUsageInfo(
                            packageName = "system.uid.removed",
                            appLabel = "Removed Apps",
                            wifiRxBytes = data.wifiRx,
                            wifiTxBytes = data.wifiTx,
                            mobileRxBytes = data.mobileRx,
                            mobileTxBytes = data.mobileTx,
                            isRemoved = true,
                            isHotspot = false,
                            category = AppCategory.REMOVED
                        )
                    )
                }
                else -> {
                    val packages = try {
                        packageManager.getPackagesForUid(uid)
                    } catch (_: Exception) {
                        null
                    }

                    if (!packages.isNullOrEmpty()) {
                        val pkgName = packages[0]
                        val appLabel = try {
                            val appInfo = packageManager.getApplicationInfo(pkgName, 0)
                            packageManager.getApplicationLabel(appInfo).toString()
                        } catch (_: Exception) {
                            pkgName
                        }

                        appUsageList.add(
                            DataUsageInfo(
                                packageName = pkgName,
                                appLabel = appLabel,
                                wifiRxBytes = data.wifiRx,
                                wifiTxBytes = data.wifiTx,
                                mobileRxBytes = data.mobileRx,
                                mobileTxBytes = data.mobileTx,
                                isRemoved = false,
                                isHotspot = false,
                                category = AppCategory.OTHER
                            )
                        )
                    } else {
                        appUsageList.add(
                            DataUsageInfo(
                                packageName = "system.uid.$uid",
                                appLabel = "Android System ($uid)",
                                wifiRxBytes = data.wifiRx,
                                wifiTxBytes = data.wifiTx,
                                mobileRxBytes = data.mobileRx,
                                mobileTxBytes = data.mobileTx,
                                isRemoved = false,
                                isHotspot = false,
                                category = AppCategory.SYSTEM
                            )
                        )
                    }
                }
            }
            appsByUid[uid] = appUsageList.last()
        }

        // Multiple Android profiles can return separate UIDs for a single stored package.
        val sortedApps = mergeNetworkApps(appUsageList).sortedByDescending { it.totalBytes }
        val topWifi = sortedApps.filter { it.wifiTotalBytes > 0 }.maxByOrNull { it.wifiTotalBytes }
        val topMobile = sortedApps.filter { it.mobileTotalBytes > 0 }.maxByOrNull { it.mobileTotalBytes }

        // 7. Category Distribution
        val grandTotal = (wifiTotalRx + wifiTotalTx) + (mobileTotalRx + mobileTotalTx)
        val categoryShares = sortedApps.groupBy { it.category }.map { (cat, list) ->
            val catTotal = list.sumOf { it.totalBytes }
            val pct = if (grandTotal > 0) (catTotal.toFloat() / grandTotal.toFloat()) * 100f else 0f
            CategoryDataShare(category = cat, totalBytes = catTotal, percentage = pct)
        }.sortedByDescending { it.totalBytes }

        // Use the actual midnight-to-07:00 UID buckets, never a fraction of a full day.
        val night = mutableMapOf<Int, Long>()
        if (includeInsights) {
            val end = minOf(through, startTimeMillis + NIGHT_HOURS * HOUR_MS)
            for (transport in listOf(ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_MOBILE)) {
                try {
                    readBuckets(manager, transport, startTimeMillis, end) { uid, rx, tx ->
                        night[uid] = (night[uid] ?: 0L) + rx + tx
                    }
                } catch (_: Exception) {
                    // The other transport may still have data.
                }
            }
        }

        DailyDataUsageSummary(
            dateEpochMillis = startTimeMillis,
            totalWifiRxBytes = wifiTotalRx,
            totalWifiTxBytes = wifiTotalTx,
            totalWifiBytes = wifiTotalRx + wifiTotalTx,
            totalMobileRxBytes = mobileTotalRx,
            totalMobileTxBytes = mobileTotalTx,
            totalMobileBytes = mobileTotalRx + mobileTotalTx,
            totalHotspotBytes = hotspotRx + hotspotTx,
            grandTotalBytes = (wifiTotalRx + wifiTotalTx) + (mobileTotalRx + mobileTotalTx),
            appUsageList = sortedApps,
            incomplete = (!wifiAvailable && !wifiApps) || (!mobileAvailable && !mobileApps) ||
                (!wifiApps && wifiTotalRx + wifiTotalTx > 0) || (!mobileApps && mobileTotalRx + mobileTotalTx > 0),
            categoryShares = categoryShares,
            sleepDataLeaks = overnightUsage(appsByUid, night),
            totalSleepBytes = night.values.sum(),
            topWifiApp = topWifi,
            topMobileApp = topMobile
        )
    }

    /** Run after the initial totals are visible and outside the daily snapshot lock. */
    suspend fun hourlyUsage(startTimeMillis: Long, endTimeMillis: Long): List<HourlyDataPoint> = withContext(Dispatchers.IO) {
        val manager = networkStatsManager ?: return@withContext emptyList()
        if (!PermissionHelper.hasUsageStatsPermission(context)) return@withContext emptyList()
        val through = minOf(System.currentTimeMillis(), endTimeMillis)
        val hourlyDataPoints = mutableListOf<HourlyDataPoint>()
        for (h in 0..23) {
            ensureActive()
            val hStart = startTimeMillis + (h * HOUR_MS)
            if (hStart >= through) {
                hourlyDataPoints.add(HourlyDataPoint(h))
                continue
            }
            val hEnd = minOf(hStart + HOUR_MS, through)
            var hWifi = 0L
            var hMobile = 0L
            try {
                val wSummary = manager.querySummaryForDevice(ConnectivityManager.TYPE_WIFI, null, hStart, hEnd)
                hWifi = wSummary.rxBytes + wSummary.txBytes
            } catch (_: Exception) { }
            try {
                val mSummary = manager.querySummaryForDevice(ConnectivityManager.TYPE_MOBILE, null, hStart, hEnd)
                hMobile = mSummary.rxBytes + mSummary.txBytes
            } catch (_: Exception) { }
            hourlyDataPoints.add(HourlyDataPoint(hour = h, wifiBytes = hWifi, mobileBytes = hMobile))
        }

        hourlyDataPoints
    }
}
