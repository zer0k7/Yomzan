package io.yomzan.app.ui.timeline

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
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
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.*
import java.text.NumberFormat

@Composable
private fun returnCount(count: Int) = if (count == 1) stringResource(R.string.return_once)
    else stringResource(R.string.return_count, count)

internal fun LazyListScope.returnRows(
    journey: AppJourney, window: ReturnWindow, expanded: String?,
    icon: @Composable (AppUsageInfo) -> Unit, onApp: (String) -> Unit,
    select: (ReturnWindow) -> Unit, toggle: (String) -> Unit, locate: (Long) -> Unit
) {
    val report = journey.returns.getValue(window)
    item(key = "return-summary") { ReturnSummary(journey, window, report, select) }
    for (app in report.apps) {
        val info = journey.apps[app.pkg]
        val open = app.pkg == expanded
        item(key = "return/${app.pkg}") {
            val colors = MaterialTheme.colorScheme
            val type = MaterialTheme.typography
            HorizontalDivider(color = colors.outlineVariant)
            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                .clickable(role = Role.Button) { toggle(app.pkg) }.padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (info != null) icon(info)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(if (info?.isRemoved == true) stringResource(R.string.journey_removed, info.appLabel)
                        else info?.appLabel ?: app.pkg, style = type.titleMedium)
                    Text(returnCount(app.visits.size), color = colors.onSurfaceVariant, style = type.bodyMedium)
                }
                Text(visitDuration(app.active), style = type.titleMedium)
                ExpandIndicator(open)
            }
            if (open && info != null) {
                FilledTonalButton(onClick = { onApp(app.pkg) }, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = colors.surfaceContainerHigh,
                        contentColor = colors.onSurface)) {
                    Text(stringResource(R.string.return_details, info.appLabel))
                }
            }
        }
        if (open) items(app.visits, key = { "visit/${it.stop.start}" }) { visit ->
            val type = MaterialTheme.typography
            val colors = MaterialTheme.colorScheme
            val action = stringResource(R.string.return_locate)
            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                .clickable(role = Role.Button, onClickLabel = action) { locate(visit.stop.start) }
                .padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.return_visit, visitTime(visit.stop.start), visitDuration(visit.stop.active)),
                        style = type.titleSmall)
                    val away = if (visit.away < 1000L) visitDuration(visit.away)
                        else DateTimeUtils.formatDurationDetailed(visit.away)
                    Text(stringResource(R.string.return_away, away), style = type.bodyMedium, color = colors.onSurfaceVariant)
                }
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ReturnSummary(
    journey: AppJourney, window: ReturnWindow, report: ReturnReport, select: (ReturnWindow) -> Unit
) {
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    var explain by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.return_filter), style = type.titleSmall)
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (option in ReturnWindow.entries) {
                val active = window == option
                Box(Modifier.weight(1f).clip(MaterialTheme.shapes.large)
                    .background(if (active) colors.primary else colors.surfaceContainerHigh)
                    .selectable(active, role = Role.RadioButton) { select(option) }
                    .heightIn(min = 48.dp).padding(4.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.return_minutes, option.minutes), style = type.labelLarge,
                        color = if (active) colors.onPrimary else colors.onSurface)
                }
            }
        }
        if (journey.partial) Text(stringResource(R.string.journey_partial), style = type.bodyMedium,
            color = colors.onSurfaceVariant)
        Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.primary.copy(alpha = 0.09f),
            contentColor = colors.onSurface) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (report.count == 0) {
                    Text(stringResource(R.string.return_none), style = type.titleMedium)
                    Text(stringResource(R.string.return_empty), style = type.bodyMedium)
                } else {
                    val fraction = report.active.toDouble() / journey.active
                    val share = NumberFormat.getPercentInstance().format(fraction)
                    Text(stringResource(R.string.return_active), style = type.labelLarge)
                    Text(visitDuration(report.active), style = type.headlineLarge, fontWeight = FontWeight.Bold)
                    LinearProgressIndicator(progress = { fraction.toFloat() },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clearAndSetSemantics {},
                        color = colors.primary, trackColor = colors.onSurface.copy(alpha = 0.1f))
                    Text(stringResource(R.string.return_total, returnCount(report.count), share), style = type.bodyMedium)
                }
            }
        }
        TextButton(onClick = { explain = !explain }, contentPadding = PaddingValues(0.dp)) {
            Text(stringResource(R.string.return_method), Modifier.weight(1f, fill = false))
            ExpandIndicator(explain)
        }
        if (explain) Text(stringResource(R.string.return_rule), Modifier.padding(bottom = 12.dp),
            style = type.bodyMedium, color = colors.onSurfaceVariant)
    }
}
