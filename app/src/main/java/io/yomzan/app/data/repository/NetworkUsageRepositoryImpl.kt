package io.yomzan.app.data.repository

import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.data.datasource.NetworkStatsDataSource
import io.yomzan.app.data.local.dao.AppOverrideDao
import io.yomzan.app.data.local.dao.NetworkUsageDao
import io.yomzan.app.data.local.entity.AppDataUsageEntity
import io.yomzan.app.data.local.entity.DailyDataUsageEntity
import io.yomzan.app.domain.model.DailyDataUsageSummary
import io.yomzan.app.domain.model.aggregateDays
import io.yomzan.app.domain.model.filtered
import io.yomzan.app.domain.model.DataFilter
import io.yomzan.app.domain.model.DataUsageInfo
import io.yomzan.app.domain.repository.NetworkUsageRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import io.yomzan.app.domain.model.AppCategory
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NetworkUsageRepositoryImpl @Inject constructor(
    private val dataSource: NetworkStatsDataSource,
    private val networkDao: NetworkUsageDao,
    private val appOverrideDao: AppOverrideDao
) : NetworkUsageRepository {

    private companion object { const val HOUR_MILLIS = 3_600_000L }

    override fun getDailyDataUsage(dateMillis: Long, filter: DataFilter): Flow<DailyDataUsageSummary> = flow {
        val day = DateTimeUtils.getStartOfDay(dateMillis)
        val hour = filter.selectedHour
        val summary = if (hour == null) loadDay(day, includeInsights = true, refresh = true) else {
            require(hour in 0..23)
            // Hourly reads must never replace the saved full-day snapshot.
            val start = day + hour * HOUR_MILLIS
            dataSource.getNetworkUsage(start, start + HOUR_MILLIS, includeInsights = false)
                .copy(dateEpochMillis = day)
        }
        val visible = enrichAndFilterSummary(summary, filter)
        emit(visible)
        if (hour == null && !summary.incomplete && summary.grandTotalBytes > 0) {
            val points = dataSource.hourlyUsage(day, DateTimeUtils.getEndOfDay(day))
            if (points.isNotEmpty()) emit(visible.copy(hourlyDataPoints = points))
        }
    }.flowOn(Dispatchers.IO)

    override fun getDataUsageRange(
        startMillis: Long,
        endMillis: Long,
        filter: DataFilter
    ): Flow<DailyDataUsageSummary> = flow {
        val throughToday = minOf(endMillis, DateTimeUtils.getEndOfDay())
        val days = DateTimeUtils.getDaysInRange(startMillis, throughToday).map { date ->
            val day = date.atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()
            loadDay(day)
        }
        emit(enrichAndFilterSummary(aggregateDays(startMillis, days), filter))
    }.flowOn(Dispatchers.IO)

    override suspend fun getSyncedMobileBytes(startMillis: Long, endMillis: Long): Long = withContext(Dispatchers.IO) {
        val today = DateTimeUtils.getStartOfDay()
        val until = minOf(endMillis, DateTimeUtils.getEndOfDay(today))
        val saved = networkDao.getDailySummariesForRange(startMillis, until).first()
            .associateBy { it.dateStartEpochMillis }

        // The worker just synced today. Only backfill missing or incomplete historical days.
        DateTimeUtils.getDaysInRange(startMillis, until).sumOf { date ->
            val day = date.atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()
            val record = saved[day]
            when {
                day == today -> record?.totalMobileBytes ?: 0L
                record != null && record.lastUpdatedEpochMillis >= DateTimeUtils.getEndOfDay(day) ->
                    record.totalMobileBytes
                else -> loadDay(day).totalMobileBytes
            }
        }
    }

    override suspend fun syncDataUsage(dateMillis: Long) = withContext(Dispatchers.IO) {
        readDay(DateTimeUtils.getStartOfDay(dateMillis), includeInsights = false, refresh = true).fresh
    }

    override suspend fun syncDateRange(startMillis: Long, endMillis: Long) {
        for (date in DateTimeUtils.getDaysInRange(startMillis, endMillis)) {
            syncDataUsage(date.atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli())
        }
    }

    private data class DayRead(val summary: DailyDataUsageSummary, val fresh: Boolean)

    private suspend fun loadDay(
        day: Long, includeInsights: Boolean = false, refresh: Boolean = false
    ) = readDay(day, includeInsights, refresh).summary

    private suspend fun readDay(
        day: Long,
        includeInsights: Boolean,
        refresh: Boolean
    ): DayRead = HistoryWrites.network.withLock {
        val readStarted = System.currentTimeMillis()
        val today = DateTimeUtils.getStartOfDay(readStarted)
        if (day > today) return@withLock DayRead(DailyDataUsageSummary(day), false)
        val saved = networkDao.getDailySummary(day).first()
        val end = DateTimeUtils.getEndOfDay(day)
        var incomplete = false
        if (refresh || day == today || saved == null || saved.lastUpdatedEpochMillis < end) {
            val fresh = dataSource.getNetworkUsage(day, end, includeInsights)
            incomplete = fresh.incomplete
            // Android can age out entire days or just one transport. Keep the last complete sample.
            val oldApps = if (saved == null) emptyList() else networkDao.getAppUsagesForRangeDirect(day, end)
            val oldBytes = oldApps.sumOf { it.wifiRxBytes + it.wifiTxBytes + it.mobileRxBytes + it.mobileTxBytes }
            if (saved == null || ((!incomplete || saved.lastUpdatedEpochMillis < end) &&
                    fresh.totalWifiBytes >= saved.totalWifiBytes &&
                    fresh.totalMobileBytes >= saved.totalMobileBytes &&
                    fresh.appUsageList.sumOf { it.totalBytes } >= oldBytes)) {
                // An empty historical query can also mean Android discarded the counters.
                // Confirm a zero only if we already observed this day while it was live.
                val observed = day == today || (saved != null && saved.lastUpdatedEpochMillis > day)
                val empty = fresh.grandTotalBytes == 0L && fresh.appUsageList.isEmpty()
                if (empty && !observed) return@withLock DayRead(fresh.copy(incomplete = true), false)
                if (!empty || !incomplete) saveSummaryToDb(fresh, day, readStarted)
                return@withLock DayRead(fresh, !fresh.incomplete)
            }
        }

        val snapshot = requireNotNull(saved)
        val apps = networkDao.getAppUsagesForRangeDirect(day, end).map {
            DataUsageInfo(
                packageName = it.packageName, appLabel = it.appLabel,
                wifiRxBytes = it.wifiRxBytes, wifiTxBytes = it.wifiTxBytes,
                mobileRxBytes = it.mobileRxBytes, mobileTxBytes = it.mobileTxBytes,
                isRemoved = it.isRemoved, isHotspot = it.isHotspot
            )
        }
        val cached = DailyDataUsageSummary(
            dateEpochMillis = day, totalWifiRxBytes = snapshot.totalWifiRxBytes,
            totalWifiTxBytes = snapshot.totalWifiTxBytes, totalMobileRxBytes = snapshot.totalMobileRxBytes,
            totalMobileTxBytes = snapshot.totalMobileTxBytes, totalHotspotBytes = snapshot.totalHotspotBytes,
            appUsageList = apps, incomplete = incomplete ||
                (day < today && snapshot.lastUpdatedEpochMillis < end)
        )
        DayRead(cached, false)
    }

    private suspend fun saveSummaryToDb(summary: DailyDataUsageSummary, startOfDay: Long, readStarted: Long) {
        val dailyEntity = DailyDataUsageEntity(
            dateStartEpochMillis = startOfDay,
            totalWifiRxBytes = summary.totalWifiRxBytes,
            totalWifiTxBytes = summary.totalWifiTxBytes,
            totalWifiBytes = summary.totalWifiBytes,
            totalMobileRxBytes = summary.totalMobileRxBytes,
            totalMobileTxBytes = summary.totalMobileTxBytes,
            totalMobileBytes = summary.totalMobileBytes,
            totalHotspotBytes = summary.totalHotspotBytes,
            grandTotalBytes = summary.grandTotalBytes,
            // Keep partial counters for history, but retry this day on a later read.
            // A query started before midnight can finish after midnight.
            lastUpdatedEpochMillis = if (summary.incomplete) startOfDay else readStarted
        )

        val appEntities = summary.appUsageList.map { app ->
            AppDataUsageEntity(
                dateStartEpochMillis = startOfDay,
                packageName = app.packageName,
                appLabel = app.appLabel,
                wifiRxBytes = app.wifiRxBytes,
                wifiTxBytes = app.wifiTxBytes,
                mobileRxBytes = app.mobileRxBytes,
                mobileTxBytes = app.mobileTxBytes,
                isRemoved = app.isRemoved,
                isHotspot = app.isHotspot
            )
        }

        networkDao.saveFullDailyDataUsage(dailyEntity, appEntities)
    }

    private suspend fun enrichAndFilterSummary(
        summary: DailyDataUsageSummary,
        filter: DataFilter
    ): DailyDataUsageSummary {
        val overrides = appOverrideDao.getAllOverridesDirect().associateBy { it.packageName }

        // Filter network type
        val apps = summary.appUsageList.map { app ->
            val override = overrides[app.packageName]
            val removed = app.isRemoved || (!app.isHotspot && !app.packageName.startsWith("system.uid.") &&
                !dataSource.isInstalled(app.packageName))
            val category = if (removed) AppCategory.REMOVED else override?.customCategory?.let {
                runCatching { io.yomzan.app.domain.model.AppCategory.valueOf(it) }.getOrNull()
            } ?: app.category
            app.copy(
                category = category,
                isRemoved = removed,
                isWifiPreferred = override?.isWifiPreferred ?: false
            )
        }
        return summary.copy(appUsageList = apps).filtered(filter)
    }
}
