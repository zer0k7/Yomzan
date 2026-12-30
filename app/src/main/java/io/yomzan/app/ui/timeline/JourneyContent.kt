package io.yomzan.app.ui.timeline

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.*
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class JourneyTab(val label: Int) {
    SESSIONS(R.string.journey_sessions), PATTERNS(R.string.journey_patterns), RETURNS(R.string.journey_returns)
}

private val JourneyInset = 20.dp
private val journeyClock = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ENGLISH)
private val sessionClock = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
internal fun visitTime(time: Long) = DateTimeUtils.toZonedDateTime(time).format(journeyClock)

@Composable
internal fun visitDuration(value: Long): String = when {
    value in 1..999 -> stringResource(R.string.journey_under_second)
    else -> DateTimeUtils.formatDuration(value)
}

@Composable
internal fun JourneyEntry(open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = open, shape = MaterialTheme.shapes.large, color = colors.primary.copy(alpha = 0.08f),
        contentColor = colors.onSurface) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.Route, null, tint = colors.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.journey_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.journey_entry), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null)
        }
    }
}

@Composable
internal fun JourneyContent(
    journey: AppJourney?, date: Long, hour: Int?, close: () -> Unit, onApp: (String) -> Unit,
    icon: @Composable (AppUsageInfo) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var tab by rememberSaveable(date, hour) { mutableStateOf(JourneyTab.SESSIONS) }
    var window by rememberSaveable(date, hour) { mutableStateOf(ReturnWindow.FIVE) }
    var expandedApp by rememberSaveable(date, hour, window) { mutableStateOf<String?>(null) }
    var located by rememberSaveable(date, hour) { mutableStateOf<Long?>(null) }
    var expandedPair by rememberSaveable(date, hour) { mutableStateOf<String?>(null) }
    val sessionList = rememberLazyListState()
    val patternList = rememberLazyListState()
    val returnList = key(window) { rememberLazyListState() }
    val day = DateTimeUtils.formatDate(date)
    LaunchedEffect(located, journey) {
        val target = located ?: return@LaunchedEffect
        if (journey == null || tab != JourneyTab.SESSIONS) return@LaunchedEffect
        // The list starts with the summary, followed by one heading per session and one row per stop.
        var index = 1
        for (session in journey.sessions) {
            val row = session.stops.indexOfFirst { it.start == target }
            if (row >= 0) {
                sessionList.scrollToItem(index + 1 + row)
                break
            }
            index += 1 + session.stops.size
        }
    }
    val period = if (hour == null) stringResource(R.string.journey_date, day)
        else stringResource(R.string.timeline_detail_hour, day, stringResource(R.string.export_hour, hour))
    Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
        Row(Modifier.padding(start = JourneyInset, end = 8.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.journey_title), Modifier.semantics { heading() },
                    style = type.headlineSmall, fontWeight = FontWeight.Bold)
                Text(period, style = type.bodyMedium, color = colors.onSurfaceVariant)
            }
            IconButton(onClick = close) { Icon(Icons.Outlined.Close, stringResource(R.string.button_close)) }
        }
        val populated = journey != null && journey.sessions.isNotEmpty()
        if (populated) {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = JourneyInset)) {
                val scroll = maxWidth < 270.dp * LocalDensity.current.fontScale
                val strip = if (scroll) Modifier.horizontalScroll(rememberScrollState()) else Modifier.fillMaxWidth()
                Row(Modifier.background(colors.surfaceContainerHigh, MaterialTheme.shapes.large)
                    .then(strip).selectableGroup().padding(4.dp)) {
                    for (option in JourneyTab.entries) {
                        val selected = tab == option
                        val cell = if (scroll) Modifier.padding(horizontal = 2.dp) else Modifier.weight(1f)
                        Box(cell.clip(MaterialTheme.shapes.medium)
                            .background(if (selected) colors.primary else Color.Transparent)
                            .selectable(selected, role = Role.Tab) {
                                located = null
                                tab = option
                            }.heightIn(min = 48.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                            Text(stringResource(option.label), color = if (selected) colors.onPrimary else colors.onSurface,
                                style = type.labelLarge)
                        }
                    }
                }
            }
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = populated),
            state = when (tab) {
                JourneyTab.SESSIONS -> sessionList
                JourneyTab.PATTERNS -> patternList
                JourneyTab.RETURNS -> returnList
            },
            contentPadding = PaddingValues(start = JourneyInset, end = JourneyInset, top = 16.dp, bottom = 24.dp)) {
            when {
                journey == null -> item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(stringResource(R.string.journey_loading))
                    }
                }
                journey.sessions.isEmpty() -> item {
                    JourneyMessage(R.string.journey_missing, R.string.journey_missing_help)
                }
                tab == JourneyTab.RETURNS -> returnRows(
                    journey, window, expandedApp, icon, onApp, select = { window = it },
                    toggle = { expandedApp = if (expandedApp == it) null else it },
                    locate = { located = it; tab = JourneyTab.SESSIONS }
                )
                else -> {
                    item { JourneySummary(journey) }
                    if (tab == JourneyTab.PATTERNS) {
                        patternRows(journey, expandedPair, icon) { expandedPair = if (it == expandedPair) null else it }
                    } else sessionRows(journey, located, onApp, icon)
                }
            }
        }
    }
}

@Composable
private fun JourneySummary(journey: AppJourney) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var explain by rememberSaveable { mutableStateOf(false) }
    val count = journey.sessions.size
    val sessions = if (count == 1) stringResource(R.string.journey_one) else stringResource(R.string.journey_count, count)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(if (journey.switches == 1) stringResource(R.string.journey_switch)
            else stringResource(R.string.journey_switches, journey.switches),
            style = type.headlineMedium, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.journey_active, visitDuration(journey.active), sessions),
            style = type.bodyMedium, color = colors.onSurfaceVariant)
        if (journey.partial) Text(stringResource(R.string.journey_partial), style = type.bodyMedium, color = colors.onSurfaceVariant)
        TextButton(onClick = { explain = !explain }, contentPadding = PaddingValues(0.dp)) {
            Text(stringResource(R.string.journey_explain))
            ExpandIndicator(explain)
        }
        if (explain) Text(stringResource(R.string.journey_rule, JOURNEY_GAP_SECONDS), style = type.bodyMedium,
            modifier = Modifier.padding(bottom = 12.dp))
    }
}

@Composable
internal fun ExpandIndicator(expanded: Boolean) {
    Icon(if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
        stringResource(if (expanded) R.string.settings_expanded else R.string.settings_collapsed))
}

@Composable
private fun JourneyMessage(title: Int, detail: Int) {
    Column(Modifier.padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(detail), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun LazyListScope.sessionRows(journey: AppJourney, located: Long?, onApp: (String) -> Unit, icon: @Composable (AppUsageInfo) -> Unit) {
    for (session in journey.sessions) {
        val start = session.stops.first().start
        item(key = "session-$start") {
            Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth().padding(vertical = 14.dp).semantics(mergeDescendants = true) { heading() },
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.journey_session_start, DateTimeUtils.toZonedDateTime(start).format(sessionClock)), Modifier.weight(1f),
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.journey_duration, visitDuration(session.active)), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        itemsIndexed(session.stops, key = { _, stop -> stop.start }) { index, stop ->
            val app = journey.apps[stop.pkg]
            val line = MaterialTheme.colorScheme.outlineVariant
            val last = index == session.stops.lastIndex
            val stacked = LocalDensity.current.fontScale > 1.35f
            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                .background(if (located == stop.start) MaterialTheme.colorScheme.primary.copy(alpha = 0.1f) else Color.Transparent)
                .clickable(enabled = app != null, role = Role.Button) { onApp(stop.pkg) }.heightIn(min = 68.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.width(40.dp).height(68.dp).drawBehind {
                    val x = size.width / 2
                    val radius = 22.dp.toPx()
                    if (index > 0) drawLine(line, Offset(x, 0f), Offset(x, center.y - radius), 2.dp.toPx())
                    if (!last) drawLine(line, Offset(x, center.y + radius), Offset(x, size.height), 2.dp.toPx())
                }, contentAlignment = Alignment.Center) {
                    if (app != null) icon(app) else Icon(Icons.Outlined.Apps, null)
                }
                Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                    Text(if (app?.isRemoved == true) stringResource(R.string.journey_removed, app.appLabel)
                        else app?.appLabel ?: stop.pkg, style = MaterialTheme.typography.titleMedium,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (located == stop.start) Text(stringResource(R.string.return_match),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text(visitTime(stop.start), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (stacked) Text(visitDuration(stop.active), style = MaterialTheme.typography.labelLarge)
                }
                if (!stacked) Text(visitDuration(stop.active), style = MaterialTheme.typography.titleMedium)
                if (app != null) Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null,
                    Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (last) Spacer(Modifier.height(12.dp))
        }
    }
}

private fun LazyListScope.patternRows(
    journey: AppJourney, expandedPair: String?, icon: @Composable (AppUsageInfo) -> Unit, toggle: (String) -> Unit
) {
    if (journey.patterns.isEmpty()) {
        item { JourneyMessage(R.string.journey_no_patterns, R.string.journey_patterns_help) }
        return
    }
    item {
        Text(stringResource(R.string.journey_pattern_intro), Modifier.padding(bottom = 16.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    for (pair in journey.patterns) {
        val id = "${pair.from}/${pair.to}"
        val expanded = expandedPair == id
        item(key = id) {
            val from = journey.apps[pair.from]?.appLabel ?: pair.from
            val to = journey.apps[pair.to]?.appLabel ?: pair.to
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                .clickable(role = Role.Button) { toggle(id) }.padding(vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                journey.apps[pair.to]?.let { icon(it) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.journey_pair, from, to), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.journey_pattern_summary, pair.visits.size, visitDuration(pair.active), to),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ExpandIndicator(expanded)
            }
        }
        if (expanded) {
            items(pair.visits.asReversed(), key = { "$id/${it.start}" }) { stop ->
                Text(stringResource(R.string.journey_occurrence, visitTime(stop.start), visitDuration(stop.active)),
                    Modifier.padding(start = 12.dp, top = 6.dp, bottom = 8.dp), style = MaterialTheme.typography.bodyMedium)
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }
}
