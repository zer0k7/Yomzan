package io.yomzan.app.ui.datausage

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.yomzan.app.R
import io.yomzan.app.core.util.DataSizeUtils.formatBytes
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.*

internal data class SpikeState(val day: Long? = null, val report: SpikeReport? = null, val failed: Boolean = false)

@Composable
private fun SpikeState.caption(): String {
    val top = report?.flagged?.firstOrNull()
    return when {
        failed -> stringResource(R.string.spike_failed)
        report == null -> stringResource(R.string.spike_loading)
        report.apps.isEmpty() -> stringResource(R.string.spike_empty)
        report.compared == 0 -> stringResource(R.string.spike_learning)
        top == null -> stringResource(R.string.spike_normal)
        else -> stringResource(R.string.spike_top, top.label, formatBytes(requireNotNull(top.extra)))
    }
}

@Composable
internal fun SpikeEntry(state: SpikeState, open: () -> Unit) {
    DataInsightEntry(Icons.AutoMirrored.Outlined.TrendingUp, stringResource(R.string.spike_title), state.caption(), open)
}

@Composable
internal fun SpikeContent(
    state: SpikeState, close: () -> Unit, retry: () -> Unit, export: (ReportSnapshot.Network) -> Unit,
    icon: @Composable (SpikeApp) -> Unit
) {
    val report = state.report
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var expanded by rememberSaveable(state.day) { mutableStateOf<String?>(null) }
    var showAll by rememberSaveable(state.day) { mutableStateOf(false) }
    var explain by rememberSaveable(state.day, report?.compared == 0) { mutableStateOf(report?.compared == 0) }
    Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.spike_title), Modifier.weight(1f).semantics { heading() },
                style = type.titleLarge, fontWeight = FontWeight.SemiBold)
            if (report != null) IconButton(onClick = retry) {
                Icon(Icons.Outlined.Refresh, stringResource(R.string.data_refresh))
            }
            IconButton(onClick = close) { Icon(Icons.Outlined.Close, stringResource(R.string.button_close)) }
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (report == null) {
                item {
                    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(state.caption())
                        if (state.failed) Button(onClick = retry) { Text(stringResource(R.string.update_retry)) }
                        else CircularProgressIndicator()
                    }
                }
                return@LazyColumn
            }
            item {
                Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.primaryContainer) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val date = DateTimeUtils.formatDate(report.day)
                        Text(if (report.through < DateTimeUtils.getEndOfDay(report.day))
                            stringResource(R.string.spike_at, date, DateTimeUtils.formatTime(report.through))
                            else stringResource(R.string.spike_day, date), style = type.labelLarge)
                        if (report.flagged.isNotEmpty()) {
                            Text(formatBytes(report.excess), style = type.headlineLarge, fontWeight = FontWeight.Bold)
                            Text(stringResource(R.string.spike_total), style = type.bodyMedium, color = colors.onSurface)
                        } else Text(state.caption(), style = type.titleLarge)
                        if (report.apps.isNotEmpty()) {
                            Text(stringResource(R.string.spike_count, report.compared, report.apps.size, report.flagged.size),
                                style = type.bodySmall, color = colors.onSurface)
                            if (report.readableDays < SPIKE_LOOKBACK) {
                                Text(stringResource(R.string.spike_partial, report.readableDays, SPIKE_LOOKBACK),
                                    style = type.bodySmall)
                            }
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { explain = !explain }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.spike_method), Modifier.weight(1f, fill = false))
                        Icon(if (explain) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
                    }
                    if (report.flagged.isNotEmpty() && report.flagged.size < report.apps.size) {
                        TextButton(onClick = { showAll = !showAll }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(if (showAll) R.string.spike_only else R.string.spike_all))
                        }
                    }
                }
            }
            if (explain) item {
                Column(Modifier.padding(horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.spike_rule, SPIKE_EXTRA_MB, SPIKE_MIN_DAYS, SPIKE_LOOKBACK),
                        style = type.bodyMedium)
                    Text(stringResource(R.string.spike_coverage), style = type.bodySmall, color = colors.onSurfaceVariant)
                }
            }
            val rows = if (showAll || report.flagged.isEmpty()) report.apps else report.flagged
            items(rows, key = { it.packageName }) { app ->
                val open = expanded == app.packageName
                SpikeRow(report, app, open, { expanded = if (open) null else app.packageName }, export, icon)
            }
        }
    }
}

@Composable
private fun SpikeRow(
    report: SpikeReport, app: SpikeApp, open: Boolean, toggle: () -> Unit,
    export: (ReportSnapshot.Network) -> Unit, icon: @Composable (SpikeApp) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val disclosure = stringResource(if (open) R.string.settings_expanded else R.string.settings_collapsed)
    Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainer) {
        Column {
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = toggle)
                .semantics { stateDescription = disclosure }.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                icon(app)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(app.label, style = type.titleMedium)
                    if (app.isSpike) Text(stringResource(R.string.spike_over, formatBytes(requireNotNull(app.extra))),
                        style = type.titleSmall, color = colors.primary)
                    val total = formatBytes(app.current.bytes)
                    Text(if (app.usual != null) stringResource(R.string.spike_usual, total, formatBytes(app.usual))
                        else stringResource(R.string.spike_progress, total, app.sampleCount, SPIKE_MIN_DAYS),
                        style = type.bodySmall, color = colors.onSurfaceVariant)
                }
                Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
            }
            if (open) SpikeDays(report, app, export)
        }
    }
}

@Composable
private fun SpikeDays(report: SpikeReport, app: SpikeApp, export: (ReportSnapshot.Network) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val days = remember(report, app) { app.previous + (report.day to app.current) }
    var picked by rememberSaveable(report.day, app.packageName) { mutableLongStateOf(report.day) }
    val date = picked.takeIf { days[it] != null } ?: report.day
    val selected = requireNotNull(days[date])
    val plotHeight = 76.dp
    val max = days.values.maxOf { it?.bytes ?: 0L }
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        Text(stringResource(R.string.spike_comparison), Modifier.padding(horizontal = 16.dp), style = type.labelLarge)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // Keep every day visible together. Allow scrolling only for very narrow windows or large type.
            val minWidth = maxOf(36.dp, with(LocalDensity.current) { 24.sp.toDp() })
            val scroll = maxWidth < minWidth * days.size
            val scrollState = rememberScrollState(Int.MAX_VALUE)
            Row(if (scroll) Modifier.horizontalScroll(scrollState) else Modifier.fillMaxWidth()) {
                for ((day, reading) in days) {
                    val active = day == date
                    val description = stringResource(R.string.spike_bar, DateTimeUtils.formatDate(day),
                        reading?.let { formatBytes(it.bytes) } ?: stringResource(R.string.spike_gap))
                    val tap = if (reading != null) Modifier.selectable(active, role = Role.Button) { picked = day }
                        else Modifier
                    val cell = if (scroll) Modifier.width(minWidth) else Modifier.weight(1f)
                    Column(cell.clip(MaterialTheme.shapes.medium)
                        .then(if (active) Modifier.background(colors.primaryContainer) else Modifier)
                        .then(tap).semantics(mergeDescendants = true) { contentDescription = description }
                        .padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.height(plotHeight), contentAlignment = Alignment.BottomCenter) {
                            if (reading == null) Text(stringResource(R.string.spike_dash), Modifier.clearAndSetSemantics {})
                            else Box(Modifier.width(15.dp).height((plotHeight * (reading.bytes.toFloat() / max)).coerceAtLeast(3.dp))
                                .background(if (active) colors.onPrimaryContainer else colors.primary, MaterialTheme.shapes.extraSmall))
                        }
                        Text(DateTimeUtils.toZonedDateTime(day).dayOfMonth.toString(), Modifier.clearAndSetSemantics {},
                            color = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant, style = type.labelMedium)
                    }
                }
            }
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(DateTimeUtils.formatDate(date), style = type.labelLarge, color = colors.primary)
            Text(formatBytes(selected.bytes), style = type.headlineSmall, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.drain_bytes, selected.bytes), style = type.bodySmall, color = colors.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.network_received), style = type.labelMedium, color = colors.onSurfaceVariant)
                    Text(formatBytes(selected.received), style = type.titleMedium)
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.network_sent), style = type.labelMedium, color = colors.onSurfaceVariant)
                    Text(formatBytes(selected.sent), style = type.titleMedium)
                }
            }
            FilledTonalButton(
                onClick = { export(report.snapshot(app, date)) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = colors.primary.copy(alpha = 0.12f), contentColor = colors.onSurface
                )
            ) {
                Text(stringResource(R.string.spike_export))
            }
        }
    }
}
