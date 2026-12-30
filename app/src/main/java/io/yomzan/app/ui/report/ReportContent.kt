package io.yomzan.app.ui.report

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.*
import io.yomzan.app.ui.components.DailyGoalStatus

@Composable
internal fun ReportContent(
    selection: ReportSelection,
    filter: ReportFilter,
    metric: ReportMetric,
    analysis: ReportAnalysis?,
    day: DailyUsageSummary?,
    hasBottomBar: Boolean,
    granted: Boolean,
    failed: Boolean,
    syncFailed: Boolean,
    onSelect: (ReportSelection) -> Unit,
    onFilter: (ReportFilter) -> Unit,
    onMetric: (ReportMetric) -> Unit,
    onPick: () -> Unit,
    onApp: (String) -> Unit,
    onExport: (ReportSnapshot.ScreenTime) -> Unit,
    onGrant: () -> Unit,
    onRetry: () -> Unit,
    appIcon: @Composable (AppUsageInfo) -> Unit,
    comparison: @Composable (List<AppUsageInfo>) -> Unit,
    onReview: () -> Unit
) {
    val visible = analysis?.takeIf {
        it.selection == selection && it.snapshot.filter == filter && it.metric == metric
    }
    val apps = visible?.snapshot?.apps.orEmpty()
    val colors = MaterialTheme.colorScheme
    var searching by rememberSaveable { mutableStateOf(filter.searchQuery.isNotEmpty()) }
    val header: @Composable () -> Unit = {
        ReportHeader(selection, filter, searching, onSelect, onFilter, onPick,
            onSearch = { searching = it },
            canExport = apps.isNotEmpty(),
            onExport = { visible?.let { onExport(it.snapshot) } })
    }
    val overview: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!granted) ReportNotice(R.string.timeline_access, R.string.data_permission_button, onGrant)
            if (failed || syncFailed) ReportNotice(
                if (failed) R.string.timeline_load_error else R.string.timeline_sync_error,
                R.string.update_retry, onRetry
            )
            WeeklyEntry(onReview)
            when {
                failed -> Unit
                visible == null -> Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(28.dp))
                }
                visible.recordedDays == 0 -> Text(stringResource(R.string.timeline_no_data),
                    Modifier.fillMaxWidth().padding(vertical = 28.dp), textAlign = TextAlign.Center,
                    color = colors.onSurfaceVariant)
                else -> {
                    if (apps.isNotEmpty()) {
                        CategorySummary(visible, onMetric) { category ->
                            onFilter(filter.copy(selectedCategory = category))
                        }
                    } else ReportNotice(R.string.analytics_empty, R.string.analytics_clear) {
                        onFilter(ReportFilter())
                    }
                    if (apps.isNotEmpty() || visible.changes.isNotEmpty()) ChangeSummary(visible, onApp)
                    if (selection.days == 1L && filter == ReportFilter() && day?.dateEpochMillis == selection.window.start) {
                        day.habitInsights?.let { DailyFacts(it) }
                    }
                }
            }
        }
    }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(bottom = if (hasBottomBar) 88.dp else 0.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val pin = maxHeight >= 440.dp * scale
        val wide = maxWidth >= (if (pin) 730.dp else 640.dp) * scale
        val gutter = if (maxWidth < 370.dp || (wide && !pin)) 12.dp else 20.dp
        val padding = PaddingValues(bottom = 20.dp)
        Column(Modifier.widthIn(max = 1120.dp).fillMaxSize().padding(horizontal = gutter)) {
            if (pin) header()
            key(selection, filter.selectedCategory, metric) {
                if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        LazyColumn(Modifier.weight(1f), contentPadding = padding) {
                            if (!pin) item { header() }
                            item { overview() }
                        }
                        LazyColumn(Modifier.weight(1f), contentPadding = padding) {
                            reportRows(apps, metric, selection.days == 1L, onApp, appIcon, comparison)
                        }
                    }
                } else {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
                        if (!pin) item { header() }
                        item { overview() }
                        reportRows(apps, metric, selection.days == 1L, onApp, appIcon, comparison)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportHeader(
    selection: ReportSelection,
    filter: ReportFilter,
    searching: Boolean,
    onSelect: (ReportSelection) -> Unit,
    onFilter: (ReportFilter) -> Unit,
    onPick: () -> Unit,
    onSearch: (Boolean) -> Unit,
    canExport: Boolean,
    onExport: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val buttons = IconButtonDefaults.iconButtonColors(
        contentColor = colors.onBackground, disabledContentColor = colors.onBackground.copy(alpha = 0.38f)
    )
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (searching) {
            val focus = remember { FocusRequester() }
            OutlinedTextField(filter.searchQuery, { onFilter(filter.copy(searchQuery = it)) },
                Modifier.weight(1f).focusRequester(focus), singleLine = true, shape = MaterialTheme.shapes.large,
                placeholder = { Text(stringResource(R.string.analytics_search)) },
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onBackground),
                trailingIcon = {
                    IconButton(onClick = {
                        onFilter(filter.copy(searchQuery = ""))
                        onSearch(false)
                    }, colors = buttons) { Icon(Icons.Outlined.Close, stringResource(R.string.button_close)) }
                })
            LaunchedEffect(focus) { focus.requestFocus() }
        } else {
            Text(stringResource(R.string.nav_report), Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold,
                color = colors.onBackground)
            IconButton(onClick = { onSearch(true) }, colors = buttons) {
                Icon(Icons.Outlined.Search, stringResource(R.string.analytics_search))
            }
        }
        IconButton(onClick = onExport, enabled = canExport, colors = buttons) {
            Icon(Icons.Outlined.FileDownload, stringResource(R.string.button_export))
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(colors.surfaceVariant)
        .padding(4.dp).selectableGroup()) {
        val columns = if (maxWidth < 254.dp * LocalDensity.current.fontScale) 2 else 4
        Column {
            ReportPeriod.entries.chunked(columns).forEach { periods ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    periods.forEach { period ->
                        val label = when (period) {
                            ReportPeriod.TODAY -> R.string.billing_today
                            ReportPeriod.WEEK -> R.string.analytics_week
                            ReportPeriod.MONTH -> R.string.analytics_month
                            ReportPeriod.CUSTOM -> R.string.analytics_custom
                        }
                        val selected = period == selection.period
                        Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium)
                            .then(if (selected) Modifier.background(colors.primary) else Modifier)
                            .selectable(selected, role = Role.Tab) {
                                if (period == ReportPeriod.CUSTOM) onPick() else onSelect(selection.copy(period = period, custom = null))
                            }, contentAlignment = Alignment.Center) {
                            Text(stringResource(label), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) colors.onPrimary else colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClick = onPick), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.DateRange, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
            Text(selection.window.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                color = colors.onSurfaceVariant)
        }
        if (filter.selectedCategory != AppCategory.ALL) {
            TextButton(onClick = { onFilter(filter.copy(selectedCategory = AppCategory.ALL)) },
                modifier = Modifier.weight(1f, fill = false)) {
                Text(stringResource(R.string.analytics_filter, categoryName(filter.selectedCategory)))
            }
        }
    }
}

@Composable
private fun ReportNotice(message: Int, action: Int, onClick: () -> Unit) {
    Column {
        Text(stringResource(message), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onClick) { Text(stringResource(action)) }
    }
}

private fun LazyListScope.reportRows(
    apps: List<AppUsageInfo>,
    metric: ReportMetric,
    singleDay: Boolean,
    onApp: (String) -> Unit,
    appIcon: @Composable (AppUsageInfo) -> Unit,
    comparison: @Composable (List<AppUsageInfo>) -> Unit
) {
    if (apps.isEmpty()) return
    item {
        var compare by rememberSaveable { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.analytics_apps), Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
            if (apps.size >= 2) TextButton(onClick = { compare = !compare }) {
                Text(stringResource(if (compare) R.string.analytics_hide else R.string.analytics_compare))
            }
        }
        if (compare && apps.size >= 2) comparison(apps)
    }
    fun section(rows: List<AppUsageInfo>) {
        items(rows, key = { it.packageName }) { app ->
            val time = DateTimeUtils.formatDuration(app.totalTimeForegroundMillis)
            val launches = if (app.launchCount == 1) stringResource(R.string.analytics_launch_single)
                else stringResource(R.string.analytics_launch_count, app.launchCount)
            val colors = MaterialTheme.colorScheme
            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                .clickable(role = Role.Button) { onApp(app.packageName) }.padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                appIcon(app)
                Column(Modifier.weight(1f)) {
                    Text(app.appLabel, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, color = colors.onBackground)
                    Text(categoryName(app.reportCategory), style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant)
                    if (singleDay) DailyGoalStatus(app.dailyLimitMinutes, app.totalTimeForegroundMillis)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(if (metric == ReportMetric.TIME) time else launches,
                        style = MaterialTheme.typography.titleMedium, color = colors.onBackground)
                    Text(if (metric == ReportMetric.TIME) launches else time,
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
        }
    }
    val (removed, installed) = apps.partition { it.isRemoved }
    section(installed)
    if (removed.isNotEmpty()) {
        item {
            Text(stringResource(R.string.report_removed_apps_section), Modifier.padding(vertical = 12.dp),
                style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
        }
        section(removed)
    }
}
