package io.yomzan.app.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.yomzan.app.MainActivity
import io.yomzan.app.R
import io.yomzan.app.core.updater.AppUpdateManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

@HiltWorker
class ReleaseCheckWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val updates: AppUpdateManager
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        updates.checkInBackground()
        Result.success()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // Keep the normal interval on GitHub outages or rate limits.
        Result.success()
    }
}

internal object ReleaseAlerts {
    const val OPEN = "io.yomzan.app.OPEN_UPDATE"
    private const val CHANNEL = "yomzan_releases"
    private const val ALERT_ID = 2102
    private const val WORK = "yomzan_release_check"
    private const val HOURS = 6L

    suspend fun schedule(context: Context, enabled: Boolean) = withContext(Dispatchers.IO) {
        val work = WorkManager.getInstance(context)
        val operation = if (enabled) {
            val request = PeriodicWorkRequestBuilder<ReleaseCheckWorker>(HOURS, TimeUnit.HOURS)
                .setInitialDelay(HOURS, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
        } else {
            work.cancelUniqueWork(WORK)
        }
        operation.result.get()
        Unit
    }

    fun allowed(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        val service = context.getSystemService(NotificationManager::class.java) ?: return false
        return service.areNotificationsEnabled() &&
            service.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun settingsIntent(context: Context): Intent {
        val service = context.getSystemService(NotificationManager::class.java)
        val channelOnly = service?.areNotificationsEnabled() == true &&
            service.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE
        return Intent(if (channelOnly) Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
            else Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            if (channelOnly) putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL)
        }
    }

    fun dismiss(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(ALERT_ID)
    }

    fun post(context: Context, version: String): Boolean {
        val service = context.getSystemService(NotificationManager::class.java) ?: return false
        if (!allowed(context)) return false
        if (service.getNotificationChannel(CHANNEL) == null) {
            service.createNotificationChannel(NotificationChannel(
                CHANNEL, context.getString(R.string.update_alerts), NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            })
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            action = OPEN
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val tap = PendingIntent.getActivity(context, ALERT_ID, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_yomzan)
            .setContentTitle(context.getString(R.string.update_alert_title, version))
            .setContentText(context.getString(R.string.update_alert_body))
            .setContentIntent(tap)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        if (!allowed(context)) return false
        service.notify(ALERT_ID, notification)
        return true
    }
}
