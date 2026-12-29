package io.yomzan.app.domain.usecase

import io.yomzan.app.domain.model.ReportWindow
import io.yomzan.app.domain.model.DailyDataUsageSummary
import io.yomzan.app.domain.model.DataFilter
import io.yomzan.app.domain.model.DataPeriod
import io.yomzan.app.domain.repository.NetworkUsageRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class GetDataUsageUseCase @Inject constructor(
    private val repository: NetworkUsageRepository
) {
    operator fun invoke(
        period: DataPeriod,
        window: ReportWindow,
        filter: DataFilter
    ): Flow<DailyDataUsageSummary> {
        return if (period == DataPeriod.DAY) repository.getDailyDataUsage(window.start, filter)
        else repository.getDataUsageRange(window.start, window.end, filter)
    }
}
