package io.yomzan.app.ui.timeline

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.data.local.preferences.UserPreferencesRepository
import io.yomzan.app.domain.model.AppEdits
import io.yomzan.app.domain.model.AppDetailInfo
import io.yomzan.app.domain.model.TimelineData
import io.yomzan.app.domain.model.TimelinePeriod
import io.yomzan.app.domain.model.TimelineSelection
import io.yomzan.app.domain.model.detailFor
import io.yomzan.app.domain.model.snapshot
import io.yomzan.app.domain.usecase.GetAppDetailUseCase
import io.yomzan.app.domain.usecase.GetTimelineUsageUseCase
import io.yomzan.app.domain.usecase.SaveAppOverrideUseCase
import io.yomzan.app.domain.usecase.SyncUsageDataUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

private const val RECENT_DAYS = 7
private const val STOP_TIMEOUT = 5_000L

internal data class TimelineResult(val data: TimelineData? = null, val failed: Boolean = false)

@HiltViewModel
class TimelineViewModel @Inject constructor(
    private val getTimelineUsageUseCase: GetTimelineUsageUseCase,
    private val syncUsageDataUseCase: SyncUsageDataUseCase,
    private val getAppDetailUseCase: GetAppDetailUseCase,
    private val saveAppOverrideUseCase: SaveAppOverrideUseCase,
    userPreferencesRepository: UserPreferencesRepository
) : ViewModel() {
    private val current = MutableStateFlow(TimelineSelection())
    val selection = current.asStateFlow()
    private val refreshing = MutableStateFlow(false)
    val isRefreshing = refreshing.asStateFlow()
    private val syncError = MutableStateFlow(false)
    val syncFailed = syncError.asStateFlow()
    private val retry = MutableStateFlow(0)
    private val selectedPackage = MutableStateFlow<String?>(null)
    private var sync: Job? = null
    private var importedThrough: LocalDate? = null
    private var access: Boolean? = null

    val dailyGoalMinutes = userPreferencesRepository.userSettingsFlow.map { it.dailyGoalMinutes }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), 0)

    // Changing an hour only filters the already loaded day.
    internal val result = combine(current, retry) { selected, attempt ->
        Triple(selected.period, selected.window, attempt)
    }.distinctUntilChanged().flatMapLatest { (period, window) ->
        getTimelineUsageUseCase(period, window.start)
            .map { TimelineResult(it) }
            .catch { emit(TimelineResult(failed = true)) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), TimelineResult())

    val selectedAppDetail = selectedPackage.flatMapLatest { pkg ->
        val selected = current.value
        when {
            pkg == null -> flowOf(null)
            selected.period == TimelinePeriod.DAY && selected.hour == null ->
                getAppDetailUseCase(pkg, selected.reference)
                    .map<AppDetailInfo, AppDetailInfo?> { it }
                    .catch { emit(result.value.data?.takeIf(selected::matches)?.snapshot(null)?.detailFor(pkg)) }
            else -> flowOf(result.value.data?.takeIf(selected::matches)?.snapshot(selected.hour)?.detailFor(pkg))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    fun select(value: TimelineSelection) {
        selectedPackage.value = null
        current.value = value
    }

    fun selectApp(packageName: String?) {
        selectedPackage.value = packageName
    }

    suspend fun saveAppOverride(edits: AppEdits) {
        saveAppOverrideUseCase(edits)
    }

    fun onResume(granted: Boolean) {
        val today = DateTimeUtils.nowInIst().toLocalDate()
        if (current.value.today != today) select(current.value.atDay(today))
        // Permission changes affect event availability even if no stored row changes.
        if (access != null && access != granted) retry.value++
        access = granted
        if (!granted) {
            sync?.cancel()
            importedThrough = null
            syncError.value = false
            return
        }
        if (sync?.isActive == true) return
        startSync {
            if (importedThrough != today) {
                syncUsageDataUseCase.syncRecentDays(RECENT_DAYS)
                importedThrough = today
            } else {
                syncUsageDataUseCase.syncToday()
            }
        }
    }

    fun refresh(granted: Boolean) {
        if (result.value.failed) retry.value++
        if (!granted || sync?.isActive == true) return
        val window = current.value.window
        val today = current.value.today
        startSync {
            // Read long-term history from Room. Limit Android event queries to the
            // most recent week in the requested window, including a historical day.
            val last = minOf(window.lastDate, today)
            val first = maxOf(window.firstDate, last.minusDays(RECENT_DAYS - 1L))
            syncUsageDataUseCase.syncRange(
                first.atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli(),
                last.plusDays(1).atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()
            )
        }
    }

    private fun startSync(block: suspend () -> Unit) {
        sync = viewModelScope.launch {
            refreshing.value = true
            syncError.value = false
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                syncError.value = true
            } finally {
                refreshing.value = false
            }
        }
    }
}
