package io.yomzan.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.yomzan.app.data.repository.ExperimentBook
import io.yomzan.app.data.repository.ExperimentRepository
import io.yomzan.app.domain.model.ExperimentGoal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

internal data class ExperimentState(
    val book: ExperimentBook? = null, val busy: Boolean = false, val failed: Boolean = false
)

@HiltViewModel
class ExperimentViewModel @Inject constructor(private val repository: ExperimentRepository) : ViewModel() {
    private val current = MutableStateFlow(ExperimentState())
    internal val state = current.asStateFlow()

    internal fun open(date: LocalDate? = null) = update(date) {}
    internal fun start(goal: ExperimentGoal, date: LocalDate) = update(null) { repository.start(goal, date) }
    internal fun delete(date: LocalDate) = update(null) { repository.delete(date) }

    private fun update(selected: LocalDate?, action: suspend () -> Unit) {
        if (current.value.busy) return
        current.value = ExperimentState(busy = true)
        viewModelScope.launch {
            current.value = try {
                action()
                ExperimentState(repository.read(selected))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ExperimentState(failed = true)
            }
        }
    }
}
