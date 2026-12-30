package io.yomzan.app.worker

import android.content.Context
import androidx.work.*
import io.yomzan.app.core.util.Constants
import io.yomzan.app.domain.model.SyncSchedule
import kotlinx.coroutines.flow.*
import java.util.concurrent.TimeUnit

internal object UsageSchedule {
    fun ensure(context: Context) = WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        Constants.WORKER_SYNC_TAG, ExistingPeriodicWorkPolicy.KEEP,
        PeriodicWorkRequestBuilder<DailyUsageSyncWorker>(1, TimeUnit.HOURS).build()
    )

    fun observe(context: Context): Flow<SyncSchedule> = flow {
        emitAll(WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(Constants.WORKER_SYNC_TAG))
    }.map { work ->
        val active = work.filterNot { it.state.isFinished }
        when {
            active.isEmpty() -> SyncSchedule.MISSING
            active.any { it.state == WorkInfo.State.RUNNING } -> SyncSchedule.RUNNING
            active.any { it.runAttemptCount > 0 } -> SyncSchedule.RETRYING
            active.any { it.state == WorkInfo.State.ENQUEUED } -> SyncSchedule.SCHEDULED
            else -> SyncSchedule.UNKNOWN
        }
    }.catch { emit(SyncSchedule.UNKNOWN) }.distinctUntilChanged()
}
