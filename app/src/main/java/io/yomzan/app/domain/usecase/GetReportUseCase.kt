package io.yomzan.app.domain.usecase

import io.yomzan.app.domain.model.ReportSelection
import io.yomzan.app.domain.model.matches
import io.yomzan.app.domain.model.AppUsageInfo
import io.yomzan.app.domain.model.DailyUsageSummary
import io.yomzan.app.domain.model.ReportFilter
import io.yomzan.app.domain.repository.UsageRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class GetReportUseCase(
    private val usageRepository: UsageRepository
) {
    fun history(selection: ReportSelection) = usageRepository.getReportHistory(selection)

    fun getDailyReport(
        dateEpochMillis: Long,
        filter: ReportFilter = ReportFilter()
    ): Flow<DailyUsageSummary> {
        return usageRepository.getDailyUsage(dateEpochMillis).map { summary ->
            val filteredApps = applyFilter(summary.apps, filter)
            val top = filteredApps.maxByOrNull { it.totalTimeForegroundMillis }
            summary.copy(
                totalScreenTimeMillis = filteredApps.sumOf { it.totalTimeForegroundMillis },
                topAppLabel = top?.appLabel,
                topAppPackage = top?.packageName,
                habitInsights = summary.habitInsights.takeIf { filter == ReportFilter() },
                apps = filteredApps,
                appCount = filteredApps.size
            )
        }
    }

    fun getRangeReport(
        startDateEpochMillis: Long,
        endDateEpochMillis: Long,
        filter: ReportFilter = ReportFilter()
    ): Flow<DailyUsageSummary> {
        return usageRepository.getRangeUsage(startDateEpochMillis, endDateEpochMillis).map { apps ->
            val filteredApps = applyFilter(apps, filter)
            val totalTime = filteredApps.sumOf { it.totalTimeForegroundMillis }
            val top = filteredApps.maxByOrNull { it.totalTimeForegroundMillis }
            DailyUsageSummary(
                dateEpochMillis = startDateEpochMillis,
                totalScreenTimeMillis = totalTime,
                topAppPackage = top?.packageName,
                topAppLabel = top?.appLabel,
                appCount = filteredApps.size,
                apps = filteredApps
            )
        }
    }

    private fun applyFilter(apps: List<AppUsageInfo>, filter: ReportFilter) =
        apps.filter { it.matches(filter) }
}
