package io.yomzan.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DataSizeUtils
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.*
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

private const val PAGE_SIZE = 5
private const val DEFAULT_PERIOD = 30
private val reuseOptions = listOf(0, 25, 50, 75, 100)

@Composable
internal fun WhatIfPanel(state: SimulationState) {
    val history = state.history
    Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.sim_intro, SIMULATION_WINDOW), style = MaterialTheme.typography.bodyMedium)
        when {
            state.failed -> Text(stringResource(R.string.sim_failure), color = MaterialTheme.colorScheme.error)
            history == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            history.dates.size < MIN_SIMULATION_DAYS ->
                Text(stringResource(R.string.sim_wait, history.dates.size, MIN_SIMULATION_DAYS))
            history.apps.isEmpty() -> Text(stringResource(R.string.sim_empty))
            else -> SimulationControls(history)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SimulationControls(history: SimulationHistory) {
    var app by remember(history) { mutableStateOf(history.apps.first()) }
    var choosing by remember { mutableStateOf(false) }
    var period by rememberSaveable { mutableIntStateOf(DEFAULT_PERIOD) }
    var reused by rememberSaveable { mutableIntStateOf(0) }
    var cut by remember(app) { mutableIntStateOf(minOf(DEFAULT_CUT, app.maxMinutes)) }
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    Text(app.label, style = type.titleLarge)
    Text(stringResource(R.string.sim_usage, DateTimeUtils.formatDuration(app.total),
        app.days.size, history.dates.size), style = type.bodyMedium, color = colors.onSurfaceVariant)
    if (history.apps.size > 1) {
        OutlinedButton(onClick = { choosing = !choosing }) {
            Text(stringResource(if (choosing) R.string.button_cancel else R.string.sim_choose))
        }
        if (choosing) {
            SimulationPicker(history.apps) {
                app = it
                choosing = false
            }
            return
        }
    }
    val result = app.simulate(history.dates.size, cut, reused, period)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        simulationPeriods.forEach { days ->
            FilterChip(selected = period == days, onClick = { period = days },
                label = { Text(stringResource(R.string.sim_days, days)) })
        }
    }
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
        color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.sim_result, period), style = type.labelLarge)
            Text(DateTimeUtils.formatDuration(result.net), style = type.displaySmall)
            Text(stringResource(R.string.sim_breakdown, DateTimeUtils.formatDuration(result.gross),
                app.label, DateTimeUtils.formatDuration(result.gross - result.net)), style = type.bodyMedium)
        }
    }
    Text(stringResource(R.string.sim_cut, cut), style = type.titleMedium)
    val description = stringResource(R.string.sim_slider)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(enabled = cut > 0, onClick = { cut-- }) {
            Icon(Icons.Outlined.Remove, stringResource(R.string.sim_less))
        }
        Slider(value = cut.toFloat(), onValueChange = { cut = it.roundToInt() },
            valueRange = 0f..app.maxMinutes.toFloat(),
            modifier = Modifier.weight(1f).semantics { contentDescription = description })
        IconButton(enabled = cut < app.maxMinutes, onClick = { cut++ }) {
            Icon(Icons.Outlined.Add, stringResource(R.string.sim_extra))
        }
    }
    Text(stringResource(R.string.sim_reuse), style = type.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        reuseOptions.forEach { share ->
            FilterChip(selected = share == reused, onClick = { reused = share },
                label = { Text(stringResource(R.string.sim_percent, share)) })
        }
    }
    HorizontalDivider()
    if (result.mobile != null) {
        Text(stringResource(R.string.sim_mobile, app.label, DataSizeUtils.formatBytes(result.mobile)),
            style = type.titleMedium)
        Text(stringResource(R.string.sim_assumption), style = type.bodySmall, color = colors.onSurfaceVariant)
    } else {
        Text(stringResource(R.string.sim_nodata, MIN_DATA_SAMPLES,
            app.days.count { it.mobile != null }, app.days.size), style = type.bodyMedium)
    }
    var details by remember(app) { mutableStateOf(false) }
    TextButton(onClick = { details = !details }) {
        Text(stringResource(if (details) R.string.intel_hide else R.string.sim_how))
    }
    if (details) {
        Text(stringResource(R.string.sim_rule), style = type.bodyMedium)
        val daily = remember(app) { app.days.associateBy { it.day } }
        history.dates.forEach { date ->
            val row = daily[date]
            val used = row?.active ?: 0L
            Column {
                Text(stringResource(R.string.sim_date, DateTimeUtils.formatShortDate(date),
                    DateTimeUtils.formatDurationDetailed(used),
                    DateTimeUtils.formatDurationDetailed(minOf(used, TimeUnit.MINUTES.toMillis(cut.toLong())))),
                    style = type.bodyMedium)
                if (row != null) {
                    Text(if (row.mobile != null) stringResource(R.string.sim_traffic,
                        DataSizeUtils.formatBytes(row.mobile)) else stringResource(R.string.sim_no_traffic),
                        style = type.bodySmall, color = colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
internal fun SimulationPicker(apps: List<SimulationApp>, select: (SimulationApp) -> Unit) {
    var query by remember { mutableStateOf("") }
    var limit by remember(query) { mutableIntStateOf(PAGE_SIZE) }
    OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
        singleLine = true, label = { Text(stringResource(R.string.app_goal_search)) })
    val matches = remember(query, apps) {
        apps.filter { it.label.contains(query.trim(), true) || it.pkg.contains(query.trim(), true) }
    }
    if (matches.isEmpty()) Text(stringResource(R.string.sim_none))
    matches.take(limit).forEach { entry ->
        Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { select(entry) }
            .heightIn(min = 48.dp).padding(vertical = 8.dp)) {
            Text(entry.label, style = MaterialTheme.typography.titleMedium)
            Text(entry.pkg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (matches.size > limit) TextButton(onClick = { limit += PAGE_SIZE }) {
        Text(stringResource(R.string.sim_more))
    }
}
