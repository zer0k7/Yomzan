package io.yomzan.app.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.yomzan.app.core.util.PermissionHelper
import io.yomzan.app.data.repository.TrackingHealthRepository

@HiltWorker
class DailyUsageSyncWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted workerParams: WorkerParameters,
    private val cycleAlert: CycleAlert,
    private val tracking: TrackingHealthRepository,
) : CoroutineWorker(context, workerParams) {

    override suspend fun doWork(): Result {
        if (!PermissionHelper.hasUsageStatsPermission(context)) {
            return Result.success()
        }

        return try {
            val sync = tracking.sync(background = true)
            io.yomzan.app.ui.widget.YomzanWidgetUpdater.updateAll(context)
            io.yomzan.app.service.YomzanTileUpdater.updateAll(context)

            // An unavailable notification service must not trigger another usage sync.
            try {
                if (sync.networkRead) cycleAlert.checkAfterSync()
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
