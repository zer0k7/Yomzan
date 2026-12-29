package io.yomzan.app.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.yomzan.app.core.util.PermissionHelper
import io.yomzan.app.domain.usecase.SyncUsageDataUseCase
import io.yomzan.app.core.util.DateTimeUtils

@HiltWorker
class DailyUsageSyncWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted workerParams: WorkerParameters,
    private val cycleAlert: CycleAlert,
    private val syncUsageDataUseCase: SyncUsageDataUseCase,
    private val syncDataUsageUseCase: io.yomzan.app.domain.usecase.SyncDataUsageUseCase,
) : CoroutineWorker(context, workerParams) {

    override suspend fun doWork(): Result {
        if (!PermissionHelper.hasUsageStatsPermission(context)) {
            return Result.success()
        }

        return try {
            // Revisit yesterday to capture the interval between the last run and midnight IST.
            val today = DateTimeUtils.getStartOfDay()
            val yesterday = DateTimeUtils.getStartOfDay(today - 1)
            syncUsageDataUseCase.syncDate(yesterday)
            syncUsageDataUseCase.syncDate(today)
            syncDataUsageUseCase.syncDate(yesterday)
            syncDataUsageUseCase.syncDate(today)
            io.yomzan.app.ui.widget.YomzanWidgetUpdater.updateAll(context)
            io.yomzan.app.service.YomzanTileUpdater.updateAll(context)

            // An unavailable notification service must not trigger another usage sync.
            try {
                cycleAlert.checkAfterSync()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The next normal sync can check again.
            }
            Result.success()
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
