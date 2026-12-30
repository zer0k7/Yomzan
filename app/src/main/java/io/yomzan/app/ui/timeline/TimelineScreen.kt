package io.yomzan.app.ui.timeline

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.yomzan.app.R
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.yomzan.app.domain.model.TimelinePeriod
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.core.util.PermissionHelper
import io.yomzan.app.ui.components.AppDetailBottomSheet
import io.yomzan.app.ui.components.AppIconView
import io.yomzan.app.ui.components.YomzanDatePickerDialog
import io.yomzan.app.ui.export.ExportPanel
import io.yomzan.app.ui.export.ExportViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun TimelineScreen(
    hasBottomBar: Boolean,
    viewModel: TimelineViewModel = hiltViewModel(),
    exports: ExportViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var granted by rememberSaveable { mutableStateOf(PermissionHelper.hasUsageStatsPermission(context)) }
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
    val result by viewModel.result.collectAsStateWithLifecycle()
    val refreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val syncFailed by viewModel.syncFailed.collectAsStateWithLifecycle()
    val goal by viewModel.dailyGoalMinutes.collectAsStateWithLifecycle()
    val detail by viewModel.selectedAppDetail.collectAsStateWithLifecycle()
    var showJourney by rememberSaveable(selection.window.start, selection.hour) { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }

    TimelineContent(
        selection = selection,
        data = result.data,
        dailyGoalMinutes = goal,
        hasBottomBar = hasBottomBar,
        granted = granted,
        refreshing = refreshing,
        loadFailed = result.failed,
        syncFailed = syncFailed,
        onSelect = viewModel::select,
        onPickDate = { picking = true },
        onGrant = { PermissionHelper.openUsageStatsSettings(context) },
        onRefresh = { viewModel.refresh(granted) },
        onExport = exports::open,
        onApp = viewModel::selectApp,
        onJourney = { showJourney = true },
        appIcon = { AppIconView(it.packageName, it.appLabel, it.isRemoved) }
    )

    if (showJourney && granted && selection.period == TimelinePeriod.DAY) {
        result.data?.takeIf(selection::matches)?.let { day ->
            JourneySheet(day, selection.hour, close = { showJourney = false }) { pkg ->
                showJourney = false
                viewModel.selectApp(pkg)
            }
        }
    }
    if (picking) {
        YomzanDatePickerDialog(
            initialDateEpochMillis = selection.reference,
            onDismissRequest = { picking = false },
            onDateSelected = {
                viewModel.select(selection.select(DateTimeUtils.toZonedDateTime(it).toLocalDate()))
                picking = false
            }
        )
    }
    detail?.let {
        AppDetailBottomSheet(
            appDetail = it,
            periodLabel = selection.hour?.let { hour ->
                stringResource(R.string.timeline_detail_hour, selection.window.label, stringResource(R.string.export_hour, hour))
            } ?: selection.window.label,
            showLaunches = selection.hour == null,
            onDismissRequest = { viewModel.selectApp(null) },
            onSaveOverride = { override -> viewModel.saveAppOverride(override) }
        )
    }
    ExportPanel(exports)
}
