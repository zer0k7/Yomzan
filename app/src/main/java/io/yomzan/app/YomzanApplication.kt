package io.yomzan.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.HiltAndroidApp
import io.yomzan.app.core.util.Constants
import io.yomzan.app.worker.DailyUsageSyncWorker
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@HiltAndroidApp
class YomzanApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        schedulePeriodicUsageSync()
    }

    private fun schedulePeriodicUsageSync() {
        try {
            val syncRequest = PeriodicWorkRequestBuilder<DailyUsageSyncWorker>(
                1, TimeUnit.HOURS
            ).build()

            WorkManager.getInstance(this).enqueueUniquePeriodicWork(
                Constants.WORKER_SYNC_TAG,
                ExistingPeriodicWorkPolicy.KEEP,
                syncRequest
            )
        } catch (_: Exception) { }
    }
}
