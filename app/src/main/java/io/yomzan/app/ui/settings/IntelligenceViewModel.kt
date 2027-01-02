package io.yomzan.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.yomzan.app.data.repository.IntelligenceReport
import io.yomzan.app.data.repository.IntelligenceRepository
import io.yomzan.app.data.repository.LearningAction
import io.yomzan.app.domain.model.RabbitHoleReport
import io.yomzan.app.domain.model.SimulationHistory
import io.yomzan.app.domain.model.rabbitHoles
import io.yomzan.app.domain.repository.UsageRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

internal data class LearningState(
    val report: IntelligenceReport? = null,
    val busy: Boolean = false,
    val failed: Boolean = false,
    val sessions: RabbitHoleReport? = null,
    val reading: Boolean = false,
    val unavailable: Boolean = false
)

internal data class SimulationState(val history: SimulationHistory? = null, val failed: Boolean = false)

@HiltViewModel
class IntelligenceViewModel @Inject constructor(
    private val repository: IntelligenceRepository,
    private val usage: UsageRepository
) : ViewModel() {
    private var analysis: Job? = null
    private val current = MutableStateFlow(LearningState())
    internal val state = current.asStateFlow()
    internal val latestExperiment = repository.latestExperiment()
        .catch { emit(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), null)
    internal val simulation = flow {
        emit(SimulationState(history = repository.simulation()))
    }.catch { emit(SimulationState(failed = true)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), SimulationState())

    internal fun load(action: LearningAction = LearningAction.REFRESH) {
        if (current.value.busy) return
        analysis?.cancel()
        current.value = LearningState(busy = true)
        viewModelScope.launch {
            current.value = try {
                LearningState(report = repository.report(action))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                LearningState(failed = true)
            }
        }
    }

    internal fun inspectSessions() {
        if (current.value.report?.enabled != true || current.value.reading) return
        current.update { it.copy(reading = true, unavailable = false) }
        analysis = viewModelScope.launch {
            try {
                val days = usage.recentSessionDays()
                val result = withContext(Dispatchers.Default) { rabbitHoles(days) }
                current.update { it.copy(sessions = result, reading = false) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current.update { it.copy(reading = false, unavailable = true) }
            }
        }
    }

    internal fun forgetView() {
        analysis?.cancel()
        if (!current.value.busy) current.value = LearningState()
    }
}
