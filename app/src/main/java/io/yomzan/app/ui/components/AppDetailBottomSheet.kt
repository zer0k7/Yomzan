package io.yomzan.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.*
import io.yomzan.app.ui.report.categoryName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val HOURS_PER_DAY = 24

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDetailBottomSheet(
    appDetail: AppDetailInfo,
    onDismissRequest: () -> Unit,
    onSaveOverride: suspend (AppEdits) -> Unit,
    periodLabel: String? = null,
    showLaunches: Boolean = true
) {
    var saving by remember { mutableStateOf(false) }
    val busy by rememberUpdatedState(saving)
    var failed by remember(appDetail.packageName) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !busy })
    ModalBottomSheet(onDismissRequest = { if (!saving) onDismissRequest() }, sheetState = state,
        containerColor = MaterialTheme.colorScheme.surface) {
        key(appDetail.packageName) {
            AppDetailContent(appDetail, periodLabel, showLaunches, saving, failed, onDismissRequest) { edits ->
                if (!saving) {
                    saving = true
                    failed = false
                    scope.launch {
                        try {
                            onSaveOverride(edits)
                            onDismissRequest()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            failed = true
                        } finally {
                            saving = false
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AppIdentity(pkg: String, label: String, removed: Boolean, period: String?, showPackage: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        AppIconView(pkg, label, removed, size = 52.dp)
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.headlineSmall)
            if (removed || showPackage) Text(if (removed) stringResource(R.string.category_removed) else pkg,
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            if (period != null) Text(period, style = MaterialTheme.typography.labelLarge, color = colors.primary)
        }
    }
}

@Composable
internal fun AppDetailContent(
    app: AppDetailInfo, period: String?, showLaunches: Boolean, saving: Boolean, failed: Boolean,
    close: () -> Unit, save: (AppEdits) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val before = CustomAppOverride(app.packageName,
        if (app.category == AppCategory.GAMING) AppCategory.GAMES else app.category,
        app.isDistraction, app.isWifiPreferred, app.dailyLimitMinutes)
    var category by rememberSaveable { mutableStateOf(requireNotNull(before.customCategory)) }
    var distraction by rememberSaveable { mutableStateOf(before.isDistraction) }
    var wifi by rememberSaveable { mutableStateOf(before.isWifiPreferred) }
    var goal by rememberSaveable { mutableStateOf(before.dailyLimitMinutes?.toString()) }
    val draft = CustomAppOverride(app.packageName, category, distraction, wifi, goal?.toIntOrNull())
    val changed = draft != before || !DailyAppGoal.validDraft(goal)
    Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding()) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AppIdentity(app.packageName, app.appLabel, app.isRemoved, period)
            AppActivity(app, showLaunches)
            if (!app.isRemoved) {
                AppGoalInput(goal, saving) { goal = it }
                HorizontalDivider(color = colors.outlineVariant)
                CategoryPicker(category, !saving) { category = it }
                PreferenceSwitch(R.string.app_detail_distraction_title, R.string.app_detail_distraction_desc,
                    distraction, !saving) { distraction = it }
                PreferenceSwitch(R.string.app_wifi_preferred, R.string.app_wifi_help, wifi, !saving) { wifi = it }
                HorizontalDivider(color = colors.outlineVariant)
                AndroidAppActions(app.packageName, saving, showTimer = true)
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
        if (failed) Text(stringResource(R.string.settings_save_failed), Modifier.padding(horizontal = 20.dp),
            color = colors.error)
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (changed) TextButton(onClick = close, enabled = !saving) { Text(stringResource(R.string.button_cancel)) }
            Button(onClick = { if (changed) save(AppEdits(before, draft)) else close() },
                enabled = !saving && DailyAppGoal.validDraft(goal), modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Text(stringResource(when {
                    saving -> R.string.onboarding_saving
                    changed -> R.string.app_detail_save_changes
                    else -> R.string.button_done
                }))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryPicker(category: AppCategory, enabled: Boolean, select: (AppCategory) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column {
        Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button) { expanded = !expanded }
            .heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.app_detail_category_title), Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium)
            Text(categoryName(category), Modifier.weight(1f), textAlign = TextAlign.End,
                color = MaterialTheme.colorScheme.primary)
            Icon(if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                stringResource(if (expanded) R.string.settings_expanded else R.string.settings_collapsed))
        }
        if (expanded) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (option in AppCategory.entries) {
                if (option in listOf(AppCategory.ALL, AppCategory.REMOVED, AppCategory.GAMING)) continue
                FilterChip(selected = category == option, enabled = enabled,
                    onClick = { select(option); expanded = false }, label = { Text(categoryName(option)) })
            }
        }
    }
}

@Composable
private fun AppActivity(app: AppDetailInfo, showLaunches: Boolean) {
    val colors = MaterialTheme.colorScheme
    val styles = MaterialTheme.typography
    Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.timeline_time), style = styles.labelLarge, color = colors.onSurfaceVariant)
            Text(DateTimeUtils.formatDuration(app.todayForegroundMillis), style = styles.displaySmall)
            if (showLaunches) {
                Text(stringResource(R.string.export_launches, app.todayLaunchCount), style = styles.bodyLarge)
                if (app.todayLaunchCount > 0) Text(stringResource(R.string.app_session_average,
                    DateTimeUtils.formatDurationDetailed(app.todayAvgSessionMillis)), style = styles.bodyMedium,
                    color = colors.onSurfaceVariant)
            }
            if (app.ghostOpensCount > 0) Text(stringResource(R.string.app_detail_ghost_opens_desc, app.ghostOpensCount),
                style = styles.bodyMedium, color = colors.onSurfaceVariant)
            ActivityProfile(app)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActivityProfile(app: AppDetailInfo) {
    val hourly = app.hourlySlots.any { it.totalDurationMillis > 0 }
    val weekly = app.recentDaysUsage.any { it.second > 0 }
    if (!hourly && !weekly) return
    var days by rememberSaveable { mutableStateOf(!hourly) }
    val byDay = weekly && (days || !hourly)
    if (hourly && weekly) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!days, { days = false }, label = { Text(stringResource(R.string.app_detail_hourly_distribution)) })
            FilterChip(days, { days = true }, label = { Text(stringResource(R.string.app_detail_weekly_trajectory)) })
        }
    } else {
        Text(stringResource(if (weekly) R.string.app_detail_weekly_trajectory else R.string.app_detail_hourly_distribution),
            style = MaterialTheme.typography.titleSmall)
    }
    val readings = if (byDay) app.recentDaysUsage.map { DateTimeUtils.formatShortDate(it.first) to it.second }
        else List(HOURS_PER_DAY) { hour -> DateTimeUtils.formatTime(hour, 0) to
            (app.hourlySlots.firstOrNull { it.hour == hour }?.totalDurationMillis ?: 0L) }
    val peak = readings.maxBy { it.second }
    val colors = MaterialTheme.colorScheme
    val description = readings.filter { it.second > 0 }.joinToString { (label, used) ->
        "$label ${DateTimeUtils.formatDuration(used)}"
    }
    Row(Modifier.fillMaxWidth().height(62.dp).semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
        readings.forEach { (_, value) ->
            val fraction = value.toFloat() / peak.second.coerceAtLeast(1L)
            Box(Modifier.weight(1f).heightIn(min = 3.dp).fillMaxHeight(fraction.coerceIn(0f, 1f))
                .background(when (value) {
                    0L -> colors.outlineVariant
                    peak.second -> colors.primary
                    else -> colors.primary.copy(alpha = 0.48f)
                }, CircleShape))
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(readings.first().first, style = MaterialTheme.typography.labelSmall)
        Text(readings.last().first, style = MaterialTheme.typography.labelSmall)
    }
    Text(stringResource(R.string.app_peak_time, peak.first, DateTimeUtils.formatDuration(peak.second)),
        style = MaterialTheme.typography.labelLarge, color = colors.primary)
}
