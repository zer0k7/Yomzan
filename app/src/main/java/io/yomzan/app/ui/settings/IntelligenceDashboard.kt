package io.yomzan.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.yomzan.app.R
import io.yomzan.app.core.util.DataSizeUtils
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.data.repository.*
import io.yomzan.app.domain.model.EXPERIMENT_DAYS
import io.yomzan.app.domain.model.PersonalForecast
import kotlinx.coroutines.delay

private enum class Destination(val title: Int) {
    ANOMALIES(R.string.anomaly_title),
    SCREEN(R.string.dash_screen), MOBILE(R.string.dash_mobile), DRIFT(R.string.drift_title),
    SHIFT(R.string.intel_shift), SESSIONS(R.string.rabbit_title), SIMULATE(R.string.sim_title),
    EXPERIMENTS(R.string.experiment_title), PRIVACY(R.string.dash_privacy)
}

private val DashboardWidth = 1120.dp
private val SingleWidth = 640.dp
private val SplitWidth = 840.dp
private val LargeTextAllowance = 112.dp
private val SideWidth = 392.dp
private val Gutter = 20.dp

@Composable
internal fun IntelligenceDashboard(
    close: () -> Unit, cycle: () -> Unit, model: IntelligenceViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    val latest by model.latestExperiment.collectAsStateWithLifecycle()
    LifecycleResumeEffect(model) {
        model.load()
        onPauseOrDispose { model.forgetView() }
    }
    LaunchedEffect(state.report?.target) {
        val midnight = state.report?.target ?: return@LaunchedEffect
        delay((midnight - System.currentTimeMillis()).coerceAtLeast(1L))
        model.load()
    }
    DashboardContent(state, latest, close, cycle, model::load, model::inspectSessions,
        simulator = {
            val simulation by model.simulation.collectAsStateWithLifecycle()
            WhatIfPanel(simulation)
        },
        experiments = { ExperimentPanel(model) })
}

@Composable
internal fun DashboardContent(
    state: LearningState, latest: Long?, close: () -> Unit, cycle: () -> Unit,
    action: (LearningAction) -> Unit, inspect: () -> Unit,
    simulator: @Composable () -> Unit, experiments: @Composable () -> Unit
) {
    var page by rememberSaveable { mutableStateOf<Destination?>(null) }
    val overview = rememberScrollState()
    val report = state.report
    val enabled = report?.enabled == true
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxSize(), color = colors.background) {
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.TopCenter) {
            val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val split = enabled && maxWidth >= SplitWidth + LargeTextAllowance * (scale - 1f)
            val detail = if (!enabled) null else page ?: Destination.SCREEN.takeIf { split }
            val up: () -> Unit = {
                if (detail != null && !split) page = null else close()
            }
            BackHandler(enabled = detail != null && !split) { page = null }
            Column(Modifier.widthIn(max = if (split) DashboardWidth else SingleWidth).fillMaxSize()
                .onPreviewKeyEvent {
                    if (it.key != Key.Escape) false else {
                        if (it.type == KeyEventType.KeyUp) up()
                        true
                    }
                }) {
                val title = if (split || detail == null) R.string.intel_title else detail.title
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = up) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.backup_back))
                    }
                    Text(stringResource(title), Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleLarge)
                    if (enabled && detail != Destination.PRIVACY) {
                        IconButton(onClick = { page = Destination.PRIVACY }) {
                            Icon(Icons.Outlined.Tune, stringResource(R.string.dash_privacy))
                        }
                    }
                }
                if (report == null || !enabled) {
                    DetailColumn {
                        when {
                            state.failed -> {
                                Text(stringResource(R.string.intel_failed), color = colors.error)
                                OutlinedButton(onClick = { action(LearningAction.REFRESH) }) {
                                    Text(stringResource(R.string.update_retry))
                                }
                            }
                            report == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                            else -> {
                                if (report.enabled == null) {
                                    Text(stringResource(R.string.dash_intro), style = MaterialTheme.typography.headlineMedium)
                                    Text(stringResource(R.string.dash_intro_body))
                                }
                                LearningControls(state) { page = null; action(it) }
                            }
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth().weight(1f)) {
                        if (split || detail == null) {
                            DashboardOverview(report, latest, overview, detail, { page = it },
                                if (split) Modifier.width(SideWidth) else Modifier.fillMaxWidth())
                        }
                        if (split) VerticalDivider()
                        if (detail != null) key(detail) {
                            val label = stringResource(detail.title)
                            Column(Modifier.weight(1f).fillMaxHeight().semantics { paneTitle = label }) {
                                if (split) Text(label, Modifier.padding(horizontal = Gutter, vertical = 8.dp)
                                    .semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                                when (detail) {
                                    Destination.SIMULATE -> simulator()
                                    Destination.EXPERIMENTS -> experiments()
                                    else -> DetailColumn {
                                        when (detail) {
                                            Destination.SCREEN -> report.screen?.let { ForecastPanel(it, false, report.target) }
                                            Destination.MOBILE -> report.mobile?.let {
                                                ForecastPanel(it, true, report.target)
                                                FilledTonalButton(onClick = cycle) { Text(stringResource(R.string.cycle_location)) }
                                            }
                                            Destination.ANOMALIES -> report.anomalies?.let { UsageAnomalyPanel(it) }
                                            Destination.DRIFT -> TrendSelector(report)
                                            Destination.SHIFT -> ShiftPanel(report)
                                            Destination.SESSIONS -> RabbitHolePanel(state, inspect)
                                            Destination.PRIVACY -> LearningControls(state) { page = null; action(it) }
                                            else -> Unit
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(Gutter),
        verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrendSelector(report: IntelligenceReport) {
    var mobile by rememberSaveable { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!mobile, { mobile = false }, { Text(stringResource(R.string.comparison_screen_time)) })
        FilterChip(mobile, { mobile = true }, { Text(stringResource(R.string.intel_mobile)) })
    }
    HabitDriftPanel(report.trends, mobile)
}

@Composable
private fun DashboardOverview(
    report: IntelligenceReport, latest: Long?, scroll: ScrollState,
    current: Destination?, select: (Destination) -> Unit, modifier: Modifier
) {
    val colors = MaterialTheme.colorScheme
    val today = DateTimeUtils.toZonedDateTime(report.target).toLocalDate().minusDays(1).toEpochDay()
    val experiment = when {
        latest == null -> stringResource(R.string.dash_experiment)
        latest > today -> stringResource(R.string.experiment_first)
        today - latest >= EXPERIMENT_DAYS -> stringResource(R.string.dash_done)
        else -> stringResource(R.string.dash_active, today - latest + 1, EXPERIMENT_DAYS)
    }
    Column(modifier.verticalScroll(scroll).padding(horizontal = 16.dp).padding(bottom = 28.dp)) {
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
            color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
            Column(Modifier.padding(12.dp)) {
                Text(stringResource(R.string.dash_forecasts, DateTimeUtils.formatShortDate(report.target)),
                    Modifier.padding(horizontal = 10.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge)
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val stacked = maxWidth < 284.dp * LocalDensity.current.fontScale
                    val screen: @Composable () -> Unit = {
                        report.screen?.let { MetricPreview(it, Destination.SCREEN, current, select) }
                    }
                    val mobile: @Composable () -> Unit = {
                        report.mobile?.let { MetricPreview(it, Destination.MOBILE, current, select) }
                    }
                    if (stacked) Column { screen(); mobile() }
                    else Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.weight(1f)) { screen() }
                        Box(Modifier.weight(1f)) { mobile() }
                    }
                }
            }
        }
        SectionLabel(R.string.dash_try)
        ToolRow(Destination.SIMULATE, Icons.Outlined.Calculate, stringResource(R.string.dash_sim), current, select)
        ToolRow(Destination.EXPERIMENTS, Icons.Outlined.Science, experiment, current, select)
        SectionLabel(R.string.dash_observe)
        report.anomalies?.let { reportDay ->
            ToolRow(Destination.ANOMALIES, Icons.Outlined.ManageSearch,
                if (reportDay.count > 0) stringResource(R.string.anomaly_count, reportDay.count)
                else stringResource(R.string.anomaly_hint), current, select)
        }
        ToolRow(Destination.DRIFT, Icons.Outlined.Insights, stringResource(R.string.dash_drift), current, select)
        ToolRow(Destination.SESSIONS, Icons.Outlined.Route, stringResource(R.string.dash_sessions), current, select)
        ToolRow(Destination.SHIFT, Icons.Outlined.Schedule, stringResource(R.string.dash_shift), current, select)
        HorizontalDivider(Modifier.padding(vertical = 10.dp))
        ToolRow(Destination.PRIVACY, Icons.Outlined.Tune, stringResource(R.string.dash_control_hint), current, select)
    }
}

@Composable
private fun SectionLabel(label: Int) {
    Text(stringResource(label), Modifier.padding(start = 10.dp, top = 22.dp, bottom = 6.dp)
        .semantics { heading() }, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
}

@Composable
private fun MetricPreview(
    report: MetricReport, page: Destination, selectedPage: Destination?, select: (Destination) -> Unit
) {
    val mobile = page == Destination.MOBILE
    val next = report.tomorrow
    val type = MaterialTheme.typography
    val label = stringResource(page.title)
    val selectedNow = selectedPage == page
    val colors = MaterialTheme.colorScheme
    Surface(onClick = { select(page) }, modifier = Modifier.fillMaxWidth().semantics {
        selected = selectedNow
        contentDescription = label
    }, shape = MaterialTheme.shapes.large,
        color = if (selectedNow) colors.surface else colors.primaryContainer,
        contentColor = if (selectedNow) colors.onSurface else colors.onPrimaryContainer) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(stringResource(if (mobile) R.string.intel_mobile else R.string.comparison_screen_time),
                style = type.labelLarge)
            if (next == null) {
                Text(stringResource(R.string.dash_wait), style = type.titleMedium)
                LinearProgressIndicator(progress = {
                    (report.completeDays.toFloat() / PersonalForecast.MIN_DAYS).coerceAtMost(1f)
                }, modifier = Modifier.fillMaxWidth(), color = LocalContentColor.current,
                    trackColor = LocalContentColor.current.copy(alpha = 0.15f))
            } else {
                Text(if (mobile) DataSizeUtils.formatBytes(next.predicted)
                    else DateTimeUtils.formatDuration(next.predicted), style = type.headlineSmall)
            }
            if (report.recent.any { it != null }) RecentReadings(report.recent, mobile)
            Text(if (next == null && !report.yesterdayReady) stringResource(R.string.dash_missing)
                else stringResource(R.string.dash_basis, next?.observations ?: report.completeDays),
                style = type.bodySmall)
        }
    }
}

@Composable
private fun RecentReadings(readings: List<Long?>, mobile: Boolean) {
    val peak = readings.filterNotNull().maxOrNull()?.coerceAtLeast(1L) ?: return
    val ink = LocalContentColor.current
    val unavailable = stringResource(R.string.dash_gap)
    val summary = readings.joinToString { amount ->
        when {
            amount == null -> unavailable
            mobile -> DataSizeUtils.formatBytes(amount)
            else -> DateTimeUtils.formatDuration(amount)
        }
    }
    val label = stringResource(R.string.dash_chart_access, summary)
    Row(Modifier.fillMaxWidth().height(38.dp).semantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.Bottom) {
        for (amount in readings) {
            val bar = Modifier.weight(1f)
            when (amount) {
                null -> Box(bar.height(1.dp).background(ink.copy(alpha = 0.35f)))
                0L -> Box(bar, contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.size(4.dp).background(ink, CircleShape))
                }
                else -> Box(bar.fillMaxHeight((amount.toFloat() / peak).coerceIn(0.12f, 1f))
                    .background(ink.copy(alpha = 0.8f), MaterialTheme.shapes.extraSmall))
            }
        }
    }
    Text(stringResource(R.string.dash_chart), style = MaterialTheme.typography.labelSmall)
}

@Composable
private fun ToolRow(
    page: Destination, icon: ImageVector, hint: String, current: Destination?, select: (Destination) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val active = current == page
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = if (active) colors.secondaryContainer else colors.background,
        contentColor = if (active) colors.onSecondaryContainer else colors.onBackground) {
        Row(Modifier.clip(MaterialTheme.shapes.large).clickable(role = Role.Button) { select(page) }
            .semantics { selected = active }.heightIn(min = 64.dp).padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(stringResource(page.title), style = MaterialTheme.typography.titleMedium)
                Text(hint, style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null)
        }
    }
}
