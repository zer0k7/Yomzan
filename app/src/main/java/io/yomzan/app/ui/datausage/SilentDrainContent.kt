package io.yomzan.app.ui.datausage

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DataSizeUtils.formatBytes
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.DrainApp
import io.yomzan.app.domain.model.DrainReport

internal sealed interface DrainState {
    data object Loading : DrainState
    data object Failed : DrainState
    data class Ready(val report: DrainReport) : DrainState
}

private val Gutter = 20.dp
private val Gap = 14.dp

@Composable
internal fun DrainEntry(open: () -> Unit) {
    DataInsightEntry(Icons.Outlined.DataUsage, stringResource(R.string.drain_title),
        stringResource(R.string.drain_entry), open)
}

@Composable
internal fun DataInsightEntry(symbol: ImageVector, title: String, caption: String, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = open, shape = MaterialTheme.shapes.large,
        color = colors.primary.copy(alpha = 0.09f).compositeOver(colors.surface)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(symbol, null, tint = colors.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(caption, style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null)
        }
    }
}

@Composable
internal fun DrainContent(
    state: DrainState, retry: () -> Unit, close: () -> Unit,
    openSettings: (String) -> Boolean, icon: @Composable (DrainApp) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var explain by rememberSaveable { mutableStateOf(false) }
    // Hold the chart in place as day filtering changes the length of the list.
    val fillSheet = state is DrainState.Ready && state.report.apps.isNotEmpty()
    Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = Gutter, end = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.drain_title), Modifier.weight(1f).semantics { heading() },
                style = type.headlineSmall, fontWeight = FontWeight.Bold)
            if (state is DrainState.Ready) IconButton(onClick = { expanded = null; retry() }) {
                Icon(Icons.Outlined.Refresh, stringResource(R.string.data_refresh))
            }
            IconButton(onClick = close) { Icon(Icons.Outlined.Close, stringResource(R.string.button_close)) }
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = fillSheet),
            contentPadding = PaddingValues(start = Gutter, end = Gutter, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(Gap)) {
            when (state) {
                DrainState.Loading -> item {
                    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), verticalArrangement = Arrangement.spacedBy(Gap)) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(stringResource(R.string.drain_loading), style = type.bodyMedium)
                    }
                }
                DrainState.Failed -> item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.drain_failure), color = colors.error)
                        OutlinedButton(onClick = retry) { Text(stringResource(R.string.update_retry)) }
                    }
                }
                is DrainState.Ready -> {
                    val report = state.report
                    val day = selectedDay?.takeIf { report.dailyBytes[it] != null }
                    val apps = report.appsOn(day)
                    item {
                        DrainOverview(report, day) {
                            selectedDay = it
                            expanded = null
                        }
                    }
                    item {
                        Column {
                            Text(stringResource(R.string.drain_caution), style = type.bodyMedium, color = colors.onSurfaceVariant)
                            TextButton(onClick = { explain = !explain }, contentPadding = PaddingValues(0.dp)) {
                                Text(stringResource(R.string.drain_how))
                                Icon(if (explain) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                                    stringResource(if (explain) R.string.settings_expanded else R.string.settings_collapsed))
                            }
                            if (explain) Text(stringResource(R.string.drain_explanation), style = type.bodyMedium)
                        }
                    }
                    if (apps.isEmpty()) {
                        item {
                            val missing = report.checked == 0
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                val title = when {
                                    missing -> R.string.drain_unavailable
                                    day != null -> R.string.drain_empty_date
                                    else -> R.string.drain_empty
                                }
                                Text(stringResource(title), style = type.titleMedium)
                                Text(stringResource(if (missing) R.string.drain_unavailable_help else R.string.drain_empty_help),
                                    style = type.bodyMedium, color = colors.onSurfaceVariant)
                            }
                        }
                    } else {
                        item { Text(stringResource(R.string.drain_apps), Modifier.semantics { heading() }, style = type.titleLarge) }
                        items(apps, key = { it.packageName }) { app ->
                            val selected = expanded == app.packageName
                            DrainRow(app, selected, { expanded = if (selected) null else app.packageName },
                                openSettings, icon)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DrainOverview(report: DrainReport, selected: Long?, select: (Long?) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val inset = Modifier.padding(horizontal = 18.dp)
    Surface(shape = MaterialTheme.shapes.extraLarge,
        color = colors.primary.copy(alpha = 0.08f).compositeOver(colors.surface)) {
        Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(inset.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (selected == null) report.window.label else DateTimeUtils.formatDate(selected),
                    Modifier.weight(1f), style = type.labelLarge, color = colors.onSurfaceVariant)
                if (selected != null) {
                    TextButton(onClick = { select(null) }) { Text(stringResource(R.string.drain_reset)) }
                }
            }
            if (report.checked > 0) {
                val bytes = selected?.let { report.dailyBytes[it] } ?: report.totalBytes
                Text(formatBytes(bytes), inset, style = type.displaySmall, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.drain_total), inset, style = type.bodyMedium)
                DrainChart(report.dailyBytes, selected, select)
            }
            Text(stringResource(R.string.drain_coverage, report.checked, report.dailyBytes.size), inset,
                style = type.labelLarge, color = colors.primary)
            if (report.checked > 0 && selected == null) {
                val hint = if (report.checked < report.dailyBytes.size) R.string.drain_legend else R.string.drain_select
                Text(stringResource(hint), inset, style = type.bodySmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun DrainChart(days: Map<Long, Long?>, selected: Long?, select: (Long?) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val peak = days.values.filterNotNull().maxOrNull()?.coerceAtLeast(1L) ?: 1L
    val height = 64.dp
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.Bottom) {
        for ((date, bytes) in days) {
            val label = DateTimeUtils.formatShortDate(date)
            val desc = if (bytes == null) stringResource(R.string.drain_day_unavailable, label)
                else stringResource(R.string.drain_day_value, label, formatBytes(bytes))
            val chosen = date == selected
            val background = if (chosen) colors.primaryContainer else Color.Transparent
            val ink = if (chosen) colors.onPrimaryContainer else colors.primary
            val action = if (bytes == null) Modifier else Modifier.clickable(role = Role.Button) {
                select(if (chosen) null else date)
            }
            Column(Modifier.weight(1f).clip(MaterialTheme.shapes.medium).background(background)
                .then(action).clearAndSetSemantics {
                    contentDescription = desc
                    if (bytes != null) this.selected = chosen
                }.padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.height(height), contentAlignment = Alignment.BottomCenter) {
                    if (bytes == null) Text(stringResource(R.string.drain_skipped), color = colors.onSurfaceVariant)
                    else {
                        val barHeight = if (bytes == 0L) 3.dp else (height * (bytes.toFloat() / peak)).coerceAtLeast(5.dp)
                        Box(Modifier.width(18.dp).height(barHeight)
                            .background(if (bytes == 0L && !chosen) colors.outline else ink, CircleShape))
                    }
                }
                Text(DateTimeUtils.toZonedDateTime(date).dayOfMonth.toString(), style = MaterialTheme.typography.labelSmall,
                    color = if (chosen) ink else colors.onSurface)
            }
        }
    }
}

@Composable
private fun DrainRow(
    app: DrainApp, expanded: Boolean, toggle: () -> Unit, openSettings: (String) -> Boolean,
    icon: @Composable (DrainApp) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val stacked = LocalDensity.current.fontScale > 1.25f
    val amount = formatBytes(app.total.bytes)
    var unavailable by remember(expanded) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClick = toggle).heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            icon(app)
            Column(Modifier.weight(1f)) {
                Text(app.label, style = type.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(pluralStringResource(R.plurals.drain_day_count, app.byDay.size, app.byDay.size),
                    style = type.bodySmall, color = colors.onSurfaceVariant)
                if (stacked) Text(amount, style = type.titleMedium)
            }
            if (!stacked) Text(amount, style = type.titleMedium)
            Icon(if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                stringResource(if (expanded) R.string.settings_expanded else R.string.settings_collapsed))
        }
        if (expanded) {
            Text(app.packageName, style = type.bodySmall, color = colors.onSurfaceVariant)
            Text(stringResource(R.string.drain_days_title), style = type.titleSmall)
            for ((day, transfer) in app.byDay.toSortedMap(reverseOrder())) {
                AmountLine(DateTimeUtils.formatDate(day), formatBytes(transfer.bytes))
            }
            HorizontalDivider(color = colors.outlineVariant)
            AmountLine(stringResource(R.string.network_received), formatBytes(app.total.received))
            AmountLine(stringResource(R.string.network_sent), formatBytes(app.total.sent))
            Text(stringResource(R.string.drain_bytes, app.total.bytes), style = type.labelMedium, color = colors.onSurfaceVariant)
            OutlinedButton(onClick = { unavailable = !openSettings(app.packageName) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.drain_settings)) }
            Text(stringResource(if (unavailable) R.string.network_settings_failed else R.string.drain_settings_hint),
                style = type.bodySmall, color = if (unavailable) colors.error else colors.onSurfaceVariant)
        }
        HorizontalDivider(color = colors.outlineVariant)
    }
}

@Composable
private fun AmountLine(label: String, amount: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(amount, style = MaterialTheme.typography.labelLarge)
    }
}
