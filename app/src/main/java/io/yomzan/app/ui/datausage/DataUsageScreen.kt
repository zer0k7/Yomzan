package io.yomzan.app.ui.datausage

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
import io.yomzan.app.domain.model.DataPeriod
import io.yomzan.app.domain.model.spikeDay
import io.yomzan.app.ui.components.AppIconView
import io.yomzan.app.ui.components.BillingPlanEditor
import io.yomzan.app.ui.components.DataAppDetailBottomSheet
import io.yomzan.app.ui.components.YomzanDatePickerDialog
import io.yomzan.app.ui.export.ExportPanel
import io.yomzan.app.ui.export.ExportViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun DataUsageScreen(
    hasBottomBar: Boolean,
    viewModel: DataUsageViewModel = hiltViewModel(),
    exports: ExportViewModel = hiltViewModel(),
    openCycle: Boolean = false,
    onCycleOpened: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val result by viewModel.result.collectAsStateWithLifecycle()
    val cycleForecast by viewModel.cycleForecast.collectAsStateWithLifecycle()
    val granted by viewModel.granted.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val saving by viewModel.saving.collectAsStateWithLifecycle()
    val spikes by viewModel.spikes.collectAsStateWithLifecycle()
    val day = selection.spikeDay.takeIf { granted == true }
    val activeSpikes = spikes.takeIf { it.day == day } ?: SpikeState(day)
    var showSpikes by rememberSaveable(day) { mutableStateOf(false) }
    var showDrain by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    var cycleRequest by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(lifecycle, viewModel) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                viewModel.onResume(PermissionHelper.hasUsageStatsPermission(context))
                val now = System.currentTimeMillis()
                delay(DateTimeUtils.getEndOfDay(now) - now)
            }
        }
    }
    LaunchedEffect(openCycle) {
        if (openCycle) {
            showSpikes = false
            showDrain = false
            picking = false
            editing = false
            detail = null
            viewModel.select(selection.switch(DataPeriod.BILLING_CYCLE))
            cycleRequest++
            onCycleOpened()
        }
    }

    val prefs = settings ?: return
    val plan = prefs.billingPlan
    val reading = result.reading
    val snapshot = remember(reading, selection, plan) { reading?.snapshot(selection, plan) }
    key(cycleRequest) {
        DataContent(
            selection = selection, settings = prefs, reading = reading, snapshot = snapshot,
            forecast = cycleForecast,
            refreshing = refreshing, granted = granted != false, failed = result.failed, hasBottomBar = hasBottomBar,
            onSelect = viewModel::select,
            onGrant = { PermissionHelper.openUsageStatsSettings(context) },
            onRefresh = viewModel::refresh, onPick = { picking = true }, onEdit = { editing = true },
            spikes = activeSpikes, onSpikes = { showSpikes = true },
            onDrain = { showDrain = true },
            onExport = exports::open, onApp = { viewModel.clearSaveError(); detail = it },
            appIcon = { AppIconView(it.packageName, it.appLabel, it.isRemoved) }
        )
    }
    if (showSpikes && day != null) {
        SpikeSheet(activeSpikes, close = { showSpikes = false }, retry = viewModel::refresh) {
            showSpikes = false
            exports.open(it)
        }
    }
    if (showDrain && granted == true) {
        val state by viewModel.drain.collectAsStateWithLifecycle()
        SilentDrainSheet(state, viewModel::refreshDrain, onDismiss = { showDrain = false })
    }
    if (editing) {
        BillingPlanEditor(plan, onDismiss = { editing = false }, onSaved = {
            editing = false
            viewModel.select(selection.switch(DataPeriod.BILLING_CYCLE))
        })
    }
    if (picking) {
        YomzanDatePickerDialog(selection.reference, onDismissRequest = { picking = false }) {
            viewModel.select(selection.pick(it))
            picking = false
        }
    }
    if (detail != null && snapshot != null) {
        snapshot.summary.appUsageList.firstOrNull { it.packageName == detail }?.let { app ->
            DataAppDetailBottomSheet(
                app = app, report = snapshot,
                saving = saving == PreferenceSave.BUSY, failed = saving == PreferenceSave.FAILED,
                preferWifi = { viewModel.preferWifi(app.packageName, it) },
                onDismissRequest = { detail = null }
            )
        }
    }
    ExportPanel(exports)
}
