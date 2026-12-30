package io.yomzan.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import io.yomzan.app.worker.UsageSchedule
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
        // Tracking Health can re-register the unique job if WorkManager is unavailable at startup.
        runCatching { UsageSchedule.ensure(this) }
    }
}
