package io.yomzan.app.ui.report

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.*
import io.yomzan.app.ui.components.YomzanCard
import kotlin.math.abs
import kotlin.math.roundToInt

private const val VISIBLE_CATEGORIES = 3
private const val VISIBLE_CHANGES = 5

@Composable
internal fun categoryName(category: AppCategory) = stringResource(when (category) {
    AppCategory.ALL -> R.string.category_all
    AppCategory.SOCIAL -> R.string.category_social
    AppCategory.ENTERTAINMENT -> R.string.category_entertainment
    AppCategory.PRODUCTIVITY -> R.string.category_productivity
    AppCategory.GAMING, AppCategory.GAMES -> R.string.category_games
    AppCategory.COMMUNICATION -> R.string.category_name_communication
    AppCategory.UTILITIES -> R.string.category_utilities
    AppCategory.SYSTEM -> R.string.category_system
    AppCategory.EDUCATION -> R.string.analytics_education
    AppCategory.NEWS -> R.string.analytics_news
    AppCategory.REMOVED -> R.string.category_removed
    AppCategory.OTHER -> R.string.category_other
})

@Composable
private fun value(metric: ReportMetric, amount: Long) = when (metric) {
    ReportMetric.TIME -> DateTimeUtils.formatDuration(amount)
    ReportMetric.LAUNCHES -> stringResource(R.string.analytics_count, amount)
}

@Composable
private fun delta(metric: ReportMetric, amount: Long): String {
    if (amount == 0L) return stringResource(R.string.analytics_same)
    return stringResource(if (amount > 0) R.string.analytics_up else R.string.analytics_down, value(metric, abs(amount)))
}

private fun ColorScheme.segment(index: Int): Color = when (index) {
    0 -> primary
    1 -> tertiary
    2 -> lerp(onSurfaceVariant, surface, 0.25f)
    else -> lerp(primary, surface, 0.35f + 0.04f * index)
}

@Composable
private fun MetricButton(
    metric: ReportMetric,
    data: ReportAnalysis,
    onMetric: (ReportMetric) -> Unit,
    modifier: Modifier,
    stacked: Boolean
) {
    val selected = data.metric == metric
    val time = metric == ReportMetric.TIME
    val colors = MaterialTheme.colorScheme
    val label = stringResource(if (time) R.string.timeline_time else R.string.report_launches)
    val amount = value(metric, if (time) data.totalTime else data.launches)
    val button = modifier.clip(MaterialTheme.shapes.large)
        .then(if (selected) Modifier.background(colors.primaryContainer) else Modifier)
        .selectable(selected, role = Role.Tab) { onMetric(metric) }
        .padding(horizontal = 12.dp, vertical = 10.dp)
    if (stacked) {
        Row(button, verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            Text(amount, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
    } else {
        Column(button) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            Text(amount, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun CategorySummary(data: ReportAnalysis, onMetric: (ReportMetric) -> Unit, onCategory: (AppCategory) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val groups = data.categories
    val total = groups.sumOf { it.second }.coerceAtLeast(1L)
    var expanded by rememberSaveable { mutableStateOf(false) }
    val filtered = data.snapshot.filter.selectedCategory != AppCategory.ALL
    YomzanCard(Modifier.fillMaxWidth(), cornerRadius = 24.dp, elevation = 0.dp) {
        Column {
            BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
                val stacked = maxWidth < 245.dp * LocalDensity.current.fontScale
                if (stacked) {
                    Column {
                        ReportMetric.entries.forEach { MetricButton(it, data, onMetric, Modifier.fillMaxWidth(), true) }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReportMetric.entries.forEach { MetricButton(it, data, onMetric, Modifier.weight(1f), false) }
                    }
                }
            }
            if (data.recordedDays < data.selection.days) {
                Text(stringResource(R.string.analytics_coverage, data.recordedDays, data.selection.days),
                    Modifier.padding(top = 10.dp), style = type.bodyMedium, color = colors.onSurfaceVariant)
            }
            if (!filtered && groups.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth().height(14.dp).clip(CircleShape),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    groups.forEachIndexed { index, group ->
                        Box(Modifier.weight(group.second.toFloat() / total).fillMaxHeight().background(colors.segment(index)))
                    }
                }
                Spacer(Modifier.height(8.dp))
                val collapsible = groups.size > VISIBLE_CATEGORIES + 1
                val legend = if (expanded || !collapsible) groups else groups.take(VISIBLE_CATEGORIES)
                legend.forEachIndexed { index, (category, amount) ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium)
                        .clickable(role = Role.Button) { onCategory(category) },
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(colors.segment(index), CircleShape))
                        val share = stringResource(R.string.analytics_share, (100.0 * amount / total).roundToInt())
                        if (LocalDensity.current.fontScale > 1.2f) {
                            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                                Text(categoryName(category), style = type.titleMedium)
                                Text(stringResource(R.string.analytics_session, value(data.metric, amount), share),
                                    style = type.bodyMedium, color = colors.onSurfaceVariant)
                            }
                        } else {
                            Text(categoryName(category), Modifier.weight(1f), style = type.titleMedium)
                            Text(share, style = type.bodyMedium, color = colors.onSurfaceVariant)
                            Text(value(data.metric, amount), style = type.titleMedium)
                        }
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null,
                            Modifier.size(16.dp), tint = colors.onSurfaceVariant)
                    }
                }
                if (collapsible) {
                    TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (expanded) stringResource(R.string.analytics_less)
                            else stringResource(R.string.analytics_more, groups.size))
                    }
                }
            }
        }
    }
}

@Composable
internal fun ChangeSummary(data: ReportAnalysis, onApp: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val selection = data.selection
    if (data.matchedDays == 0) {
        val label = stringResource(R.string.analytics_no_baseline, selection.previous.label)
        val frequent = data.snapshot.apps.maxByOrNull { it.launchCount }?.takeIf { it.launchCount > 0 }
        if (frequent != null) {
            YomzanCard(Modifier.fillMaxWidth(), elevation = 0.dp, onClick = { onApp(frequent.packageName) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.analytics_frequent, frequent.appLabel), style = type.titleMedium)
                        val launches = if (frequent.launchCount == 1) stringResource(R.string.analytics_launch_single)
                            else stringResource(R.string.analytics_launch_count, frequent.launchCount)
                        Text(stringResource(R.string.analytics_frequency, launches,
                            DateTimeUtils.formatDuration(frequent.avgSessionDurationMillis)),
                            style = type.bodyMedium, color = colors.onSurfaceVariant)
                    }
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null)
                }
            }
        }
        if (selection.period != ReportPeriod.TODAY) {
            Text(label, Modifier.padding(horizontal = 4.dp), style = type.bodyMedium, color = colors.onSurfaceVariant)
        }
        return
    }
    var expanded by rememberSaveable { mutableStateOf(false) }
    YomzanCard(Modifier.fillMaxWidth(), cornerRadius = 20.dp, elevation = 0.dp) {
        Column {
            val description = stringResource(if (expanded) R.string.analytics_collapse else R.string.analytics_expand)
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium)
                .clickable(enabled = data.changes.isNotEmpty(), role = Role.Button, onClickLabel = description) {
                    expanded = !expanded
                }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.analytics_change), style = type.titleLarge)
                    Text(stringResource(R.string.analytics_baseline, selection.previous.label),
                        style = type.bodyMedium, color = colors.onSurfaceVariant)
                }
                Text(delta(data.metric, data.difference), style = type.titleLarge, fontWeight = FontWeight.Bold)
                if (data.changes.isNotEmpty()) {
                    Icon(if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                        null, Modifier.size(20.dp))
                }
            }
            if (data.matchedDays.toLong() != selection.days) {
                Text(stringResource(R.string.analytics_matched, data.matchedDays, selection.days),
                    Modifier.padding(top = 6.dp), style = type.bodyMedium, color = colors.onSurfaceVariant)
            }
            if (expanded) {
                if (data.changes.size > VISIBLE_CHANGES) {
                    Text(stringResource(R.string.analytics_largest, VISIBLE_CHANGES), Modifier.padding(top = 12.dp),
                        style = type.labelMedium, color = colors.onSurfaceVariant)
                }
                data.changes.take(VISIBLE_CHANGES).forEach { change ->
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(change.app.appLabel, style = type.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(stringResource(R.string.analytics_from_to, value(data.metric, change.before),
                                value(data.metric, change.after)), style = type.bodyMedium, color = colors.onSurfaceVariant)
                        }
                        Text(delta(data.metric, change.difference), style = type.titleMedium)
                    }
                }
            }
        }
    }
}

@Composable
internal fun DailyFacts(facts: HabitInsights) {
    val first = facts.firstUnlockEpochMillis
    val session = facts.longestSession
    val streak = facts.disciplineStreaks
    if (first == null && session == null && streak == null) return
    YomzanCard(Modifier.fillMaxWidth(), elevation = 0.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.analytics_daily), style = MaterialTheme.typography.titleLarge)
            if (first != null) Fact(R.string.analytics_first_unlock, DateTimeUtils.formatTime(first))
            if (session != null) Fact(R.string.analytics_longest, stringResource(R.string.analytics_session,
                session.appLabel, DateTimeUtils.formatDuration(session.durationMillis)))
            if (streak != null) Fact(R.string.analytics_goal_days, stringResource(R.string.analytics_count, streak.goalsMetLastWeek))
        }
    }
}

@Composable
private fun Fact(label: Int, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium)
    }
}
