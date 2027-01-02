package io.yomzan.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.yomzan.app.R
import io.yomzan.app.core.util.DataSizeUtils
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.*
import java.time.LocalDate
import kotlin.math.abs

private fun LocalDate.experimentDate() = DateTimeUtils.formatDate(
    atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli())

private val ExperimentMetric.title get() = when (this) {
    ExperimentMetric.SCREEN -> R.string.comparison_screen_time
    ExperimentMetric.APP -> R.string.experiment_app
    ExperimentMetric.MOBILE -> R.string.intel_mobile
}

@Composable
internal fun ExperimentPanel(
    intelligence: IntelligenceViewModel,
    model: ExperimentViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(model) { model.open() }
    val book = state.book
    var creating by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = creating) { creating = false }
    val report = book?.report
    val index = if (book != null && report != null) book.starts.indexOf(report.start) else -1
    key(report?.start, creating) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (creating) {
                TextButton(onClick = { creating = false }) { Text(stringResource(R.string.button_cancel)) }
            }
            when {
                state.failed -> {
                    Text(stringResource(R.string.experiment_error), color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = { model.open() }) { Text(stringResource(R.string.update_retry)) }
                }
                book == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                report == null || (creating && book.canStart) -> {
                    val simulation by intelligence.simulation.collectAsStateWithLifecycle()
                    val tomorrow = book.today.plusDays(1)
                    ExperimentEditor(tomorrow, simulation) {
                        creating = false
                        model.start(it, tomorrow)
                    }
                }
                else -> {
                    if (book.canStart) {
                        FilledTonalButton(onClick = { creating = true }) { Text(stringResource(R.string.experiment_new)) }
                    }
                    if (book.starts.size > 1) {
                        Row(Modifier.fillMaxWidth()) {
                            TextButton(onClick = { model.open(book.starts[index + 1]) },
                                enabled = index in 0 until book.starts.lastIndex, modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.experiment_older))
                            }
                            TextButton(onClick = { model.open(book.starts[index - 1]) },
                                enabled = index > 0, modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.experiment_newer))
                            }
                        }
                    }
                    ExperimentResults(report, book.today)
                    OutlinedButton(onClick = { model.open(report.start) }) {
                        Text(stringResource(R.string.experiment_reload))
                    }
                    var confirm by remember { mutableStateOf(false) }
                    if (confirm) {
                        Text(stringResource(R.string.experiment_confirm))
                        TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.button_cancel)) }
                    }
                    TextButton(onClick = { if (confirm) model.delete(report.start) else confirm = true }) {
                        Text(stringResource(if (confirm) R.string.experiment_remove else R.string.experiment_delete),
                            color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ExperimentEditor(start: LocalDate, simulation: SimulationState, submit: (ExperimentGoal) -> Unit) {
    var metric by rememberSaveable { mutableStateOf(ExperimentMetric.SCREEN) }
    var app by remember { mutableStateOf<SimulationApp?>(null) }
    var input by rememberSaveable(metric, app?.pkg) { mutableStateOf("") }
    Text(stringResource(R.string.experiment_intro))
    Text(stringResource(R.string.experiment_range, start.experimentDate(),
        start.plusDays(EXPERIMENT_DAYS - 1L).experimentDate()), style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ExperimentMetric.entries.forEach { option ->
            FilterChip(selected = metric == option, onClick = { metric = option },
                label = { Text(stringResource(option.title)) })
        }
    }
    if (metric == ExperimentMetric.APP) {
        val apps = simulation.history?.apps
        val selected = app
        when {
            selected != null -> {
                Text(selected.label, style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { app = null }) { Text(stringResource(R.string.sim_choose)) }
            }
            simulation.failed -> Text(stringResource(R.string.sim_failure))
            apps == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            apps.isEmpty() -> Text(stringResource(R.string.sim_empty))
            else -> SimulationPicker(apps) { app = it }
        }
        if (selected == null) return
    }
    val mobile = metric == ExperimentMetric.MOBILE
    val target = input.toIntOrNull()?.takeIf { it >= 0 && (mobile || it <= DailyAppGoal.MAX) }
    OutlinedTextField(input, { value -> if (value.all { it in '0'..'9' }) input = value },
        modifier = Modifier.fillMaxWidth(), singleLine = true, isError = input.isNotEmpty() && target == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        label = { Text(stringResource(R.string.experiment_target)) },
        suffix = { Text(stringResource(if (mobile) R.string.settings_mb else R.string.settings_minutes)) })
    if (input.isNotEmpty() && target == null) {
        Text(stringResource(R.string.experiment_invalid, if (mobile) Int.MAX_VALUE else DailyAppGoal.MAX),
            color = MaterialTheme.colorScheme.error)
    }
    Text(stringResource(R.string.experiment_zero), style = MaterialTheme.typography.bodySmall)
    Button(onClick = {
        val chosen = app.takeIf { metric == ExperimentMetric.APP }
        target?.let { submit(ExperimentGoal(metric, it, chosen?.pkg, chosen?.label)) }
    }, enabled = target != null, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.experiment_start))
    }
}

@Composable
internal fun ExperimentResults(report: ExperimentReport, today: LocalDate) {
    val goal = report.goal
    val format: (Long) -> String = if (goal.metric == ExperimentMetric.MOBILE)
        DataSizeUtils::formatBytesDetailed else DateTimeUtils::formatDurationDetailed
    val label = goal.label ?: stringResource(goal.metric.title)
    val status = when {
        report.finished -> R.string.experiment_finished
        today < report.start -> R.string.experiment_first
        else -> R.string.experiment_running
    }
    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(status), style = MaterialTheme.typography.labelLarge)
            Text(stringResource(R.string.experiment_limit, label, format(goal.threshold)),
                style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.experiment_range, report.start.experimentDate(), report.last.experimentDate()))
            LinearProgressIndicator(progress = { report.elapsed.toFloat() / EXPERIMENT_DAYS },
                modifier = Modifier.fillMaxWidth())
            Text(stringResource(R.string.experiment_progress, report.elapsed, report.recorded, report.met))
        }
    }
    Text(stringResource(R.string.experiment_compare, report.paired.size), style = MaterialTheme.typography.titleMedium)
    val change = report.change
    if (change == null) Text(stringResource(R.string.experiment_no_pairs))
    else {
        ChangeLine(label, change, format)
        report.otherAppsChange?.let { others ->
            ChangeLine(stringResource(R.string.experiment_other), others, format)
            ChangeLine(stringResource(R.string.experiment_all), change + others, format)
        }
    }
    Text(stringResource(R.string.experiment_method), style = MaterialTheme.typography.bodySmall)
    report.days.forEach { day ->
        HorizontalDivider()
        Text(day.date.experimentDate(), style = MaterialTheme.typography.titleSmall)
        val actual = day.actual
        val result = when {
            !day.elapsed -> stringResource(R.string.experiment_pending)
            actual == null -> stringResource(R.string.experiment_missing)
            else -> stringResource(if (actual <= goal.threshold) R.string.experiment_met else R.string.experiment_over,
                format(actual))
        }
        Text(result)
        val baseline = day.date.minusWeeks(1)
        Text(stringResource(R.string.experiment_before, baseline.experimentDate(),
            day.before?.let(format) ?: stringResource(if (baseline >= today) R.string.experiment_pending
                else R.string.experiment_missing)),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ChangeLine(label: String, delta: Long, format: (Long) -> String) {
    Text(when {
        delta == 0L -> stringResource(R.string.experiment_equal, label)
        delta < 0L -> stringResource(R.string.intel_less, label, format(abs(delta)))
        else -> stringResource(R.string.intel_more, label, format(delta))
    })
}
