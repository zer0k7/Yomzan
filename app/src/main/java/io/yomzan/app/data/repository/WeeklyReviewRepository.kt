package io.yomzan.app.data.repository

import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.data.local.dao.NetworkUsageDao
import io.yomzan.app.data.local.dao.UsageDao
import io.yomzan.app.data.local.preferences.UserPreferencesRepository
import io.yomzan.app.domain.model.ReviewDay
import io.yomzan.app.domain.model.ReviewWeek
import io.yomzan.app.domain.model.WeeklyReview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import javax.inject.Inject

class WeeklyReviewRepository @Inject constructor(
    private val usage: UsageDao,
    private val network: NetworkUsageDao,
    private val preferences: UserPreferencesRepository
) {
    internal fun observe(week: ReviewWeek) = combine(
        usage.getSummariesInRange(week.previousStart, week.window.end),
        usage.getUsageForRange(week.previousStart, week.window.end),
        network.getDailySummariesForRange(week.previousStart, week.window.end),
        preferences.userSettingsFlow
    ) { screens, apps, transfers, settings ->
        val time = screens.associateBy { it.dateStartEpochMillis }
        val data = transfers.associateBy { it.dateStartEpochMillis }
        val rows = apps.groupBy { it.dateStartEpochMillis }
        val days = (time.keys + data.keys).associate { start ->
            val summary = time[start]
            val traffic = data[start]
            val appRows = rows[start].orEmpty()
            val launches = if (summary != null && appRows.size == summary.activeAppsCount)
                appRows.sumOf { it.launchCount.toLong() } else null
            DateTimeUtils.toZonedDateTime(start).toLocalDate() to ReviewDay(
                summary?.totalScreenTimeMillis, traffic?.totalMobileBytes, traffic?.totalWifiBytes,
                summary?.topAppLabel, launches
            )
        }
        WeeklyReview(week, days, settings)
    }.flowOn(Dispatchers.Default)
}
