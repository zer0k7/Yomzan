package io.yomzan.app.domain.usecase

import io.yomzan.app.domain.model.CustomAppOverride
import io.yomzan.app.domain.repository.UsageRepository
import javax.inject.Inject

class SaveAppOverrideUseCase @Inject constructor(
    private val usageRepository: UsageRepository
) {
    suspend operator fun invoke(override: CustomAppOverride) {
        usageRepository.saveAppOverride(override)
    }
}
