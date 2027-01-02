package io.yomzan.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DataSizeUtils
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.data.local.dao.ForecastRow
import io.yomzan.app.data.repository.*
import io.yomzan.app.domain.model.ForecastMethod
import io.yomzan.app.domain.model.PersonalForecast
import kotlin.math.abs

@Composable
internal fun LearningControls(state: LearningState, action: (LearningAction) -> Unit) {
    val report = state.report ?: return
    val colors = MaterialTheme.colorScheme
    var confirm by remember(report.enabled) { mutableStateOf(false) }
    if (report.enabled == false) {
        Text(stringResource(R.string.intel_paused), style = MaterialTheme.typography.titleMedium)
    }
    Text(stringResource(R.string.intel_privacy), style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurfaceVariant)
    val enabled = report.enabled == true
    Button(onClick = { action(if (enabled) LearningAction.PAUSE else LearningAction.ENABLE) },
        enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(when (report.enabled) {
            true -> R.string.intel_pause
            false -> R.string.intel_resume
            null -> R.string.intel_enable
        }))
    }
    if (report.enabled != null) {
        if (confirm) {
            Text(stringResource(R.string.intel_confirm))
            OutlinedButton(onClick = { confirm = false }, enabled = !state.busy) {
                Text(stringResource(R.string.button_cancel))
            }
        }
        TextButton(onClick = {
            if (confirm) {
                confirm = false
                action(LearningAction.DELETE)
            } else confirm = true
        }, enabled = !state.busy) {
            Text(stringResource(if (confirm) R.string.intel_delete_now else R.string.intel_delete),
                color = colors.error)
        }
    }
}

@Composable
internal fun ForecastPanel(report: MetricReport, mobile: Boolean, target: Long) {
    val format: (Long) -> String = if (mobile) DataSizeUtils::formatBytes else DateTimeUtils::formatDuration
    val colors = MaterialTheme.colorScheme
    val next = report.tomorrow
    var expanded by rememberSaveable { mutableStateOf(false) }
    Surface(color = colors.primaryContainer, contentColor = colors.onPrimaryContainer,
        shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.intel_target, DateTimeUtils.formatDate(target)),
                style = MaterialTheme.typography.labelLarge)
            if (next == null) {
                Text(stringResource(R.string.intel_learning), style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.intel_wait, report.completeDays, PersonalForecast.WINDOW,
                    PersonalForecast.MIN_DAYS))
                if (!report.yesterdayReady) Text(stringResource(R.string.intel_missing))
            } else {
                if (next.method == ForecastMethod.ADAPTIVE.name) {
                    Text(stringResource(R.string.intel_shift_detected), style = MaterialTheme.typography.titleSmall)
                }
                Text(format(next.predicted), style = MaterialTheme.typography.displaySmall)
                Text(stringResource(R.string.intel_basis, next.observations, DateTimeUtils.formatTime(next.created)))
            }
        }
    }
    if (next != null) {
        TextButton(onClick = { expanded = !expanded }) {
            Text(stringResource(if (expanded) R.string.intel_hide else R.string.intel_why))
        }
        if (expanded) Calculation(next, format)
    }
    ForecastAccuracyPanel(report, mobile, target)
}

@Composable
private fun Calculation(row: ForecastRow, format: (Long) -> String) {
    Text(stringResource(when (ForecastMethod.valueOf(row.method)) {
        ForecastMethod.AVERAGE -> R.string.intel_average
        ForecastMethod.RECENT -> R.string.intel_recent
        ForecastMethod.WEEKDAY -> R.string.intel_weekday
        ForecastMethod.ADAPTIVE -> R.string.intel_adaptive
    }))
    val error = row.validationError
    val baseline = row.baselineError
    if (error != null && baseline != null) {
        Text(stringResource(R.string.intel_validation, row.comparisons, format(error), format(baseline)))
    } else Text(stringResource(R.string.intel_early))
}

@Composable
internal fun ShiftPanel(report: IntelligenceReport) {
    val shift = report.shift
    if (shift == null) {
        Text(stringResource(R.string.intel_shift_wait, report.pairedDays))
        return
    }
    Text(stringResource(R.string.intel_shift_period))
    Text(stringResource(R.string.intel_less, shift.decrease.label,
        DateTimeUtils.formatDuration(abs(shift.decrease.millis))))
    Text(stringResource(R.string.intel_more, shift.increase.label,
        DateTimeUtils.formatDuration(shift.increase.millis)))
    val net = when {
        shift.net < 0 -> R.string.intel_net_less
        shift.net > 0 -> R.string.intel_net_more
        else -> R.string.intel_net_same
    }
    Text(if (shift.net == 0L) stringResource(net) else stringResource(net, DateTimeUtils.formatDuration(abs(shift.net))),
        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.intel_shift_note), style = MaterialTheme.typography.bodySmall)
}
