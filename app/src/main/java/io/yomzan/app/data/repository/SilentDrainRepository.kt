package io.yomzan.app.data.repository

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.yomzan.app.core.util.AppIconHelper
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.core.util.PermissionHelper
import io.yomzan.app.data.datasource.NetworkStatsDataSource
import io.yomzan.app.data.local.dao.UsageDao
import io.yomzan.app.domain.model.*
import io.yomzan.app.domain.repository.UsageRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import javax.inject.Inject

class SilentDrainRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val usage: UsageRepository,
    private val dao: UsageDao,
    private val network: NetworkStatsDataSource,
    private val labels: AppIconHelper
) {
    internal suspend fun scan(today: Long): DrainReport = withContext(Dispatchers.IO) {
        check(PermissionHelper.hasUsageStatsPermission(context))
        val window = drainWindow(minOf(today, System.currentTimeMillis()))
        val scan = DrainScan(window)
        val mobile = MobileAppReader(context, network)
        for (date in DateTimeUtils.getDaysInRange(window.start, window.end).asReversed()) {
            ensureActive()
            val day = date.atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()
            // Backfill only while Android still retains events, using the same accounting as Timeline.
            var active = dao.activePackagesForDrain(day)
            if (active == null) {
                usage.syncUsageForDate(day)
                active = dao.activePackagesForDrain(day) ?: continue
            }
            ensureActive()
            val traffic = mobile.read(day, DateTimeUtils.getEndOfDay(day)) ?: continue
            scan.record(day, active, traffic)
        }
        check(PermissionHelper.hasUsageStatsPermission(context))
        scan.report { labels.getAppLabel(it) }
    }
}
