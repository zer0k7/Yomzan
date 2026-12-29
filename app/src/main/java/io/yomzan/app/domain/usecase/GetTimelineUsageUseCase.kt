package io.yomzan.app.domain.usecase

import io.yomzan.app.domain.model.TimelineData
import io.yomzan.app.domain.model.TimelinePeriod
import io.yomzan.app.domain.repository.UsageRepository
import kotlinx.coroutines.flow.Flow

class GetTimelineUsageUseCase(
    private val usageRepository: UsageRepository
) {
    operator fun invoke(period: TimelinePeriod, referenceEpochMillis: Long): Flow<TimelineData> {
        return usageRepository.getTimelineData(period, referenceEpochMillis)
    }
}
