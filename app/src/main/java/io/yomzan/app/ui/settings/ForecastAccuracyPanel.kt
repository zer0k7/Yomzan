package io.yomzan.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DataSizeUtils
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.data.repository.MetricReport
import io.yomzan.app.data.repository.REVIEW_WEEK
import io.yomzan.app.data.repository.accuracy
import io.yomzan.app.domain.model.PersonalForecast

private const val SECOND_MS = 1_000L

@Composable
internal fun ForecastAccuracyPanel(report: MetricReport, mobile: Boolean, target: Long) {
    var range by rememberSaveable(mobile) { mutableIntStateOf(PersonalForecast.REVIEW) }
    var expanded by rememberSaveable(mobile) { mutableStateOf(false) }
    val review = remember(report, target, range) { report.accuracy(target, range) }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val subsecond = stringResource(R.string.intel_subsecond)
    fun format(value: Long) = when {
        mobile -> DataSizeUtils.formatBytes(value)
        value in 1L until SECOND_MS -> subsecond
        else -> DateTimeUtils.formatDurationDetailed(value)
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.intel_history), Modifier.semantics { heading() }, style = type.titleMedium)
        review.pending?.let {
            Text(stringResource(R.string.intel_today_pending, format(it.forecast.predicted)),
                style = type.bodyMedium, color = colors.onSurfaceVariant)
        }
        if (report.history.isEmpty()) {
            Text(stringResource(R.string.intel_pending))
            return@Column
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (days in listOf(REVIEW_WEEK, PersonalForecast.REVIEW)) {
                FilterChip(selected = range == days, onClick = { range = days },
                    label = { Text(stringResource(R.string.intel_range, days)) })
            }
        }
        if (review.days.isEmpty()) {
            Text(stringResource(R.string.intel_pending))
            return@Column
        }
        Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (review.meanError != null) {
                    Text(stringResource(R.string.intel_error), style = type.labelLarge)
                    Text(format(review.meanError), style = type.headlineMedium, color = colors.primary)
                    Text(stringResource(R.string.intel_direction, review.over, review.under, review.exact),
                        style = type.bodyMedium)
                } else Text(stringResource(R.string.intel_unscored))
                Text(stringResource(R.string.intel_scored, review.completed, review.days.size),
                    style = type.bodySmall, color = colors.onSurfaceVariant)
            }
        }
        TextButton(onClick = { expanded = !expanded }) {
            Text(stringResource(if (expanded) R.string.intel_hide else R.string.intel_history_open))
        }
        if (expanded) review.days.forEach { result ->
            val row = result.forecast
            val actual = result.actual
            HorizontalDivider()
            Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(DateTimeUtils.formatShortDate(row.target), style = type.titleSmall)
                ReadingBar(stringResource(R.string.intel_predicted_value, format(row.predicted)),
                    row.predicted, review.peak, colors.secondary)
                if (actual == null) {
                    Text(stringResource(R.string.intel_missing_actual), color = colors.onSurfaceVariant)
                } else {
                    ReadingBar(stringResource(R.string.intel_actual_value, format(actual)),
                        actual, review.peak, colors.primary)
                    val gap = format(requireNotNull(result.error))
                    Text(when {
                        row.predicted > actual -> stringResource(R.string.intel_over, gap)
                        row.predicted < actual -> stringResource(R.string.intel_under, gap)
                        else -> stringResource(R.string.intel_exact)
                    }, style = type.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun ReadingBar(label: String, value: Long, peak: Long, color: Color) {
    Text(label, style = MaterialTheme.typography.bodyMedium)
    Box(Modifier.fillMaxWidth().height(6.dp).clip(MaterialTheme.shapes.small)
        .background(MaterialTheme.colorScheme.surfaceVariant)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth((value.toFloat() / peak).coerceIn(0f, 1f))
            .background(color))
    }
}
