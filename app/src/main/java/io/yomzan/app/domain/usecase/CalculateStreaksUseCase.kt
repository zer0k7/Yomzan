package io.yomzan.app.domain.usecase

import io.yomzan.app.domain.model.DisciplineStreaks
import io.yomzan.app.domain.repository.UsageRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class CalculateStreaksUseCase @Inject constructor(
    private val usageRepository: UsageRepository
) {
    operator fun invoke(goalMinutes: Int): Flow<DisciplineStreaks> {
        return usageRepository.getDisciplineStreaks(goalMinutes)
    }
}
