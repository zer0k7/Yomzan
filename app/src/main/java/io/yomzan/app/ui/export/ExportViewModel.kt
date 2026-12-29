package io.yomzan.app.ui.export

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.yomzan.app.R
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.data.export.EmptyHistory
import io.yomzan.app.data.export.ExportRequest
import io.yomzan.app.data.export.ReportStore
import io.yomzan.app.data.local.dao.NetworkUsageDao
import io.yomzan.app.domain.model.ExportFormat
import io.yomzan.app.domain.model.ReportSnapshot
import io.yomzan.app.domain.model.ReportWindow
import io.yomzan.app.domain.repository.NetworkUsageRepository
import io.yomzan.app.domain.repository.UsageRepository
import io.yomzan.app.domain.usecase.GetReportUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ExportState(
    val report: ReportSnapshot? = null,
    val busy: Boolean = false,
    val message: Int? = null,
    val share: Pair<Uri, String>? = null
)

@HiltViewModel
class ExportViewModel @Inject constructor(
    private val store: ReportStore,
    private val reports: GetReportUseCase,
    private val usage: UsageRepository,
    private val network: NetworkUsageRepository,
    private val networkDao: NetworkUsageDao
) : ViewModel() {
    private val mutable = MutableStateFlow(ExportState())
    val state = mutable.asStateFlow()
    private var pending: ExportRequest? = null

    fun open(report: ReportSnapshot) {
        if (!mutable.value.busy) mutable.value = ExportState(report)
    }

    fun dismiss() {
        if (!mutable.value.busy) mutable.value = ExportState()
    }

    fun history() = runExport {
        val oldest = listOfNotNull(usage.getEarliestRecordedDate(), networkDao.getEarliestRecordedDate()).minOrNull()
        if (oldest == null) ExportState(message = R.string.export_empty)
        else ExportState(ReportSnapshot.History(ReportWindow.dates(oldest, DateTimeUtils.getStartOfDay())))
    }

    fun requestDocument(request: ExportRequest) {
        pending = request
        mutable.value = ExportState(busy = true)
    }

    fun documentSelected(uri: Uri?) {
        val request = pending
        pending = null
        mutable.value = ExportState()
        if (uri != null && request != null) export(request, false, uri)
        else if (uri != null) failed()
    }

    fun failed() {
        pending = null
        mutable.value = ExportState(message = R.string.export_failed)
    }

    fun export(request: ExportRequest, share: Boolean, document: Uri? = null) = runExport {
        val uri = store.write(request, share, document)
        when {
            share -> ExportState(share = uri to request.mime)
            document != null -> ExportState(message = R.string.export_success_saved)
            request.format == ExportFormat.IMAGE -> ExportState(message = R.string.export_saved_image)
            else -> ExportState(message = R.string.export_saved_file)
        }
    }

    fun selectRange(current: ReportSnapshot, window: ReportWindow) = runExport {
        if (window == current.window) return@runExport ExportState(current)
        val report = when (current) {
            is ReportSnapshot.ScreenTime -> {
                val summary = reports.getRangeReport(window.start, window.end - 1, current.filter).first()
                ReportSnapshot.ScreenTime(window, summary.apps, current.filter)
            }
            is ReportSnapshot.Network -> {
                val filter = current.filter.copy(selectedHour = null)
                val summary = network.getDataUsageRange(window.start, window.end, filter).first()
                ReportSnapshot.Network(window, summary, filter)
            }
            is ReportSnapshot.History -> ReportSnapshot.History(window)
        }
        ExportState(report)
    }

    private fun runExport(block: suspend () -> ExportState) {
        if (mutable.value.busy) return
        mutable.value = ExportState(busy = true)
        viewModelScope.launch {
            try {
                mutable.value = block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: EmptyHistory) {
                mutable.value = ExportState(message = R.string.export_empty)
            } catch (_: Exception) {
                failed()
            }
        }
    }
}
