package io.yomzan.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.*

@Composable
internal fun RabbitHolePanel(state: LearningState, inspect: () -> Unit) {
    Text(stringResource(R.string.rabbit_intro, SESSION_LOOKBACK_DAYS),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val report = state.sessions
    when {
        state.reading -> {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(stringResource(R.string.rabbit_reading))
        }
        report != null -> RabbitHoleResults(report)
        else -> {
            if (state.unavailable) Text(stringResource(R.string.rabbit_unavailable),
                color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = inspect) {
                Text(stringResource(if (state.unavailable) R.string.update_retry else R.string.rabbit_inspect))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RabbitHoleResults(report: RabbitHoleReport) {
    if (report.days.isEmpty()) {
        Text(stringResource(R.string.rabbit_missing))
        return
    }
    var window by rememberSaveable { mutableStateOf(LongSessionWindow.TWENTY) }
    val ranked = remember(report, window) { report.ranked(window) }
    var expanded by remember(report, window) { mutableStateOf<String?>(null) }
    Text(stringResource(R.string.rabbit_coverage, report.count,
        report.days.joinToString { DateTimeUtils.formatShortDate(it) }),
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LongSessionWindow.entries.forEach { option ->
            FilterChip(selected = option == window, onClick = { window = option },
                label = { Text(stringResource(R.string.rabbit_minutes, option.minutes)) })
        }
    }
    Text(stringResource(R.string.rabbit_rule, MIN_STARTS, MIN_LONG_SESSIONS, window.minutes),
        style = MaterialTheme.typography.bodyMedium)
    if (ranked.isEmpty()) Text(stringResource(R.string.rabbit_empty))
    for ((app, long) in ranked) {
        key(app.pkg) {
            val open = app.pkg == expanded
            val description = stringResource(if (open) R.string.settings_expanded else R.string.settings_collapsed)
            val colors = MaterialTheme.colorScheme
            Surface(onClick = { expanded = if (open) null else app.pkg },
                modifier = Modifier.fillMaxWidth().semantics { stateDescription = description },
                shape = MaterialTheme.shapes.large,
                color = if (open) colors.secondaryContainer else colors.surfaceContainerHigh) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(report.labels[app.pkg] ?: app.pkg, style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.rabbit_fraction, long.size, app.sessions.size))
                        LinearProgressIndicator(progress = { long.size.toFloat() / app.sessions.size },
                            modifier = Modifier.fillMaxWidth())
                        Text(stringResource(R.string.rabbit_average, DateTimeUtils.formatDuration(app.average)),
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(if (open) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown, null)
                }
            }
            if (open) key(window) { SessionBrowser(long, report.labels) }
        }
    }
    Text(stringResource(R.string.rabbit_note, JOURNEY_GAP_SECONDS),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SessionBrowser(sessions: List<JourneySession>, labels: Map<String, String>) {
    var position by rememberSaveable { mutableIntStateOf(0) }
    val index = position.coerceIn(sessions.indices)
    val session = sessions[index]
    val start = session.stops.first().start
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.rabbit_session, index + 1, sessions.size,
            DateTimeUtils.formatShortDate(start), DateTimeUtils.formatTime(start),
            DateTimeUtils.formatDuration(session.active)), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { position = index - 1 }, enabled = index > 0) {
                Text(stringResource(R.string.rabbit_newer))
            }
            TextButton(onClick = { position = index + 1 }, enabled = index < sessions.lastIndex) {
                Text(stringResource(R.string.rabbit_older))
            }
        }
        session.stops.forEach { stop ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(DateTimeUtils.formatTime(stop.start), style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f)) {
                    Text(labels[stop.pkg] ?: stop.pkg, style = MaterialTheme.typography.bodyLarge)
                    Text(DateTimeUtils.formatDurationDetailed(stop.active), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
