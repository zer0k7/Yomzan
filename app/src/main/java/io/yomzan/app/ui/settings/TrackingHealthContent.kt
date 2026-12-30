package io.yomzan.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DataSizeUtils
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.*

internal enum class HealthAction { IDLE, SYNCING, SYNCED, INCOMPLETE, FAILED, NO_SETTINGS }
internal data class HealthState(
    val report: TrackingHealth? = null,
    val unavailable: Boolean = false,
    val action: HealthAction = HealthAction.IDLE
)

@Composable
internal fun TrackingHealthContent(
    state: HealthState, close: () -> Unit, sync: () -> Unit, retry: () -> Unit, settings: (Boolean) -> Unit
) {
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.health_title), Modifier.weight(1f).semantics { heading() },
                style = type.headlineSmall, fontWeight = FontWeight.Bold)
            IconButton(onClick = close) { Icon(Icons.Outlined.Close, stringResource(R.string.button_close)) }
        }
        val report = state.report
        when {
            state.unavailable -> {
                Text(stringResource(R.string.health_unavailable), color = colors.error)
                OutlinedButton(onClick = retry) { Text(stringResource(R.string.update_retry)) }
            }
            report == null -> {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(R.string.health_loading))
            }
            else -> {
                HealthOverview(report)
                val busy = state.action == HealthAction.SYNCING
                if (report.status == HealthStatus.RESTRICTED) {
                    OutlinedButton(onClick = { settings(false) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.health_app_info))
                    }
                }
                Button(onClick = { if (report.access) sync() else settings(true) },
                    enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Icon(if (report.access) Icons.Outlined.Sync else Icons.Outlined.VerifiedUser, null)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(when {
                        busy -> R.string.health_syncing
                        report.access -> R.string.health_sync
                        else -> R.string.settings_access_open
                    }))
                }
                val feedback = when (state.action) {
                    HealthAction.SYNCED -> R.string.health_synced
                    HealthAction.INCOMPLETE -> R.string.health_partial
                    HealthAction.FAILED -> R.string.health_failed
                    HealthAction.NO_SETTINGS -> R.string.health_no_settings
                    else -> null
                }
                if (feedback != null) Text(stringResource(feedback), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = type.bodyMedium, color = if (state.action == HealthAction.SYNCED) colors.primary else colors.error)
                HistoryWeek(report.days)
                Text(stringResource(R.string.health_explain), style = type.bodySmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun HealthOverview(report: TrackingHealth) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val status = report.status
    val (title, detail) = when (status) {
        HealthStatus.CURRENT -> R.string.health_current to R.string.health_current_hint
        HealthStatus.ACCESS_OFF -> R.string.health_access to R.string.health_access_hint
        HealthStatus.RESTRICTED -> R.string.health_restricted to R.string.health_restricted_hint
        HealthStatus.UNSCHEDULED -> R.string.health_unscheduled to R.string.health_unscheduled_hint
        HealthStatus.UNKNOWN -> R.string.health_unknown to R.string.health_unknown_hint
        HealthStatus.RETRYING -> R.string.health_retrying to R.string.health_retry_hint
        HealthStatus.WAITING -> R.string.health_waiting to R.string.health_waiting_hint
        HealthStatus.DELAYED -> R.string.health_delayed to R.string.health_delayed_hint
        HealthStatus.INCOMPLETE -> R.string.health_incomplete to when {
            report.history.screenRead -> R.string.health_no_data
            report.history.networkRead -> R.string.health_no_screen
            else -> R.string.health_no_both
        }
    }
    val highlight = if (status == HealthStatus.ACCESS_OFF || status == HealthStatus.UNSCHEDULED) colors.error else colors.primary
    Surface(shape = MaterialTheme.shapes.extraLarge, color = highlight.copy(alpha = 0.08f), contentColor = colors.onSurface) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(when (status) {
                    HealthStatus.CURRENT -> Icons.Outlined.CheckCircle
                    HealthStatus.WAITING, HealthStatus.DELAYED, HealthStatus.RETRYING -> Icons.Outlined.Schedule
                    else -> Icons.Outlined.ErrorOutline
                }, null, tint = highlight)
                Text(stringResource(title), style = type.titleLarge, fontWeight = FontWeight.Bold)
            }
            Text(stringResource(detail), style = type.bodyMedium, color = colors.onSurfaceVariant)
            HorizontalDivider(color = colors.outlineVariant)
            DetailLine(R.string.settings_permission_usage, stringResource(
                if (report.access) R.string.health_allowed else R.string.health_off))
            if (report.history.failed) DetailLine(R.string.health_attempt, timestamp(report.history.attempted, report.now))
            DetailLine(R.string.health_last, timestamp(report.history.lastSuccess, report.now))
            DetailLine(R.string.health_last_background, timestamp(report.history.lastBackground, report.now))
            DetailLine(R.string.health_schedule, stringResource(when (report.schedule) {
                SyncSchedule.SCHEDULED -> R.string.health_scheduled
                SyncSchedule.RUNNING -> R.string.health_running
                SyncSchedule.RETRYING -> R.string.health_retry
                SyncSchedule.MISSING -> R.string.health_missing
                SyncSchedule.UNKNOWN -> R.string.health_cannot_check
            }))
        }
    }
}

@Composable
private fun timestamp(time: Long?, now: Long): String {
    if (time == null || time > now) return stringResource(R.string.health_none)
    val formatted = if (time >= DateTimeUtils.getStartOfDay(now)) DateTimeUtils.formatTime(time)
        else DateTimeUtils.formatDateTime(time)
    return stringResource(R.string.health_time, formatted)
}

@Composable
private fun DetailLine(label: Int, value: String) {
    val labelText = stringResource(label)
    val type = MaterialTheme.typography
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    if (LocalDensity.current.fontScale > 1.2f || value.length > 20) {
        Column {
            Text(labelText, style = type.bodySmall, color = color)
            Text(value, style = type.labelLarge)
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(labelText, Modifier.weight(1f), style = type.bodyMedium, color = color)
            Text(value, style = type.labelLarge)
        }
    }
}

private val HealthRecord?.statusLabel get() = (this?.status ?: RecordStatus.MISSING).label

private val RecordStatus.label get() = when (this) {
    RecordStatus.SAVED -> R.string.health_good
    RecordStatus.LIMITED -> R.string.health_limited
    RecordStatus.MISSING -> R.string.health_empty
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryWeek(days: List<HealthDay>) {
    if (days.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var selected by rememberSaveable(days.last().start) { mutableLongStateOf(days.last().start) }
    val current = days.find { it.start == selected } ?: days.last()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.health_days), Modifier.semantics { heading() }.alignByBaseline(),
                style = type.titleLarge)
            Text(stringResource(R.string.health_range), Modifier.alignByBaseline(), style = type.labelMedium,
                color = colors.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            Column(Modifier.padding(top = 8.dp, end = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("", style = type.labelLarge, maxLines = 1)
                Icon(Icons.Outlined.PhoneAndroid, stringResource(R.string.health_screen), Modifier.size(18.dp))
                Icon(Icons.Outlined.DataUsage, stringResource(R.string.health_data), Modifier.size(18.dp))
            }
            for (day in days) {
                val chosen = day.start == current.start
                val description = stringResource(R.string.health_day_desc, DateTimeUtils.formatDate(day.start),
                    stringResource(day.screen.statusLabel), stringResource(day.network.statusLabel))
                Column(Modifier.weight(1f).clip(MaterialTheme.shapes.large)
                    .background(if (chosen) colors.primaryContainer else Color.Transparent)
                    .selectable(chosen, role = Role.RadioButton) { selected = day.start }
                    .clearAndSetSemantics { contentDescription = description; this.selected = chosen }
                    .padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val ink = if (chosen) colors.onPrimaryContainer else colors.primary
                    Text(DateTimeUtils.toZonedDateTime(day.start).dayOfMonth.toString(), style = type.labelLarge,
                        color = if (chosen) ink else colors.onSurface)
                    RecordMark(day.screen?.status, ink)
                    RecordMark(day.network?.status, ink)
                }
            }
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (status in RecordStatus.entries) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    RecordMark(status, colors.primary)
                    Text(stringResource(status.label), style = type.labelMedium, color = colors.onSurfaceVariant)
                }
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
        Text(DateTimeUtils.formatDate(current.start), style = type.titleMedium)
        DetailLine(R.string.health_screen, amount(current.screen, DateTimeUtils::formatDuration))
        DetailLine(R.string.health_data, amount(current.network, DataSizeUtils::formatBytes))
    }
}

@Composable
private fun RecordMark(status: RecordStatus?, ink: Color) {
    Icon(when (status) {
        RecordStatus.SAVED -> Icons.Outlined.CheckCircle
        RecordStatus.LIMITED -> Icons.Outlined.Timelapse
        else -> Icons.Outlined.Remove
    }, null, Modifier.size(18.dp), tint = if (status == null || status == RecordStatus.MISSING) MaterialTheme.colorScheme.onSurfaceVariant else ink)
}

@Composable
private fun amount(record: HealthRecord?, format: (Long) -> String): String {
    val label = stringResource(record.statusLabel)
    return if (record == null) label else stringResource(R.string.health_amount, label, format(record.value))
}
