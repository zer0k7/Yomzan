package io.yomzan.app.domain.usecase

import io.yomzan.app.domain.model.AppEdits
import kotlinx.coroutines.flow.first
import io.yomzan.app.domain.repository.UsageRepository
import javax.inject.Inject

class SaveAppOverrideUseCase @Inject constructor(
    private val usageRepository: UsageRepository
) {
    suspend operator fun invoke(edits: AppEdits) {
        val latest = usageRepository.getAppOverride(edits.before.packageName).first()
        usageRepository.saveAppOverride(edits.applyTo(latest))
    }
}
