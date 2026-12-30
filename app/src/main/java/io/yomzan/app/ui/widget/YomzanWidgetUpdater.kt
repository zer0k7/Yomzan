package io.yomzan.app.ui.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.hilt.work.HiltWorker
import androidx.work.*
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.yomzan.app.MainActivity
import io.yomzan.app.R
import io.yomzan.app.core.util.DataSizeUtils.formatBytes
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.core.util.PermissionHelper
import io.yomzan.app.data.local.preferences.UserPreferencesRepository
import io.yomzan.app.data.local.preferences.AppLockStore
import io.yomzan.app.domain.model.*
import io.yomzan.app.domain.repository.NetworkUsageRepository
import io.yomzan.app.domain.repository.UsageRepository
import io.yomzan.app.ui.navigation.Screen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

abstract class YomzanWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        YomzanWidgetUpdater.updateAll(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        YomzanWidgetUpdater.updateAll(context)
    }
}

object YomzanWidgetUpdater {
    private const val WORK = "yomzan.widget.refresh"
    private val providers = mapOf(
        YomzanDashboardWidgetProvider::class.java to Face.DASHBOARD,
        YomzanGoalWidgetProvider::class.java to Face.GOAL,
        YomzanZenWidgetProvider::class.java to Face.ZEN,
        YomzanTimelineWidgetProvider::class.java to Face.TIMELINE,
        YomzanCommandCenterWidgetProvider::class.java to Face.COMMAND,
        YomzanDataWidgetProvider::class.java to Face.DATA,
        YomzanHabitsWidgetProvider::class.java to Face.HABITS,
        YomzanPillWidgetProvider::class.java to Face.PILL
    )

    internal fun requestPin(context: Context, face: Face): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        val provider = providers.entries.single { it.value == face }.key
        return try {
            manager.isRequestPinAppWidgetSupported &&
                manager.requestPinAppWidget(ComponentName(context, provider), null, null)
        } catch (_: IllegalStateException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    internal fun installed(context: Context): Map<Int, Face> {
        val manager = AppWidgetManager.getInstance(context)
        return buildMap {
            providers.forEach { (provider, face) ->
                manager.getAppWidgetIds(ComponentName(context, provider)).forEach { put(it, face) }
            }
        }
    }

    internal fun lockedView(context: Context): RemoteViews {
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java)
            .setAction("io.yomzan.app.OPEN_LOCKED").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return RemoteViews(context.packageName, R.layout.widget_locked).apply {
            setOnClickPendingIntent(R.id.widget_root, open)
        }
    }

    internal fun redact(context: Context) {
        val ids = installed(context).keys.toIntArray()
        if (ids.isNotEmpty()) AppWidgetManager.getInstance(context).updateAppWidget(ids, lockedView(context))
    }

    fun updateAll(context: Context) {
        if (installed(context).isEmpty()) return
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<RefreshWidgetsWorker>().build()
        )
    }
}

@HiltWorker
class RefreshWidgetsWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted params: WorkerParameters,
    private val preferences: UserPreferencesRepository,
    private val usage: UsageRepository,
    private val network: NetworkUsageRepository
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val widgets = YomzanWidgetUpdater.installed(context)
        if (widgets.isEmpty()) return Result.success()
        val manager = AppWidgetManager.getInstance(context)
        var locked = false
        AppLockStore.publish(context) { hidden ->
            locked = hidden
            if (hidden) YomzanWidgetUpdater.redact(context)
        }
        if (locked) return Result.success()
        val settings = preferences.userSettingsFlow.first()
        val access = PermissionHelper.hasUsageStatsPermission(context)
        val start = DateTimeUtils.getStartOfDay()
        val daily = if (access && widgets.values.any { it != Face.DATA }) snapshot {
            usage.getTodaySummary()
        } else null
        val bytes = if (access && widgets.values.any { it.needsNetwork }) snapshot {
            network.getDataUsageRange(start, DateTimeUtils.getEndOfDay(start), DataFilter()).first()
        } else null
        for ((id, face) in widgets) {
            if (isStopped) break
            val options = manager.getAppWidgetOptions(id)
            val landscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val width = options.getInt(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH
                else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
            val height = options.getInt(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
                else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
            val drawing = AndroidWidgetSurface(context, settings, face, width, height)
            drawing.drawFace(face, settings, daily, bytes, access)
            fun open(screen: Screen): PendingIntent {
                val intent = Intent(context, MainActivity::class.java)
                    // Extras alone cannot distinguish the two halves of one widget.
                    .setAction("${context.packageName}.widget.${screen.route}")
                    .putExtra("target_route", screen.route)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                return PendingIntent.getActivity(context, id, intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            }
            val views = RemoteViews(context.packageName, face.layout).apply {
                setImageViewBitmap(R.id.widget_face, drawing.bitmap)
                val primary = open(if (access) face.destination else Screen.Settings)
                if (face == Face.DASHBOARD || face == Face.PILL) {
                    setViewVisibility(R.id.widget_targets, View.VISIBLE)
                    setOnClickPendingIntent(R.id.widget_time_target, primary)
                    if (access && daily != null && bytes != null) {
                        setViewVisibility(R.id.widget_data_target, View.VISIBLE)
                        setContentDescription(R.id.widget_time_target, context.getString(R.string.widget_time_action,
                            DateTimeUtils.formatDuration(daily.totalScreenTimeMillis)))
                        setContentDescription(R.id.widget_data_target, context.getString(R.string.widget_data_action,
                            formatBytes(bytes.grandTotalBytes), formatBytes(bytes.totalMobileBytes), formatBytes(bytes.totalWifiBytes)))
                        setOnClickPendingIntent(R.id.widget_data_target, open(Screen.DataUsage))
                    } else {
                        setViewVisibility(R.id.widget_data_target, View.GONE)
                        setContentDescription(R.id.widget_time_target, drawing.description.toString())
                    }
                } else {
                    setContentDescription(R.id.widget_face, drawing.description.toString())
                    setOnClickPendingIntent(R.id.widget_face, primary)
                }
                setViewVisibility(R.id.widget_placeholder, View.GONE)
                setInt(R.id.widget_root, "setBackgroundResource", drawing.background)
            }
            AppLockStore.publish(context) { hidden ->
                manager.updateAppWidget(id, if (hidden) YomzanWidgetUpdater.lockedView(context) else views)
            }
        }
        return Result.success()
    }

    private suspend fun <T> snapshot(read: suspend () -> T): T? = try {
        read()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // Keep the other widgets functional and give this one a tap-to-retry state.
        null
    }
}
