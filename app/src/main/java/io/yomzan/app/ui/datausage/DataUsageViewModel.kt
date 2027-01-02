package io.yomzan.app.ui.datausage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.data.local.preferences.UserPreferencesRepository
import io.yomzan.app.data.repository.DataSpikeRepository
import io.yomzan.app.data.repository.IntelligenceRepository
import io.yomzan.app.data.repository.SilentDrainRepository
import io.yomzan.app.domain.model.*
import io.yomzan.app.domain.repository.UsageRepository
import io.yomzan.app.domain.usecase.GetDataUsageUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val SPIKE_SETTLE_MS = 350L
private const val STOP_TIMEOUT = 5_000L
private data class Request(val period: DataPeriod, val window: ReportWindow, val generation: Int)
internal data class NetworkResult(val reading: NetworkReading? = null, val failed: Boolean = false)
internal enum class PreferenceSave { IDLE, BUSY, FAILED }

@HiltViewModel
class DataUsageViewModel @Inject constructor(
    private val usage: GetDataUsageUseCase,
    preferences: UserPreferencesRepository,
    private val apps: UsageRepository,
    private val drainRepository: SilentDrainRepository,
    private val spikeRepository: DataSpikeRepository,
    private val intelligence: IntelligenceRepository
) : ViewModel() {
    private val selected = MutableStateFlow(NetworkSelection())
    val selection = selected.asStateFlow()
    private val generation = MutableStateFlow(0)
    private val permission = MutableStateFlow<Boolean?>(null)
    val granted = permission.asStateFlow()
    val settings = preferences.userSettingsFlow.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val loading = MutableStateFlow(false)
    val refreshing = loading.asStateFlow()
    private val save = MutableStateFlow(PreferenceSave.IDLE)
    internal val saving = save.asStateFlow()

    private val drainRetry = MutableStateFlow(0)
    // Only the open report subscribes. Closing it cancels work and drops per-app results.
    internal val drain = combine(permission, selected.map { it.today }.distinctUntilChanged(), drainRetry) {
            access, today, _ -> today.takeIf { access == true }
        }.flatMapLatest { today ->
            flow<DrainState> {
                emit(DrainState.Loading)
                if (today != null) emit(DrainState.Ready(drainRepository.scan(today)))
            }.catch { emit(DrainState.Failed) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), DrainState.Loading)

    fun refreshDrain() { drainRetry.value++ }

    // Cancel immediately when navigating. Wait for the date to settle before querying Android.
    internal val spikes = combine(permission, selected.map { it.spikeDay }.distinctUntilChanged(), generation) {
            access, day, _ -> day.takeIf { access == true }
        }.flatMapLatest { day ->
            flow {
                emit(SpikeState(day))
                if (day != null) {
                    delay(SPIKE_SETTLE_MS)
                    emit(SpikeState(day, spikeRepository.scan(day)))
                }
            }.catch { emit(SpikeState(day, failed = true)) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), SpikeState())

    // Keep the day graph while inspecting an hour. Search, sorting and transport never query Android.
    private val readings = combine(selected, settings.filterNotNull(), generation) { state, prefs, refresh ->
        Request(state.period, state.window(prefs.billingPlan), refresh)
    }.distinctUntilChanged().flatMapLatest { request ->
        usage(request.period, request.window, DataFilter())
            .onStart { loading.value = true }
            .onCompletion { loading.value = false }
            .flatMapLatest { full ->
                val asOf = System.currentTimeMillis()
                selected.map { it.filter.selectedHour.takeIf { request.period == DataPeriod.DAY } }
                    .distinctUntilChanged().flatMapLatest { hour ->
                        val rows = if (hour == null) flowOf(full)
                            else usage(DataPeriod.DAY, request.window, DataFilter(selectedHour = hour))
                        rows.map { scoped ->
                            NetworkResult(NetworkReading(request.window, request.period, full, hour, scoped, asOf))
                        }.catch { emit(NetworkResult(failed = true)) }
                    }
            }.catch { emit(NetworkResult(failed = true)) }
    }

    internal val result = combine(readings, apps.getAllAppOverrides()) { state, overrides ->
        val reading = state.reading ?: return@combine state
        val preferred = overrides.filter { it.isWifiPreferred }.mapTo(hashSetOf()) { it.packageName }
        val scoped = reading.scoped
        val updated = scoped.copy(appUsageList = scoped.appUsageList.map { app ->
            if (app.isWifiPreferred == (app.packageName in preferred)) app
            else app.copy(isWifiPreferred = app.packageName in preferred)
        })
        state.copy(reading = reading.copy(scoped = updated))
    }.catch { emit(NetworkResult(failed = true)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), NetworkResult())

    internal val cycleForecast = combine(result, permission, settings) { current, access, prefs ->
        val plan = prefs?.billingPlan
        val reading = current.reading
        if (plan == null || access != true || current.failed || reading == null ||
            reading.period != DataPeriod.BILLING_CYCLE || reading.full.incomplete ||
            reading.window != plan.windowAt(reading.asOf) || reading.asOf < plan.startMillis) null
        else plan to reading
    }.distinctUntilChanged().flatMapLatest { request ->
        if (request == null) flowOf(null)
        else intelligence.observeCycle(request.first, request.second).catch { emit(null) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), null)

    fun onResume(hasAccess: Boolean) {
        val previous = permission.value
        permission.value = hasAccess
        val old = selected.value
        val updated = old.atMidnight(DateTimeUtils.getStartOfDay())
        selected.value = updated
        if (previous != null && old == updated) refresh()
    }

    fun select(value: NetworkSelection) {
        selected.value = value
    }

    fun refresh() { generation.value++ }

    fun clearSaveError() {
        if (save.value == PreferenceSave.FAILED) save.value = PreferenceSave.IDLE
    }

    fun preferWifi(pkg: String, enabled: Boolean) {
        if (save.value == PreferenceSave.BUSY) return
        save.value = PreferenceSave.BUSY
        viewModelScope.launch {
            try {
                val current = apps.getAppOverride(pkg).first() ?: CustomAppOverride(pkg)
                apps.saveAppOverride(current.copy(isWifiPreferred = enabled))
                save.value = PreferenceSave.IDLE
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                save.value = PreferenceSave.FAILED
            }
        }
    }
}
