package io.yomzan.app.ui.report

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DataSizeUtils.formatBytes
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

internal data class ReviewState(val week: ReviewWeek, val review: WeeklyReview? = null, val failed: Boolean = false)
private val dayLabel = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)

@Composable
internal fun WeeklyEntry(open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = open, shape = MaterialTheme.shapes.large,
        contentColor = colors.onSurface, color = colors.primary.copy(alpha = 0.09f)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.DateRange, null, tint = colors.primary)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.weekly_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.weekly_caption), style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null)
        }
    }
}

@Composable
internal fun WeeklyContent(
    state: ReviewState?, today: LocalDate, move: (ReviewWeek) -> Unit, retry: () -> Unit, close: () -> Unit,
    export: (ReportSnapshot.History) -> Unit, openDay: (LocalDate) -> Unit
) {
    val week = state?.week ?: ReviewWeek(today)
    val report = state?.review
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    var selected by rememberSaveable(week.end) { mutableStateOf<Long?>(null) }
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.weekly_title), Modifier.weight(1f).semantics { heading() },
                style = type.headlineSmall, fontWeight = FontWeight.Bold)
            IconButton(onClick = close) { Icon(Icons.Outlined.Close, stringResource(R.string.button_close)) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { move(week.previous()) }) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.data_previous))
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(week.window.label, style = type.titleMedium)
            }
            IconButton(onClick = { move(week.next(today)) }, enabled = week.end < today) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.data_next))
            }
        }
        key(week.end) {
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false),
                contentPadding = PaddingValues(top = 10.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state?.failed == true) {
                    item { Text(stringResource(R.string.timeline_load_error)) }
                    item { Button(onClick = retry) { Text(stringResource(R.string.update_retry)) } }
                    return@LazyColumn
                }
                if (report == null) {
                    item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    return@LazyColumn
                }
                if (report.empty) {
                    item { Text(stringResource(R.string.weekly_empty), Modifier.padding(vertical = 24.dp)) }
                    return@LazyColumn
                }
                item {
                    Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.primary.copy(alpha = 0.09f),
                        contentColor = colors.onSurface) {
                        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Metric(R.string.comparison_screen_time, report.screen, DateTimeUtils::formatDuration)
                            HorizontalDivider()
                            Metric(R.string.network_mobile, report.mobile, ::formatBytes)
                            HorizontalDivider()
                            Metric(R.string.data_filter_wifi, report.wifi, ::formatBytes)
                        }
                    }
                }
                item { Text(stringResource(R.string.weekly_notes), style = type.bodySmall, color = colors.onSurfaceVariant) }
                item {
                    OutlinedButton(onClick = { export(ReportSnapshot.History(week.window)) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.FileDownload, null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.weekly_export))
                    }
                }
                item {
                    Text(stringResource(R.string.weekly_daily), style = type.titleLarge)
                    report.busiest?.let {
                        Text(stringResource(R.string.weekly_peak, it.format(dayLabel)), style = type.bodyMedium,
                            color = colors.onSurfaceVariant)
                    }
                }
                items(week.dates, key = { it.toEpochDay() }) { date ->
                    val day = report.days.getValue(date)
                    val open = selected == date.toEpochDay()
                    val missing = stringResource(R.string.analytics_unavailable)
                    val disclosure = stringResource(if (open) R.string.settings_expanded else R.string.settings_collapsed)
                    Column {
                        Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                            .clickable(enabled = day.screen != null, role = Role.Button) {
                                selected = if (open) null else date.toEpochDay()
                            }.semantics { if (day.screen != null) stateDescription = disclosure }
                            .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(stringResource(R.string.weekly_row, date.format(dayLabel),
                                    day.screen?.let(DateTimeUtils::formatDuration) ?: missing), style = type.titleMedium)
                                Text(stringResource(R.string.weekly_values, day.mobile?.let(::formatBytes) ?: missing,
                                    day.wifi?.let(::formatBytes) ?: missing), style = type.bodyMedium, color = colors.onSurfaceVariant)
                                if (day.screen != null && report.busiest != null) {
                                    val max = requireNotNull(report.days.getValue(report.busiest).screen)
                                    Box(Modifier.fillMaxWidth().height(5.dp).clip(MaterialTheme.shapes.small)
                                        .background(colors.surfaceContainerHigh)) {
                                        Box(Modifier.fillMaxHeight().fillMaxWidth(day.screen.toFloat() / max)
                                            .background(colors.primary))
                                    }
                                }
                            }
                            if (day.screen != null) Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
                        }
                        if (open && day.screen != null) {
                            day.topApp?.let { Text(stringResource(R.string.weekly_app, it), style = type.bodyMedium) }
                            day.launches?.let { Text(stringResource(R.string.weekly_launches, it), style = type.bodyMedium) }
                            TextButton(onClick = { openDay(date) }) { Text(stringResource(R.string.weekly_open)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Metric(label: Int, metric: WeekMetric, format: (Long) -> String) {
    val type = MaterialTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(label), style = type.labelLarge)
        Text(metric.total?.let(format) ?: stringResource(R.string.analytics_unavailable),
            style = type.headlineMedium, fontWeight = FontWeight.Bold)
        if (metric.recorded < WEEK_DAYS) Text(stringResource(R.string.analytics_coverage, metric.recorded, WEEK_DAYS),
            style = type.bodySmall)
        if (metric.total == null) return@Column
        val delta = metric.change
        if (delta == null) Text(stringResource(R.string.weekly_unpaired), style = type.bodySmall)
        else {
            val change = if (delta == 0L) stringResource(R.string.analytics_same)
                else stringResource(if (delta > 0) R.string.analytics_up else R.string.analytics_down, format(abs(delta)))
            Text(stringResource(R.string.weekly_change, change, metric.pairs), style = type.bodyMedium)
        }
        metric.goal?.let {
            Text(stringResource(R.string.weekly_goal, format(it), metric.met, metric.recorded), style = type.bodySmall)
        }
    }
}
