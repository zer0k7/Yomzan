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
import dagger.hilt.android.qualifiers.ApplicationContext
import io.yomzan.app.MainActivity
import io.yomzan.app.R
import io.yomzan.app.core.util.Constants
import io.yomzan.app.core.util.DataSizeUtils
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.core.util.PermissionHelper
import io.yomzan.app.data.local.preferences.UserPreferencesRepository
import io.yomzan.app.data.local.preferences.AppLockStore
import io.yomzan.app.domain.model.BillingPlan
import io.yomzan.app.domain.model.CycleAlertPolicy
import io.yomzan.app.domain.repository.NetworkUsageRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CycleAlert @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: UserPreferencesRepository,
    private val network: NetworkUsageRepository
) {
    private val changes = Mutex()
    private val manager get() = context.getSystemService(NotificationManager::class.java)

    companion object {
        private const val CHANNEL = "mobile_cycle_warning"
        private const val ALERT_ID = 2101

        fun hideAmounts(context: Context) {
            context.getSystemService(NotificationManager::class.java)?.cancel(ALERT_ID)
        }

        fun allowed(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return false
            val manager = context.getSystemService(NotificationManager::class.java) ?: return false
            return manager.areNotificationsEnabled() &&
                manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
        }

        fun openSystemSettings(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val channelBlocked = manager?.areNotificationsEnabled() == true &&
                manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE
            val action = if (channelBlocked) Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
                else Settings.ACTION_APP_NOTIFICATION_SETTINGS
            val intent = Intent(action).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            if (channelBlocked) intent.putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL)
            try {
                context.startActivity(intent)
            } catch (_: android.content.ActivityNotFoundException) {
                PermissionHelper.openAppSettings(context)
            }
        }
    }

    private fun ensureChannel() {
        val service = manager ?: return
        if (service.getNotificationChannel(CHANNEL) != null) return
        service.createNotificationChannel(NotificationChannel(
            CHANNEL, context.getString(R.string.cycle_alert_title), NotificationManager.IMPORTANCE_LOW
        ).apply {
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        })
    }

    suspend fun setEnabled(enabled: Boolean) = changes.withLock {
        if (enabled && !preferences.userSettingsFlow.first().billingPlan.hasAllowance) return@withLock false
        if (enabled) ensureChannel()
        val accepted = enabled && allowed(context)
        preferences.setCycleAlertEnabled(accepted)
        if (!accepted) dismiss()
        accepted == enabled
    }

    fun dismiss() {
        manager?.cancel(ALERT_ID)
    }

    suspend fun savePlan(plan: BillingPlan): Unit = changes.withLock {
        val previous = preferences.userSettingsFlow.first().billingPlan
        preferences.updateBillingPlan(plan)
        if (previous != plan) dismiss()
    }

    suspend fun checkAfterSync() {
        val settings = preferences.userSettingsFlow.first()
        if (!settings.cycleAlertEnabled || !settings.isOnboardingCompleted || !allowed(context)) return
        val now = System.currentTimeMillis()
        val plan = settings.billingPlan
        val window = plan.windowAt(now)
        if (!CycleAlertPolicy.isEligible(settings.cycleAlertEnabled, window, now, preferences.lastCycleAlertAt())) return

        // Use the same unfiltered total as Data > Cycle. This also fills missing historical days.
        val used = network.getSyncedMobileBytes(window.start, window.end)
        if (!CycleAlertPolicy.thresholdReached(used, plan)) return

        changes.withLock {
            val current = preferences.userSettingsFlow.first()
            if (!current.cycleAlertEnabled || current.billingPlan != plan ||
                !PermissionHelper.hasUsageStatsPermission(context)
            ) return
            val service = manager ?: return
            ensureChannel()
            if (!allowed(context)) return
            val sendTime = System.currentTimeMillis()
            if (sendTime !in window.start until window.end) return
            val remaining = (plan.allowanceBytes - used).coerceAtLeast(0)
            val title = if (remaining == 0L) context.getString(R.string.cycle_alert_exhausted)
                else context.getString(R.string.cycle_alert_remaining, DataSizeUtils.formatBytes(remaining))
            val body = context.getString(R.string.cycle_alert_body, DataSizeUtils.formatBytes(used),
                plan.allowanceGb, DateTimeUtils.formatDate(window.end))
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("target_route", Constants.CURRENT_CYCLE_ROUTE)
            }
            val tap = PendingIntent.getActivity(context, ALERT_ID, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val builder = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_yomzan)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(tap)
                .setVisibility(NotificationCompat.VISIBILITY_SECRET)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setTimeoutAfter(window.end - sendTime)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            if (preferences.claimCycleAlert(window, sendTime)) {
                try {
                    AppLockStore.publish(context) { hidden ->
                        if (hidden) {
                            val message = context.getString(R.string.lock_warning)
                            builder.setContentTitle(context.getString(R.string.cycle_alert_title))
                                .setContentText(message).setStyle(NotificationCompat.BigTextStyle().bigText(message))
                        }
                        service.notify(ALERT_ID, builder.build())
                    }
                } catch (_: SecurityException) {
                    // Android may revoke access between the permission check and delivery.
                }
            }
        }
    }
}
