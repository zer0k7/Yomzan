package io.yomzan.app.ui.timeline

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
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
import io.yomzan.app.ui.components.YomzanCard

private val NavigationClearance = 88.dp
private val PaneGap = 20.dp

@Composable
internal fun TimelineContent(
    selection: TimelineSelection,
    data: TimelineData?,
    dailyGoalMinutes: Int,
    hasBottomBar: Boolean,
    granted: Boolean,
    refreshing: Boolean,
    loadFailed: Boolean,
    syncFailed: Boolean,
    onSelect: (TimelineSelection) -> Unit,
    onPickDate: () -> Unit,
    onGrant: () -> Unit,
    onRefresh: () -> Unit,
    onExport: (ReportSnapshot.ScreenTime) -> Unit,
    onApp: (String) -> Unit,
    onJourney: () -> Unit,
    appIcon: @Composable (AppUsageInfo) -> Unit
) {
    // Room can still be delivering the previous window when a new tab is tapped.
    val visible = data?.takeIf(selection::matches)
    val report = remember(visible, selection.hour) { visible?.snapshot(selection.hour) }
    val apps = report?.apps.orEmpty()
    // Hourly events can expire while a day total remains saved.
    LaunchedEffect(selection, report) {
        if (selection.hour != null && report != null && report.apps.isEmpty()) {
            onSelect(selection.copy(hour = null))
        }
    }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(bottom = if (hasBottomBar) NavigationClearance else 0.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        val fontScale = LocalDensity.current.fontScale
        val pinControls = maxHeight > 420.dp * fontScale
        val paneThreshold = if (pinControls) 720.dp else 624.dp
        val wide = maxWidth >= paneThreshold * fontScale.coerceAtLeast(1f)
        val gutter = if (maxWidth < 360.dp || (wide && !pinControls)) 12.dp else PaneGap
        val controls: @Composable () -> Unit = {
            TimelineHeader(
                selection, onSelect, onPickDate, refreshing, granted, onRefresh,
                canExport = apps.isNotEmpty(),
                onExport = { report?.let(onExport) }
            )
        }
        val overview: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!granted) Notice(R.string.timeline_access, R.string.data_permission_button, onGrant)
                if (loadFailed || (granted && syncFailed)) {
                    Notice(if (loadFailed) R.string.timeline_load_error else R.string.timeline_sync_error,
                        R.string.update_retry, onRefresh)
                }
                when {
                    (visible == null && !loadFailed) || (visible?.topApps?.isEmpty() == true && refreshing) -> {
                        val loading = stringResource(R.string.timeline_loading)
                        Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(28.dp).semantics { contentDescription = loading })
                        }
                    }
                    visible != null && visible.topApps.isNotEmpty() -> {
                        TimelineOverview(visible, selection, dailyGoalMinutes, onSelect)
                        if (granted && selection.period == TimelinePeriod.DAY) JourneyEntry(onJourney)
                    }
                    granted && !loadFailed && !syncFailed ->
                        Text(stringResource(R.string.timeline_no_data), Modifier.fillMaxWidth().padding(vertical = 40.dp),
                            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Column(Modifier.widthIn(max = 1120.dp).fillMaxSize().padding(horizontal = gutter)) {
            if (pinControls) controls()
            key(selection.window, selection.period) {
                val endPadding = PaddingValues(bottom = 20.dp)
                if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(PaneGap)) {
                        LazyColumn(Modifier.weight(1f), contentPadding = endPadding) {
                            if (!pinControls) item { controls() }
                            item { overview() }
                        }
                        LazyColumn(Modifier.weight(1f), contentPadding = endPadding) {
                            activity(apps, selection, onApp, appIcon)
                        }
                    }
                } else {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = endPadding) {
                        if (!pinControls) item { controls() }
                        item { overview() }
                        activity(apps, selection, onApp, appIcon)
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineHeader(
    selection: TimelineSelection,
    onSelect: (TimelineSelection) -> Unit,
    onPickDate: () -> Unit,
    refreshing: Boolean,
    granted: Boolean,
    onRefresh: () -> Unit,
    canExport: Boolean,
    onExport: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val iconColors = IconButtonDefaults.iconButtonColors(
        contentColor = colors.onBackground,
        disabledContentColor = colors.onBackground.copy(alpha = 0.38f)
    )
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.nav_timeline), Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.displaySmall, color = colors.onBackground, fontWeight = FontWeight.Bold)
        IconButton(colors = iconColors, onClick = onRefresh, enabled = granted && !refreshing) {
            val refresh = stringResource(R.string.data_refresh)
            if (refreshing) CircularProgressIndicator(Modifier.size(20.dp).semantics { contentDescription = refresh },
                strokeWidth = 2.dp)
            else Icon(Icons.Outlined.Refresh, refresh)
        }
        IconButton(colors = iconColors, onClick = onExport, enabled = canExport) {
            Icon(Icons.Outlined.FileDownload, stringResource(R.string.button_export))
        }
    }
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(colors.surfaceVariant)
        .padding(4.dp).selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
        TimelinePeriod.entries.forEach { period ->
            val selected = period == selection.period
            val label = when (period) {
                TimelinePeriod.DAY -> R.string.timeline_period_day
                TimelinePeriod.WEEK -> R.string.timeline_period_week
                TimelinePeriod.MONTH -> R.string.timeline_period_month
                TimelinePeriod.YEAR -> R.string.timeline_period_year
            }
            Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium)
                .then(if (selected) Modifier.background(colors.primary) else Modifier)
                .selectable(selected, role = Role.Tab) {
                    if (!selected) onSelect(selection.select(selection.date, period))
                }, contentAlignment = Alignment.Center) {
                Text(stringResource(label), style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) colors.onPrimary else colors.onSurfaceVariant)
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(colors = iconColors, onClick = { onSelect(selection.move(false)) }) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.timeline_back))
        }
        val window = selection.window
        val label = when {
            selection.period == TimelinePeriod.DAY && selection.date == selection.today ->
                stringResource(R.string.timeline_today, DateTimeUtils.formatShortDate(selection.reference))
            selection.period == TimelinePeriod.WEEK -> window.label
            else -> DateTimeUtils.formatPeriodLabel(selection.period, window.start, window.end)
        }
        Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.timeline_date_picker),
                onClick = onPickDate), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            Icon(Icons.Outlined.DateRange, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
            Text(label, Modifier.weight(1f, fill = false), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium, color = colors.onBackground)
        }
        IconButton(colors = iconColors, onClick = { onSelect(selection.move(true)) }, enabled = selection.canAdvance) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.timeline_forward))
        }
    }
}

@Composable
private fun Notice(message: Int, action: Int, onClick: () -> Unit) {
    YomzanCard(Modifier.fillMaxWidth()) {
        Column {
            Text(stringResource(message), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onClick) { Text(stringResource(action)) }
        }
    }
}

private fun LazyListScope.activity(
    apps: List<AppUsageInfo>,
    selection: TimelineSelection,
    onApp: (String) -> Unit,
    appIcon: @Composable (AppUsageInfo) -> Unit
) {
    if (apps.isEmpty()) return
    val total = apps.sumOf { it.totalTimeForegroundMillis }.coerceAtLeast(1L)
    val showGoal = selection.period == TimelinePeriod.DAY && selection.hour == null
    fun section(title: Int, rows: List<AppUsageInfo>) {
        if (rows.isEmpty()) return
        item {
            Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                val label = if (selection.hour == null || title == R.string.report_removed_apps_section)
                    stringResource(title) else stringResource(R.string.export_hour, selection.hour)
                Text(label, Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
                Text(stringResource(R.string.export_apps, rows.size), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(rows, key = { it.packageName }) { app ->
            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                .clickable(role = Role.Button) { onApp(app.packageName) }.padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                appIcon(app)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(app.appLabel, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
                        Text(DateTimeUtils.formatDuration(app.totalTimeForegroundMillis),
                            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(app.totalTimeForegroundMillis.toFloat() / total)
                            .clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                    }
                    if (showGoal) DailyGoalStatus(app.dailyLimitMinutes, app.totalTimeForegroundMillis)
                    if (app.isDistraction) Text(stringResource(R.string.timeline_flagged),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    val (removed, installed) = apps.partition { it.isRemoved }
    section(R.string.timeline_apps, installed)
    section(R.string.report_removed_apps_section, removed)
}
