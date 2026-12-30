package io.yomzan.app.data.repository

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.yomzan.app.core.util.AppIconHelper
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.core.util.PermissionHelper
import io.yomzan.app.data.datasource.NetworkStatsDataSource
import io.yomzan.app.domain.model.MobileTransfer
import io.yomzan.app.domain.model.SpikeReport
import io.yomzan.app.domain.model.comparisonDays
import io.yomzan.app.domain.model.spikeReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import javax.inject.Inject

class DataSpikeRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val network: NetworkStatsDataSource,
    private val labels: AppIconHelper
) {
    internal suspend fun scan(day: Long): SpikeReport = withContext(Dispatchers.IO) {
        check(PermissionHelper.hasUsageStatsPermission(context))
        val end = minOf(System.currentTimeMillis(), DateTimeUtils.getEndOfDay(day))
        val reader = MobileAppReader(context, network)
        val current = checkNotNull(reader.read(day, end))
        val history = mutableMapOf<Long, Map<String, MobileTransfer>>()
        if (current.isNotEmpty()) {
            for (date in comparisonDays(day)) {
                val counters = reader.read(date, DateTimeUtils.getEndOfDay(date)) ?: continue
                history[date] = counters.filterKeys { it in current }
            }
        }
        ensureActive()
        check(PermissionHelper.hasUsageStatsPermission(context))
        spikeReport(day, end, current, history) { labels.getAppLabel(it) }
    }
}
