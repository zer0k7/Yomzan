package io.yomzan.app.ui.datausage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DataSizeUtils.formatBytes
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.MobileBudget
import io.yomzan.app.ui.components.YomzanCard

@Composable
fun DataDepletionForecastCard(budget: MobileBudget, isCycle: Boolean) {
    val colors = MaterialTheme.colorScheme
    val accent = if (budget.remaining == 0L) colors.error else colors.primary
    YomzanCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(if (isCycle) R.string.billing_usage else R.string.billing_daily_usage),
                style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant
            )
            val headline = when {
                budget.overage > 0 -> stringResource(R.string.billing_over, formatBytes(budget.overage))
                budget.remaining == 0L -> stringResource(R.string.billing_spent)
                budget.active -> stringResource(R.string.billing_left, formatBytes(budget.remaining))
                else -> stringResource(R.string.billing_unused, formatBytes(budget.remaining))
            }
            Text(headline, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            LinearProgressIndicator(
                progress = { budget.progress }, modifier = Modifier.fillMaxWidth().height(8.dp),
                color = accent, trackColor = colors.surfaceVariant
            )
            Text(
                stringResource(R.string.data_budget_progress, formatBytes(budget.used),
                    formatBytes(budget.allowance), budget.percent),
                style = MaterialTheme.typography.bodyMedium
            )
            if (isCycle) {
                Text(stringResource(R.string.billing_source), style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant)
            }
            if (budget.active) {
                if (isCycle) {
                    Text(stringResource(R.string.billing_renews, DateTimeUtils.formatDate(budget.window.end)),
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    if (budget.daysLeft > 1 && budget.remaining > 0) {
                        Text(stringResource(R.string.billing_share, formatBytes(budget.dailyShare), budget.daysLeft),
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
                budget.projectedExhaustion?.let { instant ->
                    Text(stringResource(R.string.billing_estimate, DateTimeUtils.formatDateTime(instant)),
                        style = MaterialTheme.typography.bodyMedium, color = colors.error)
                }
            }
        }
    }
}
