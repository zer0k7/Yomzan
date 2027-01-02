package io.yomzan.app.ui.datausage

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DataSizeUtils.formatBytes
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.*
import java.time.LocalDate

internal fun LocalDate.cycleLabel(): String =
    DateTimeUtils.formatDate(atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli())

@Composable
internal fun CycleForecastPanel(forecast: CycleForecast) {
    if (forecast.coverage == CycleCoverage.SPENT) return
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val plan = forecast.plan
    val renewal = plan.windowAt(forecast.asOf).end
    var expanded by rememberSaveable(renewal, plan.allowanceGb) { mutableStateOf(false) }
    var daily by rememberSaveable(renewal) { mutableStateOf(false) }
    Surface(Modifier.fillMaxWidth().padding(top = 12.dp), shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerHigh) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.cycle_title), Modifier.semantics { heading() },
                style = type.labelLarge, color = colors.primary)
            val total = forecast.projectedTotal
            val estimate = forecast.estimate
            if (total == null || estimate == null) {
                Text(if (forecast.coverage == CycleCoverage.INCOMPLETE) stringResource(R.string.cycle_gap)
                    else stringResource(R.string.cycle_learning, PersonalForecast.MIN_DAYS, PersonalForecast.WINDOW),
                    style = type.bodyMedium)
                return@Column
            }
            val deadline = forecast.exhaustion
            val headline = when {
                !plan.hasAllowance -> stringResource(R.string.cycle_unlimited, formatBytes(total))
                deadline != null -> stringResource(R.string.cycle_depleted, deadline.cycleLabel())
                else -> stringResource(R.string.cycle_surplus, formatBytes(plan.allowanceBytes - total))
            }
            Text(headline, style = type.titleLarge,
                color = if (deadline != null) colors.error else colors.onSurface)
            if (plan.hasAllowance) {
                Text(stringResource(R.string.cycle_projected, formatBytes(total), formatBytes(plan.allowanceBytes)),
                    style = type.bodyMedium)
                if (total > plan.allowanceBytes) {
                    Text(stringResource(R.string.cycle_reduce, formatBytes(total - plan.allowanceBytes)),
                        style = type.bodyMedium)
                }
            } else {
                Text(stringResource(R.string.cycle_no_cap, DateTimeUtils.formatDate(renewal)), style = type.bodyMedium)
            }
            TextButton(onClick = { expanded = !expanded }) {
                Text(stringResource(if (expanded) R.string.intel_hide else R.string.cycle_why))
            }
            if (expanded) {
                val method = when (estimate.method) {
                    ForecastMethod.AVERAGE -> R.string.cycle_average
                    ForecastMethod.RECENT -> R.string.cycle_recent
                    ForecastMethod.WEEKDAY -> R.string.cycle_weekday
                    ForecastMethod.ADAPTIVE -> R.string.cycle_adaptive
                }
                Text(stringResource(R.string.cycle_measured, formatBytes(forecast.used),
                    DateTimeUtils.formatDateTime(forecast.asOf)), style = type.bodyMedium)
                Text(stringResource(R.string.cycle_addition, formatBytes(total - forecast.used),
                    formatBytes(forecast.days.first().additionalBytes)), style = type.bodyMedium)
                Text(stringResource(method, estimate.observations), style = type.bodyMedium)
                Text(stringResource(R.string.cycle_limits), style = type.bodySmall, color = colors.onSurfaceVariant)
                TextButton(onClick = { daily = !daily }) {
                    Text(stringResource(if (daily) R.string.cycle_hide_days else R.string.cycle_days))
                }
                if (daily) {
                    Text(stringResource(R.string.cycle_days_hint), style = type.labelMedium)
                    forecast.days.forEach { day ->
                        Text(stringResource(R.string.cycle_row, day.date.cycleLabel(),
                            formatBytes(day.additionalBytes), formatBytes(day.cycleBytes)),
                            color = if (day.date == deadline) colors.error else colors.onSurface,
                            style = type.bodyMedium)
                    }
                }
            }
        }
    }
}
