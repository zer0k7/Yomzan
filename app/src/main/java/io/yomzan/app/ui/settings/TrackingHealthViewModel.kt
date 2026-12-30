package io.yomzan.app.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.yomzan.app.data.repository.TrackingHealthRepository
import io.yomzan.app.domain.model.SyncSchedule
import io.yomzan.app.ui.widget.YomzanWidgetUpdater
import io.yomzan.app.worker.UsageSchedule
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import javax.inject.Inject

@HiltViewModel
class TrackingHealthViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: TrackingHealthRepository
) : ViewModel() {
    private val reload = MutableStateFlow(0)
    private val action = MutableStateFlow(HealthAction.IDLE)
    private val readings = reload.flatMapLatest {
        repository.observe().map { HealthState(report = it) }.catch { emit(HealthState(unavailable = true)) }
    }
    internal val state = combine(readings, action) { result, current -> result.copy(action = current) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), HealthState())

    internal fun refresh() {
        if (action.value != HealthAction.SYNCING) action.value = HealthAction.IDLE
        reload.value++
    }

    internal fun settingsFailed() { action.value = HealthAction.NO_SETTINGS }

    internal fun sync() {
        if (action.value == HealthAction.SYNCING) return
        val report = state.value.report ?: return
        if (!report.access) return
        action.value = HealthAction.SYNCING
        viewModelScope.launch {
            action.value = try {
                val result = repository.sync(background = false)
                if (report.schedule == SyncSchedule.MISSING || report.schedule == SyncSchedule.UNKNOWN) {
                    withContext(Dispatchers.IO) { UsageSchedule.ensure(context).result.get() }
                }
                runCatching { YomzanWidgetUpdater.updateAll(context) }
                if (result.failed) HealthAction.INCOMPLETE else HealthAction.SYNCED
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                HealthAction.FAILED
            }
            reload.value++
        }
    }
}
