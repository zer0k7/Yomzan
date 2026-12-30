package io.yomzan.app.data.repository

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.datastore.preferences.core.*
import dagger.hilt.android.qualifiers.ApplicationContext
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.core.util.PermissionHelper
import io.yomzan.app.data.local.YomzanDatabase
import io.yomzan.app.data.local.preferences.dataStore
import io.yomzan.app.domain.model.*
import io.yomzan.app.domain.repository.NetworkUsageRepository
import io.yomzan.app.domain.repository.UsageRepository
import io.yomzan.app.worker.UsageSchedule
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TrackingHealthRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: YomzanDatabase,
    private val usage: UsageRepository,
    private val network: NetworkUsageRepository
) {
    private val lock = Mutex()

    private companion object {
        val success = longPreferencesKey("sync_last_success")
        val backgroundSuccess = longPreferencesKey("sync_last_background")
        val attempt = longPreferencesKey("sync_attempt")
        val screenOk = booleanPreferencesKey("sync_screen_ok")
        val networkOk = booleanPreferencesKey("sync_network_ok")
        const val MINUTE = 60_000L
    }

    private fun history(prefs: Preferences) = SyncHistory(
        prefs[success], prefs[backgroundSuccess], prefs[attempt], prefs[screenOk] == true, prefs[networkOk] == true
    )

    private fun hasAccess() = PermissionHelper.hasUsageStatsPermission(context)

    private fun days(today: Long): Flow<List<HealthDay>> {
        val dates = healthDates(today)
        return combine(
            database.usageDao().getSummariesInRange(dates.first(), today),
            database.networkUsageDao().getDailySummariesForRange(dates.first(), today)
        ) { screens, networks ->
            val screen = screens.associateBy { it.dateStartEpochMillis }
            val data = networks.associateBy { it.dateStartEpochMillis }
            dates.map { day ->
                HealthDay(day, screen[day]?.let {
                    HealthRecord(it.totalScreenTimeMillis,
                        if (it.hasFullEventWindow) RecordStatus.SAVED else RecordStatus.LIMITED)
                }, data[day]?.let {
                    HealthRecord(it.grandTotalBytes,
                        if (it.lastUpdatedEpochMillis >= DateTimeUtils.getEndOfDay(day)) RecordStatus.SAVED else RecordStatus.LIMITED)
                })
            }
        }
    }

    internal fun observe(): Flow<TrackingHealth> {
        val clock = flow {
            while (currentCoroutineContext().isActive) {
                val now = System.currentTimeMillis()
                emit(now)
                delay(MINUTE - now % MINUTE)
            }
        }
        val calendar = clock.map { DateTimeUtils.getStartOfDay(it) }.distinctUntilChanged().flatMapLatest(::days)
        return combine(clock, calendar, UsageSchedule.observe(context),
            context.dataStore.data.map(::history).distinctUntilChanged()) { _, coverage, schedule, log ->
            val restricted = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                context.getSystemService(ActivityManager::class.java)?.isBackgroundRestricted == true
            TrackingHealth(System.currentTimeMillis(), hasAccess(), restricted, schedule, log, coverage)
        }.flowOn(Dispatchers.IO)
    }

    /** The worker revisits yesterday. A manual run also checks gaps in the preceding week. */
    internal suspend fun sync(background: Boolean): SyncHistory = withContext(Dispatchers.IO) {
        lock.withLock {
            check(hasAccess())
            val today = DateTimeUtils.getStartOfDay()
            val yesterday = DateTimeUtils.getStartOfDay(today - 1)
            val retryDays = if (background) listOf(HealthDay(yesterday, null, null)) else days(today).first()
            var error: Exception? = null
            suspend fun read(query: suspend () -> Boolean): Boolean {
                ensureActive()
                return try {
                    query()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    error = failure
                    false
                }
            }
            for (day in retryDays.asReversed()) {
                if (!hasAccess()) break
                if (day.start == yesterday || day.needsScreen) read { usage.syncUsageForDate(day.start) }
                if (day.start == yesterday || day.needsNetwork) read { network.syncDataUsage(day.start) }
            }
            val screen = hasAccess() && read { usage.syncUsageForDate(today) }
            val mobileAndWifi = hasAccess() && read { network.syncDataUsage(today) }
            val now = System.currentTimeMillis()
            val current = hasAccess() && today == DateTimeUtils.getStartOfDay(now)
            val updated = context.dataStore.edit { prefs ->
                val next = history(prefs).after(now, current && screen, current && mobileAndWifi, background)
                prefs[attempt] = now
                prefs[screenOk] = next.screenRead
                prefs[networkOk] = next.networkRead
                if (next.lastSuccess != null) prefs[success] = next.lastSuccess else prefs.remove(success)
                if (next.lastBackground != null) prefs[backgroundSuccess] = next.lastBackground else prefs.remove(backgroundSuccess)
            }
            error?.let { throw it }
            history(updated)
        }
    }
}
