package io.yomzan.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DataSizeUtils
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.*
import java.time.LocalDate
import kotlin.math.abs

private fun LocalDate.shortLabel() =
    DateTimeUtils.formatShortDate(atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli())

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HabitDriftPanel(trends: List<HabitDrift>, mobile: Boolean) {
    var night by rememberSaveable { mutableStateOf(false) }
    val selected = when {
        mobile -> DriftMetric.MOBILE
        night -> DriftMetric.NIGHT
        else -> DriftMetric.SCREEN
    }
    val trend = trends.firstOrNull { it.metric == selected } ?: return
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val format: (Long) -> String = if (mobile) DataSizeUtils::formatBytes else DateTimeUtils::formatDuration
    if (!mobile) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !night, onClick = { night = false },
                label = { Text(stringResource(R.string.drift_all_day)) })
            FilterChip(selected = night, onClick = { night = true },
                label = { Text(stringResource(R.string.drift_night)) })
        }
    } else {
        Text(stringResource(R.string.drift_mobile), style = type.bodyMedium)
    }
    if (selected == DriftMetric.NIGHT) {
        Text(stringResource(R.string.drift_night_hint), style = type.bodyMedium, color = colors.onSurfaceVariant)
    }
    val message = when (trend.direction) {
        DriftDirection.RISING -> stringResource(R.string.drift_up, format(trend.change))
        DriftDirection.FALLING -> stringResource(R.string.drift_down, format(abs(trend.change)))
        DriftDirection.MIXED -> stringResource(R.string.drift_mixed)
        DriftDirection.INSUFFICIENT -> stringResource(R.string.drift_wait, trend.readings, DRIFT_DAYS)
    }
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerHigh) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(message, style = type.titleMedium)
            if (trend.weeks.isNotEmpty()) {
                Text(stringResource(R.string.drift_chart), style = type.labelLarge, color = colors.onSurfaceVariant)
                val peak = trend.weeks.maxOf { it.median }.coerceAtLeast(1L)
                var expanded by rememberSaveable(selected, trend.weeks.first().start.toEpochDay()) {
                    mutableStateOf<Long?>(null)
                }
                Text(stringResource(R.string.drift_inspect), style = type.bodySmall)
                trend.weeks.forEach { week ->
                    val id = week.start.toEpochDay()
                    val open = expanded == id
                    val description = stringResource(if (open) R.string.settings_expanded else R.string.settings_collapsed)
                    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                        .clickable(role = Role.Button) { expanded = if (open) null else id }
                        .semantics { stateDescription = description }.heightIn(min = 48.dp).padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.drift_week, week.start.shortLabel(),
                            week.start.plusWeeks(1).minusDays(1).shortLabel(), format(week.median)),
                            style = type.bodyMedium)
                        LinearProgressIndicator(progress = { week.median.toFloat() / peak },
                            modifier = Modifier.fillMaxWidth(), color = colors.primary,
                            trackColor = colors.surfaceContainerHighest)
                    }
                    if (open) {
                        week.samples.forEach { (date, amount) ->
                            val exact = if (mobile) DataSizeUtils.formatBytesDetailed(amount)
                                else DateTimeUtils.formatDurationDetailed(amount)
                            Text(stringResource(R.string.drift_sample, DateTimeUtils.formatDate(
                                date.atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()), exact),
                                style = type.bodySmall)
                        }
                    }
                }
            }
            Text(stringResource(R.string.drift_coverage, trend.matched, MATCHED_WEEKDAYS),
                style = type.bodySmall, color = colors.onSurfaceVariant)
        }
    }
    var details by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { details = !details }) {
        Text(stringResource(if (details) R.string.intel_hide else R.string.drift_why))
    }
    if (details) {
        Text(stringResource(R.string.drift_method, DRIFT_PERCENT, format(selected.minimumChange)),
            style = type.bodyMedium, color = colors.onSurfaceVariant)
    }
}
