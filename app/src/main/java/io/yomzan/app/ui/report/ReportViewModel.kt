package io.yomzan.app.ui.report

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.data.repository.WeeklyReviewRepository
import io.yomzan.app.domain.model.*
import io.yomzan.app.domain.usecase.GetAppDetailUseCase
import io.yomzan.app.domain.usecase.GetReportUseCase
import io.yomzan.app.domain.usecase.SaveAppOverrideUseCase
import io.yomzan.app.domain.usecase.SyncUsageDataUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

private const val STOP_TIMEOUT = 5_000L

internal data class ReportResult(val analysis: ReportAnalysis? = null, val failed: Boolean = false)

@HiltViewModel
class ReportViewModel @Inject constructor(
    private val weekly: WeeklyReviewRepository,
    private val reports: GetReportUseCase,
    private val syncUsageDataUseCase: SyncUsageDataUseCase,
    private val getAppDetailUseCase: GetAppDetailUseCase,
    private val saveAppOverrideUseCase: SaveAppOverrideUseCase
) : ViewModel() {
    private val current = MutableStateFlow(ReportSelection())
    val selection = current.asStateFlow()
    private val reviewEnd = MutableStateFlow<java.time.LocalDate?>(null)
    private val reviewRetry = MutableStateFlow(0)
    internal val review = combine(current.map { it.today }.distinctUntilChanged(), reviewEnd, reviewRetry) {
            today, end, _ -> ReviewWeek(minOf(today, end ?: today))
        }.flatMapLatest { week ->
            weekly.observe(week).map { ReviewState(week, it) }
                .onStart { emit(ReviewState(week)) }
                .catch { emit(ReviewState(week, failed = true)) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), null)

    internal fun reviewWeek(week: ReviewWeek?) {
        reviewEnd.value = week?.end?.takeIf { it < current.value.today }
    }

    internal fun retryReview() { reviewRetry.value++ }

    private val criteria = MutableStateFlow(ReportFilter())
    val filter = criteria.asStateFlow()
    private val ranking = MutableStateFlow(ReportMetric.TIME)
    val metric = ranking.asStateFlow()
    private val retry = MutableStateFlow(0)
    private val selectedPackage = MutableStateFlow<String?>(null)
    private val syncError = MutableStateFlow(false)
    val syncFailed = syncError.asStateFlow()
    private var sync: Job? = null

    // Changing the search, category or metric never restarts the storage query.
    internal val result = combine(current, retry) { selected, _ -> selected }
        .flatMapLatest { selected ->
            combine(reports.history(selected), criteria, ranking) { history, filter, metric ->
                withContext(Dispatchers.Default) { ReportResult(history.analyze(filter, metric)) }
            }.catch { emit(ReportResult(failed = true)) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), ReportResult())

    val dayFacts = current.flatMapLatest { selected ->
        if (selected.days == 1L) reports.getDailyReport(selected.window.start)
            .map<DailyUsageSummary, DailyUsageSummary?> { it }.catch { emit(null) }
        else flowOf(null)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    val selectedAppDetail = selectedPackage.flatMapLatest { pkg ->
        val selection = current.value
        val snapshot = result.value.analysis?.snapshot
        when {
            pkg == null || snapshot?.window != selection.window -> flowOf(null)
            selection.days == 1L -> getAppDetailUseCase(pkg, selection.window.start)
                .map<AppDetailInfo, AppDetailInfo?> { it }.catch { emit(snapshot.detailFor(pkg)) }
            else -> flowOf(snapshot.detailFor(pkg))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    fun onResume(granted: Boolean) {
        val today = DateTimeUtils.nowInIst().toLocalDate()
        if (today != current.value.today) select(current.value.copy(today = today))
        if (!granted) {
            sync?.cancel()
            syncError.value = false
        } else if (sync?.isActive != true) {
            sync = viewModelScope.launch {
                syncError.value = false
                try {
                    syncUsageDataUseCase.syncToday()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    syncError.value = true
                }
            }
        }
    }

    fun refresh(granted: Boolean) {
        if (result.value.failed) retry.value++
        onResume(granted)
    }

    fun select(value: ReportSelection) {
        selectedPackage.value = null
        current.value = value
    }

    fun setFilter(value: ReportFilter) { criteria.value = value }
    fun setMetric(value: ReportMetric) { ranking.value = value }
    fun selectApp(packageName: String?) { selectedPackage.value = packageName }
    suspend fun saveAppOverride(edits: AppEdits) = saveAppOverrideUseCase(edits)
}
