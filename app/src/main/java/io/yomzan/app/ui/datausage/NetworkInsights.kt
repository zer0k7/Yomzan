package io.yomzan.app.ui.datausage

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DataSizeUtils.formatBytes
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.*
import io.yomzan.app.ui.components.YomzanCard
import io.yomzan.app.ui.report.categoryName

@Composable
internal fun BudgetCard(budget: MobileBudget, cycle: Boolean, edit: () -> Unit, forecast: CycleForecast? = null) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var planning by rememberSaveable(budget.window.start) { mutableStateOf(false) }
    val used = stringResource(R.string.network_budget_detail, formatBytes(budget.used), formatBytes(budget.allowance))
    val remaining = when {
        budget.overage > 0 -> stringResource(R.string.billing_over, formatBytes(budget.overage))
        budget.remaining == 0L -> stringResource(R.string.billing_spent)
        budget.active -> stringResource(R.string.billing_left, formatBytes(budget.remaining))
        else -> stringResource(R.string.billing_unused, formatBytes(budget.remaining))
    }
    YomzanCard(Modifier.fillMaxWidth(), cornerRadius = 20.dp, elevation = 0.dp) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(if (cycle) R.string.network_budget_cycle else R.string.network_budget_day),
                    Modifier.weight(1f), style = type.titleMedium, color = colors.onSurfaceVariant)
                if (cycle) TextButton(onClick = edit) { Text(stringResource(R.string.billing_edit)) }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(remaining, Modifier.weight(1f), style = if (cycle) type.displaySmall else type.titleLarge)
                Text(stringResource(R.string.network_budget_pct, budget.percent), style = type.bodyMedium)
            }
            LinearProgressIndicator(progress = { budget.progress },
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).height(8.dp),
                color = if (budget.overage > 0) colors.error else colors.primary,
                trackColor = colors.surfaceVariant, strokeCap = StrokeCap.Round)
            Text(used, style = type.bodyMedium, color = colors.onSurfaceVariant)
            if (cycle && budget.active) {
                Spacer(Modifier.height(6.dp))
                if (budget.remaining > 0L) {
                    Text(stringResource(R.string.network_daily_share, formatBytes(budget.dailyShare),
                        DateTimeUtils.formatShortDate(budget.window.end - 1)), style = type.titleMedium)
                }
                Text(stringResource(R.string.billing_renews, DateTimeUtils.formatDate(budget.window.end)),
                    style = type.bodyMedium, color = colors.onSurfaceVariant)
                if (forecast != null) CycleForecastPanel(forecast)
                else budget.projectedExhaustion?.let {
                    Text(stringResource(R.string.billing_estimate, DateTimeUtils.formatDateTime(it)),
                        Modifier.padding(top = 6.dp), style = type.bodyMedium, color = colors.error)
                }
                if (budget.remaining > 0) {
                    TextButton(onClick = { planning = !planning }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(if (planning) R.string.network_close_download else R.string.network_try_download))
                        Icon(if (planning) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown, null)
                    }
                    if (planning) DownloadPlanner(budget, forecast)
                }
            }
        }
    }
}

@Composable
private fun DownloadPlanner(budget: MobileBudget, forecast: CycleForecast?) {
    var input by rememberSaveable { mutableStateOf("") }
    var gb by rememberSaveable { mutableStateOf(true) }
    val estimate = budget.afterDownload(input, gb)
    val colors = MaterialTheme.colorScheme
    val error = input.isNotBlank() && estimate == null
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(input, { input = it }, Modifier.fillMaxWidth(), singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            shape = MaterialTheme.shapes.large, isError = error,
            label = { Text(stringResource(R.string.network_file)) },
            suffix = { Text(stringResource(if (gb) R.string.network_gb else R.string.settings_mb)) })
        NetworkTabs(listOf(false, true), gb,
            { stringResource(if (it) R.string.network_gb else R.string.settings_mb) }) { gb = it }
        if (error) Text(stringResource(R.string.network_size_invalid), style = MaterialTheme.typography.bodyMedium, color = colors.error)
        if (estimate != null) {
            val result = when {
                estimate.excess > 0 -> stringResource(R.string.network_too_big, formatBytes(estimate.excess))
                estimate.remaining == 0L -> stringResource(R.string.network_after_zero)
                else -> stringResource(R.string.network_after, formatBytes(estimate.remaining), formatBytes(estimate.dailyShare))
            }
            Text(result, style = MaterialTheme.typography.titleMedium,
                color = if (estimate.excess > 0L) colors.error else colors.onSurface)
            if (forecast?.coverage == CycleCoverage.READY && estimate.excess == 0L && estimate.remaining > 0L) {
                val date = forecast.exhaustionAfter(budget.remaining - estimate.remaining)
                Text(if (date == null) stringResource(R.string.cycle_download_safe)
                    else stringResource(R.string.cycle_download_date, date.cycleLabel()),
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
        Text(stringResource(R.string.network_preview), style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant)
    }
}

@Composable
internal fun NetworkInsights(summary: DailyDataUsageSummary, onApp: (String) -> Unit) {
    val preferred = remember(summary) {
        summary.appUsageList.filter { it.isWifiPreferred && it.mobileTotalBytes > 0L && !it.isRemoved }
            .sortedByDescending { it.mobileTotalBytes }
    }
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    if (preferred.isNotEmpty()) {
        InsightGroup(stringResource(R.string.network_watch),
            stringResource(R.string.network_watch_used, formatBytes(preferred.sumOf { it.mobileTotalBytes }))) {
            Text(stringResource(R.string.network_watch_explain), style = type.bodyMedium, color = colors.onSurfaceVariant)
            preferred.forEach { app ->
                InsightLine(app.appLabel, app.mobileTotalBytes, Modifier.clickable(role = Role.Button) { onApp(app.packageName) })
            }
        }
    }
    if (summary.sleepDataLeaks.isNotEmpty() || summary.categoryShares.any { it.category != AppCategory.OTHER }) {
        InsightGroup(stringResource(R.string.network_extra), null) {
            if (summary.sleepDataLeaks.isNotEmpty()) {
                InsightLine(stringResource(R.string.network_overnight), summary.totalSleepBytes)
                summary.sleepDataLeaks.forEach { InsightLine(it.app.appLabel, it.sleepBytes) }
            }
            if (summary.categoryShares.isNotEmpty()) {
                Text(stringResource(R.string.network_traffic), style = type.titleMedium)
                summary.categoryShares.forEach { InsightLine(categoryName(it.category), it.totalBytes) }
            }
        }
    }
}

@Composable
private fun InsightGroup(title: String, subtitle: String?, body: @Composable () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    YomzanCard(Modifier.fillMaxWidth(), elevation = 0.dp) {
        Column {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium)
                .clickable(role = Role.Button) { expanded = !expanded }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown, null)
            }
            if (expanded) body()
        }
    }
}

@Composable
private fun InsightLine(label: String, bytes: Long, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(formatBytes(bytes), style = MaterialTheme.typography.titleMedium)
    }
}
