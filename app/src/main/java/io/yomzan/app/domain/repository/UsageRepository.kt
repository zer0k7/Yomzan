package io.yomzan.app.domain.repository

import io.yomzan.app.domain.model.AppDetailInfo
import io.yomzan.app.domain.model.AppUsageInfo
import io.yomzan.app.domain.model.CustomAppOverride
import io.yomzan.app.domain.model.DailyUsageSummary
import io.yomzan.app.domain.model.DisciplineStreaks
import io.yomzan.app.domain.model.RangeUsageReport
import io.yomzan.app.domain.model.ReportHistory
import io.yomzan.app.domain.model.ReportSelection
import io.yomzan.app.domain.model.TimelineData
import io.yomzan.app.domain.model.TimelinePeriod
import io.yomzan.app.domain.model.SessionDay
import kotlinx.coroutines.flow.Flow

interface UsageRepository {
    suspend fun recentSessionDays(): List<SessionDay>

    /** True only for a fresh reading, never a fallback to saved history. */
    suspend fun syncUsageForDate(dateStartEpochMillis: Long): Boolean

    suspend fun syncUsageForRange(startDateEpochMillis: Long, endDateEpochMillis: Long)

    fun getDailyUsage(dateStartEpochMillis: Long): Flow<DailyUsageSummary>

    fun getRangeUsage(startDateEpochMillis: Long, endDateEpochMillis: Long): Flow<List<AppUsageInfo>>

    fun getTimelineData(period: TimelinePeriod, referenceEpochMillis: Long): Flow<TimelineData>

    fun getRemovedAppsUsage(): Flow<List<AppUsageInfo>>

    suspend fun detectAndMarkRemovedApps()

    suspend fun getTodayTotalScreenTimeMillis(): Long

    suspend fun getTodaySummary(): DailyUsageSummary

    fun getReportHistory(selection: ReportSelection): Flow<ReportHistory>

    fun getRangeReport(startDateEpochMillis: Long, endDateEpochMillis: Long): Flow<RangeUsageReport>

    suspend fun getEarliestRecordedDate(): Long?

    suspend fun getTotalDaysTracked(): Int

    fun getAppDetail(packageName: String, dateStartEpochMillis: Long): Flow<AppDetailInfo>

    fun getDisciplineStreaks(goalMinutes: Int): Flow<DisciplineStreaks>

    suspend fun saveAppOverride(override: CustomAppOverride)

    fun getAppOverride(packageName: String): Flow<CustomAppOverride?>

    fun getAllAppOverrides(): Flow<List<CustomAppOverride>>

}
