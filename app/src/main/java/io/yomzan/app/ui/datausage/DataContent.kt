package io.yomzan.app.ui.datausage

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
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DataSizeUtils.formatBytes
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.*

@Composable
internal fun DataContent(
    selection: NetworkSelection,
    settings: UserSettings,
    reading: NetworkReading?,
    snapshot: ReportSnapshot.Network?,
    granted: Boolean,
    failed: Boolean,
    hasBottomBar: Boolean,
    onSelect: (NetworkSelection) -> Unit,
    onGrant: () -> Unit,
    onRefresh: () -> Unit,
    onPick: () -> Unit,
    onEdit: () -> Unit,
    onExport: (ReportSnapshot.Network) -> Unit,
    onApp: (String) -> Unit,
    appIcon: @Composable (DataUsageInfo) -> Unit,
    onDrain: () -> Unit,
    spikes: SpikeState,
    onSpikes: () -> Unit,
    refreshing: Boolean = false,
    forecast: CycleForecast? = null
) {
    val plan = settings.billingPlan
    val window = selection.window(plan)
    val filter = selection.filter
    val colors = MaterialTheme.colorScheme
    val summary = snapshot?.summary
    val loading = !failed && summary == null
    val header: @Composable () -> Unit = {
        DataHeader(selection, plan, onSelect, onPick, onRefresh, loading || refreshing,
            canExport = summary != null && summary.grandTotalBytes > 0,
            onExport = { snapshot?.let(onExport) })
    }
    val overview: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!granted) NetworkNotice(R.string.network_access, R.string.data_permission_button, onGrant)
            if (granted && (failed || summary?.incomplete == true || reading?.full?.incomplete == true)) {
                NetworkNotice(if (failed) R.string.network_failure else R.string.network_partial, R.string.update_retry, onRefresh)
            }
            if (loading) {
                Box(Modifier.fillMaxWidth().height(152.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(28.dp))
                }
            }
            if (reading != null && summary != null) {
                val cycle = selection.period == DataPeriod.BILLING_CYCLE
                val budget = if (granted) reading.budget(settings) else null
                val outlook = forecast?.takeIf {
                    cycle && granted && !failed && it.matches(reading, plan) &&
                        selection.today == DateTimeUtils.getStartOfDay(it.asOf)
                }
                if (cycle && budget != null) BudgetCard(budget, true, onEdit, outlook)
                if (outlook != null && !plan.hasAllowance) CycleForecastPanel(outlook)
                TrafficCard(selection, summary, reading.full, onSelect)
                if (!cycle && budget != null && filter.selectedHour == null) BudgetCard(budget, false, onEdit)
            }
            if (granted && spikes.day != null && spikes.day == selection.spikeDay) SpikeEntry(spikes, onSpikes)
            if (granted) DrainEntry(onDrain)
            if (summary != null) NetworkInsights(summary, onApp)
            if (selection.period == DataPeriod.BILLING_CYCLE &&
                (reading == null || !plan.hasAllowance || reading.full.incomplete || !granted || failed)) {
                TextButton(onClick = onEdit) { Text(stringResource(R.string.billing_edit)) }
            }
            if (failed && filter.selectedHour != null) {
                TextButton(onClick = { onSelect(selection.copy(filter = filter.copy(selectedHour = null))) }) {
                    Text(stringResource(R.string.timeline_all_day))
                }
            }
        }
    }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(bottom = if (hasBottomBar) 88.dp else 0.dp), contentAlignment = Alignment.TopCenter
    ) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val pinned = maxHeight > 440.dp * scale
        val wide = maxWidth >= (if (pinned) 730.dp else 640.dp) * scale
        val gutter = if (maxWidth < 370.dp || (wide && !pinned)) 12.dp else 20.dp
        val padding = PaddingValues(bottom = 20.dp)
        Column(Modifier.widthIn(max = 1120.dp).fillMaxSize().padding(horizontal = gutter)) {
            if (pinned) header()
            key(window, selection.period) {
                if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        LazyColumn(Modifier.weight(1f), contentPadding = padding) {
                            if (!pinned) item { header() }
                            item { overview() }
                        }
                        key(filter.selectedHour, filter.networkType) {
                            LazyColumn(Modifier.weight(1f), contentPadding = padding) {
                                networkApps(summary, selection, onSelect, onApp, appIcon)
                            }
                        }
                    }
                } else {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
                        if (!pinned) item { header() }
                        item { overview() }
                        networkApps(summary, selection, onSelect, onApp, appIcon)
                    }
                }
            }
        }
    }
}

@Composable
private fun DataHeader(
    state: NetworkSelection,
    plan: BillingPlan,
    select: (NetworkSelection) -> Unit,
    pick: () -> Unit,
    refresh: () -> Unit,
    loading: Boolean,
    canExport: Boolean,
    onExport: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val styles = MaterialTheme.typography
    val buttons = IconButtonDefaults.iconButtonColors(contentColor = colors.onBackground,
        disabledContentColor = colors.onBackground.copy(alpha = 0.35f))
    val window = state.window(plan)
    val filter = state.filter
    var searching by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (searching || filter.searchQuery.isNotEmpty()) {
            val focus = remember { FocusRequester() }
            OutlinedTextField(filter.searchQuery, { select(state.copy(filter = filter.copy(searchQuery = it))) },
                Modifier.weight(1f).focusRequester(focus), singleLine = true, shape = MaterialTheme.shapes.large,
                placeholder = { Text(stringResource(R.string.analytics_search)) },
                textStyle = styles.bodyLarge.copy(color = colors.onBackground),
                trailingIcon = {
                    IconButton(onClick = {
                        searching = false
                        select(state.copy(filter = filter.copy(searchQuery = "")))
                    }, colors = buttons) { Icon(Icons.Outlined.Close, stringResource(R.string.button_close)) }
                })
            LaunchedEffect(focus) { focus.requestFocus() }
        } else {
            val title = if (LocalDensity.current.fontScale > 1.3f) R.string.nav_data else R.string.network_title
            Text(stringResource(title), Modifier.weight(1f).semantics { heading() },
                style = styles.displaySmall, color = colors.onBackground, fontWeight = FontWeight.Bold)
            IconButton(onClick = { searching = true }, colors = buttons) {
                Icon(Icons.Outlined.Search, stringResource(R.string.analytics_search))
            }
            IconButton(onClick = refresh, enabled = !loading, colors = buttons) {
                val description = stringResource(R.string.data_refresh)
                if (loading) CircularProgressIndicator(Modifier.size(20.dp).semantics { contentDescription = description },
                    strokeWidth = 2.dp)
                else Icon(Icons.Outlined.Refresh, description)
            }
        }
        IconButton(onClick = onExport, enabled = canExport, colors = buttons) {
            Icon(Icons.Outlined.FileDownload, stringResource(R.string.button_export))
        }
    }
    NetworkTabs(DataPeriod.entries, state.period, { period ->
        stringResource(when (period) {
            DataPeriod.DAY -> R.string.data_period_day
            DataPeriod.WEEK -> R.string.data_period_week
            DataPeriod.MONTH -> R.string.data_period_month
            DataPeriod.BILLING_CYCLE -> R.string.data_period_cycle
        })
    }) {
        searching = false
        select(state.switch(it))
    }
    val label = when (state.period) {
        DataPeriod.DAY -> if (state.date == null)
            stringResource(R.string.timeline_today, DateTimeUtils.formatShortDate(state.today))
            else DateTimeUtils.formatDate(state.reference)
        DataPeriod.MONTH -> DateTimeUtils.formatMonthYear(state.reference)
        else -> window.label
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { select(state.move(false, plan)) }, colors = buttons) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.data_previous))
        }
        Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.timeline_date_picker), onClick = pick),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            Icon(Icons.Outlined.DateRange, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
            Text(label, Modifier.weight(1f, fill = false), textAlign = TextAlign.Center,
                style = styles.titleMedium, color = colors.onBackground)
        }
        IconButton(onClick = { select(state.move(true, plan)) }, enabled = window.end <= state.today, colors = buttons) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.data_next))
        }
    }
}

@Composable
internal fun <T> NetworkTabs(
    items: List<T>, selected: T, label: @Composable (T) -> String, choose: (T) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
        .background(colors.surfaceVariant).padding(4.dp).selectableGroup()) {
        val columns = if (maxWidth < 250.dp * LocalDensity.current.fontScale) 2 else items.size
        Column {
            items.chunked(columns).forEach { group ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    group.forEach { value ->
                        val active = value == selected
                        Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium)
                            .then(if (active) Modifier.background(colors.primary) else Modifier)
                            .selectable(active, role = Role.Tab) { choose(value) }, contentAlignment = Alignment.Center) {
                            Text(label(value), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) colors.onPrimary else colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NetworkNotice(text: Int, action: Int, onClick: () -> Unit) {
    Column {
        Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        TextButton(onClick = onClick) { Text(stringResource(action)) }
    }
}

private fun LazyListScope.networkApps(
    summary: DailyDataUsageSummary?,
    state: NetworkSelection,
    select: (NetworkSelection) -> Unit,
    onApp: (String) -> Unit,
    icon: @Composable (DataUsageInfo) -> Unit
) {
    if (summary == null) return
    val apps = summary.appUsageList
    val filter = state.filter
    item {
        val colors = MaterialTheme.colorScheme
        var sorting by rememberSaveable { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.network_apps), Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall, color = colors.onBackground)
            IconButton(onClick = { sorting = !sorting }) {
                Icon(Icons.AutoMirrored.Outlined.Sort, stringResource(R.string.network_sort), tint = colors.onSurfaceVariant)
            }
        }
        if (sorting) {
            val options = if (filter.networkType == NetworkTypeFilter.ALL) DataSortOrder.entries
                else listOf(DataSortOrder.TOTAL_DESC, DataSortOrder.NAME_ASC)
            NetworkTabs(options, filter.sortOrder, {
                stringResource(when (it) {
                    DataSortOrder.TOTAL_DESC -> R.string.network_sort_total
                    DataSortOrder.MOBILE_DESC -> R.string.network_mobile
                    DataSortOrder.WIFI_DESC -> R.string.data_filter_wifi
                    DataSortOrder.NAME_ASC -> R.string.network_sort_name
                })
            }) { select(state.copy(filter = filter.copy(sortOrder = it))) }
        }
        val unassigned = summary.grandTotalBytes - apps.sumOf { it.totalBytes }
        if (apps.isEmpty()) {
            Text(stringResource(if (summary.grandTotalBytes == 0L) R.string.network_empty else R.string.network_no_apps),
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        } else if (unassigned > 0L) {
            Text(stringResource(R.string.network_unassigned, formatBytes(unassigned)), style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant)
        }
    }
    fun section(rows: List<DataUsageInfo>) {
        items(rows, key = { it.packageName }) { app ->
            val colors = MaterialTheme.colorScheme
            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                .clickable(role = Role.Button) { onApp(app.packageName) }.padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (app.isHotspot) Icon(Icons.Outlined.WifiTethering, null, Modifier.size(40.dp), tint = colors.primary)
                else icon(app)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(app.appLabel, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                            color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(formatBytes(app.totalBytes), style = MaterialTheme.typography.titleMedium, color = colors.onBackground)
                    }
                    if (filter.networkType == NetworkTypeFilter.ALL) {
                        Text(stringResource(R.string.network_mixed, formatBytes(app.mobileTotalBytes), formatBytes(app.wifiTotalBytes)),
                            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                    Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(colors.surfaceVariant)) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth((app.totalBytes.toFloat() /
                            summary.grandTotalBytes.coerceAtLeast(1)).coerceIn(0f, 1f)).clip(CircleShape).background(colors.primary))
                    }
                }
            }
        }
    }
    val (removed, installed) = apps.partition { it.isRemoved }
    section(installed)
    if (removed.isNotEmpty()) {
        item {
            Text(stringResource(R.string.report_removed_apps_section), Modifier.padding(vertical = 10.dp),
                style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
        }
        section(removed)
    }
}
