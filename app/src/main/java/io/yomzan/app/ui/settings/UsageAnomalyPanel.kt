package io.yomzan.app.ui.settings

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
import io.yomzan.app.core.util.DataSizeUtils
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.*
import java.time.LocalDate

private fun LocalDate.displayDate() =
    DateTimeUtils.formatDate(atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli())

@Composable
internal fun UsageAnomalyPanel(report: UsageAnomalies) {
    val type = MaterialTheme.typography
    var rules by rememberSaveable { mutableStateOf(false) }
    Text(stringResource(R.string.anomaly_date, report.date.displayDate()), style = type.headlineSmall)
    Text(stringResource(R.string.anomaly_intro), style = type.bodyMedium)
    TextButton(onClick = { rules = !rules }) {
        Text(stringResource(if (rules) R.string.intel_hide else R.string.anomaly_rules))
    }
    if (rules) Text(stringResource(R.string.anomaly_explain), style = type.bodyMedium)
    report.totals.forEach { ComparisonCard(it) }
    Text(stringResource(R.string.anomaly_apps), Modifier.semantics { heading() }, style = type.titleMedium)
    when {
        !report.appsVerified -> Text(stringResource(R.string.anomaly_missing))
        report.appDays < REQUIRED_MATCHES -> Text(stringResource(R.string.anomaly_wait,
            report.appDays, REQUIRED_MATCHES))
        report.apps.isEmpty() -> Text(stringResource(R.string.anomaly_no_apps, report.appDays))
        else -> report.apps.forEach { ComparisonCard(it) }
    }
}

@Composable
private fun ComparisonCard(item: UsageComparison) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var expanded by rememberSaveable(item) { mutableStateOf(false) }
    val label = when (item.metric) {
        AnomalyMetric.SCREEN -> stringResource(R.string.comparison_screen_time)
        AnomalyMetric.MOBILE -> stringResource(R.string.intel_mobile)
        AnomalyMetric.APP -> requireNotNull(item.app).let {
            if (it.removed) stringResource(R.string.anomaly_removed, it.label) else it.label
        }
    }
    fun format(value: Long) = if (item.metric == AnomalyMetric.MOBILE)
        DataSizeUtils.formatBytes(value) else DateTimeUtils.formatDurationDetailed(value)
    Surface(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth(),
        color = if (item.unusual) colors.primaryContainer else colors.surfaceContainerHigh) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, Modifier.semantics { heading() }, style = type.titleMedium)
            val actual = item.actual
            if (actual == null) {
                Text(stringResource(R.string.anomaly_missing))
                return@Column
            }
            Text(format(actual), style = type.headlineSmall)
            val median = item.median
            if (median == null) {
                Text(stringResource(R.string.anomaly_wait, item.prior.size, REQUIRED_MATCHES))
                return@Column
            }
            Text(if (item.unusual) stringResource(R.string.anomaly_above, format(requireNotNull(item.excess)))
                else stringResource(R.string.anomaly_normal), style = type.titleSmall)
            Text(stringResource(R.string.anomaly_typical, format(median), item.prior.size),
                style = type.bodyMedium)
            TextButton(onClick = { expanded = !expanded },
                colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current)) {
                Text(stringResource(if (expanded) R.string.intel_hide else R.string.anomaly_evidence))
            }
            if (expanded) item.prior.forEach { (date, value) ->
                Text(stringResource(R.string.anomaly_sample, date.displayDate(), format(value)),
                    style = type.bodyMedium)
            }
        }
    }
}
