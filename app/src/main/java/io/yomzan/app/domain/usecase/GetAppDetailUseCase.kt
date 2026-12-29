package io.yomzan.app.domain.usecase

import io.yomzan.app.domain.model.AppDetailInfo
import io.yomzan.app.domain.repository.UsageRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class GetAppDetailUseCase @Inject constructor(
    private val usageRepository: UsageRepository
) {
    operator fun invoke(packageName: String, dateStartEpochMillis: Long): Flow<AppDetailInfo> {
        return usageRepository.getAppDetail(packageName, dateStartEpochMillis)
    }
}
