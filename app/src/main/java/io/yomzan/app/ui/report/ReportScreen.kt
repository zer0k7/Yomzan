package io.yomzan.app.ui.report

import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.MaterialTheme
import io.yomzan.app.domain.model.ReportFilter
import io.yomzan.app.domain.model.ReportMetric
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.core.util.PermissionHelper
import io.yomzan.app.ui.components.AppComparisonCard
import io.yomzan.app.ui.components.AppDetailBottomSheet
import io.yomzan.app.ui.components.AppIconView
import io.yomzan.app.ui.components.YomzanDateRangePickerDialog
import io.yomzan.app.ui.export.ExportPanel
import io.yomzan.app.ui.export.ExportViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun ReportScreen(
    hasBottomBar: Boolean,
    viewModel: ReportViewModel = hiltViewModel(),
    exports: ExportViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var granted by remember { mutableStateOf(PermissionHelper.hasUsageStatsPermission(context)) }
    LaunchedEffect(lifecycle, viewModel) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                granted = PermissionHelper.hasUsageStatsPermission(context)
                viewModel.onResume(granted)
                val now = System.currentTimeMillis()
                delay(DateTimeUtils.getEndOfDay(now) - now)
            }
        }
    }
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val metric by viewModel.metric.collectAsStateWithLifecycle()
    val result by viewModel.result.collectAsStateWithLifecycle()
    val syncFailed by viewModel.syncFailed.collectAsStateWithLifecycle()
    val day by viewModel.dayFacts.collectAsStateWithLifecycle()
    val detail by viewModel.selectedAppDetail.collectAsStateWithLifecycle()
    var reviewing by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }

    ReportContent(
        selection = selection, filter = filter, metric = metric,
        analysis = result.analysis, day = day, hasBottomBar = hasBottomBar,
        granted = granted, failed = result.failed, syncFailed = syncFailed,
        onSelect = viewModel::select, onFilter = viewModel::setFilter, onMetric = viewModel::setMetric,
        onPick = { picking = true }, onApp = viewModel::selectApp, onExport = exports::open,
        onGrant = { PermissionHelper.openUsageStatsSettings(context) },
        onRetry = { viewModel.refresh(granted) },
        appIcon = { AppIconView(it.packageName, it.appLabel, it.isRemoved) },
        comparison = { AppComparisonCard(it) },
        onReview = { viewModel.reviewWeek(null); reviewing = true }
    )
    if (reviewing) {
        val state by viewModel.review.collectAsStateWithLifecycle()
        ModalBottomSheet(
            onDismissRequest = { reviewing = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            WeeklyContent(state, selection.today, viewModel::reviewWeek, viewModel::retryReview,
                close = { reviewing = false },
                export = { reviewing = false; exports.open(it) },
                openDay = { date ->
                    val start = date.atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()
                    viewModel.setFilter(ReportFilter())
                    viewModel.setMetric(ReportMetric.TIME)
                    viewModel.select(selection.dates(start, start))
                    reviewing = false
                })
        }
    }
    if (picking) {
        YomzanDateRangePickerDialog(
            initialStartEpochMillis = selection.window.start,
            initialEndEpochMillis = selection.window.end - 1,
            onDismissRequest = { picking = false },
            onDateRangeSelected = { first, last ->
                viewModel.select(selection.dates(first, last))
                picking = false
            }
        )
    }
    detail?.let {
        AppDetailBottomSheet(
            appDetail = it,
            periodLabel = selection.window.label,
            onDismissRequest = { viewModel.selectApp(null) },
            onSaveOverride = { override -> viewModel.saveAppOverride(override) }
        )
    }
    ExportPanel(exports)
}
