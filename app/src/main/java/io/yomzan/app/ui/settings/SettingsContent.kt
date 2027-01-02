package io.yomzan.app.ui.settings

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import io.yomzan.app.core.updater.UpdateState
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.BillingInterval
import io.yomzan.app.domain.model.BillingPlan
import io.yomzan.app.domain.model.ThemeMode
import io.yomzan.app.domain.model.UserSettings
import io.yomzan.app.ui.theme.LightSurface
import io.yomzan.app.ui.components.YomzanCard
import java.time.temporal.ChronoUnit

internal enum class SettingsAction { ACCESS, PLAN, SCREEN, DAILY, APPS, WIDGETS, INTELLIGENCE, HEALTH, LOCK, BACKUP, EXPORT, ERASE, UPDATE, PRIVACY }

private val SectionGap = 18.dp
private val NavClearance = 88.dp
private val TwoColumns = 720.dp
private const val REVEAL_MS = 220

@Composable
internal fun SettingsContent(
    settings: UserSettings,
    granted: Boolean,
    today: Long,
    version: String,
    erasing: Boolean,
    onAction: (SettingsAction) -> Unit,
    appearance: @Composable () -> Unit,
    warning: @Composable () -> Unit,
    logo: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    lockEnabled: Boolean = false,
    updateState: UpdateState = UpdateState.Idle,
    reducedMotion: Boolean = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor == 0f
) {
    val colors = MaterialTheme.colorScheme
    val background = if (settings.themeMode == ThemeMode.LIGHT) LightSurface else colors.background
    var privacy by rememberSaveable { mutableStateOf(false) }
    val scroll = rememberScrollState()
    BoxWithConstraints(
        modifier.fillMaxSize().background(background).windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter
    ) {
        val wide = maxWidth >= TwoColumns
        val inset = if (maxWidth < 360.dp) 12.dp else 20.dp
        Column(
            Modifier.widthIn(max = 1000.dp).fillMaxWidth()
                .padding(bottom = if (wide) 0.dp else NavClearance).verticalScroll(scroll)
                .padding(horizontal = inset).padding(top = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(SectionGap)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.settings_title), modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.displayMedium, color = colors.onBackground)
                Surface(onClick = { onAction(SettingsAction.ACCESS) }, shape = CircleShape,
                    color = if (granted) colors.primary.copy(alpha = 0.1f) else colors.errorContainer) {
                    Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(if (granted) Icons.Outlined.VerifiedUser else Icons.Outlined.WarningAmber,
                            null, Modifier.size(18.dp),
                            tint = if (granted) colors.primary else colors.onErrorContainer)
                        Text(stringResource(if (granted) R.string.settings_permission_status_granted else R.string.settings_access_off),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (granted) colors.onBackground else colors.onErrorContainer)
                    }
                }
            }

            val personal: @Composable () -> Unit = {
                Section(R.string.settings_section_appearance) {
                    YomzanCard(Modifier.fillMaxWidth(), elevation = 0.dp, content = appearance)
                    SettingsGroup {
                        Preference(Icons.Outlined.Widgets, R.string.widgets_title,
                            subtitle = stringResource(R.string.widgets_summary)) { onAction(SettingsAction.WIDGETS) }
                    }
                }
                Section(R.string.settings_goals) {
                    SettingsGroup {
                        Preference(Icons.Outlined.Schedule, R.string.settings_daily_goal,
                            value = if (settings.dailyGoalMinutes > 0) DateTimeUtils.formatDurationMinutes(settings.dailyGoalMinutes.toLong())
                            else stringResource(R.string.limit_off)) {
                            onAction(SettingsAction.SCREEN)
                        }
                        RowDivider()
                        Preference(Icons.Outlined.DataUsage, R.string.settings_daily_data_budget,
                            value = if (settings.dailyDataBudgetMb > 0) stringResource(R.string.settings_amount,
                                settings.dailyDataBudgetMb, stringResource(R.string.settings_mb)) else stringResource(R.string.limit_off)) {
                            onAction(SettingsAction.DAILY)
                        }
                        RowDivider()
                        Preference(Icons.Outlined.Timer, R.string.app_controls) { onAction(SettingsAction.APPS) }
                    }
                }
            }
            val planAndHistory: @Composable () -> Unit = {
                Section(R.string.settings_plan) {
                    SettingsGroup {
                        PlanOverview(settings.billingPlan, today) { onAction(SettingsAction.PLAN) }
                        if (settings.billingPlan.hasAllowance) {
                            HorizontalDivider(color = colors.outlineVariant)
                            warning()
                        }
                    }
                }
                Section(R.string.settings_tracking) {
                    SettingsGroup {
                        Preference(Icons.Outlined.Insights, R.string.intel_title,
                            subtitle = stringResource(R.string.intel_caption)) { onAction(SettingsAction.INTELLIGENCE) }
                        RowDivider()
                        Preference(Icons.Outlined.MonitorHeart, R.string.health_title,
                            subtitle = stringResource(R.string.health_subtitle)) { onAction(SettingsAction.HEALTH) }
                        RowDivider()
                        Preference(Icons.Outlined.Lock, R.string.lock_title,
                            value = stringResource(if (lockEnabled) R.string.lock_on else R.string.limit_off),
                            subtitle = stringResource(R.string.lock_caption)) { onAction(SettingsAction.LOCK) }
                        RowDivider()
                        Preference(Icons.Outlined.Restore, R.string.backup_title,
                            subtitle = stringResource(R.string.backup_summary)) { onAction(SettingsAction.BACKUP) }
                        RowDivider()
                        Preference(Icons.Outlined.FileDownload, R.string.settings_export_reports,
                            subtitle = stringResource(R.string.export_history_desc)) { onAction(SettingsAction.EXPORT) }
                        RowDivider()
                        Preference(Icons.Outlined.Storage, R.string.settings_storage, expanded = privacy, reducedMotion = reducedMotion) { privacy = !privacy }
                        AnimatedVisibility(visible = privacy,
                            enter = if (reducedMotion) EnterTransition.None else expandVertically(tween(REVEAL_MS), expandFrom = Alignment.Top) + fadeIn(),
                            exit = if (reducedMotion) ExitTransition.None else shrinkVertically(tween(REVEAL_MS), shrinkTowards = Alignment.Top) + fadeOut()) {
                            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(stringResource(R.string.settings_local_history), style = MaterialTheme.typography.bodyMedium)
                                Text(stringResource(R.string.settings_privacy_note), style = MaterialTheme.typography.bodyMedium)
                                TextButton(onClick = { onAction(SettingsAction.PRIVACY) }) {
                                    Icon(Icons.Outlined.OpenInNew, null, Modifier.size(20.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.settings_privacy_policy))
                                }
                                TextButton(onClick = { onAction(SettingsAction.ERASE) }, enabled = !erasing,
                                    colors = ButtonDefaults.textButtonColors(contentColor = colors.error)) {
                                    Icon(Icons.Outlined.DeleteOutline, null, Modifier.size(20.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(if (erasing) R.string.settings_erasing else R.string.settings_clear_data))
                                }
                            }
                        }
                    }
                }
                SettingsGroup {
                    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onAction(SettingsAction.UPDATE) }
                        .padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(42.dp).clip(MaterialTheme.shapes.medium)) { logo() }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(stringResource(when (updateState) {
                                is UpdateState.Downloading -> R.string.update_view_progress
                                is UpdateState.ReadyToInstall -> R.string.update_view_ready
                                is UpdateState.UpdateAvailable -> R.string.update_view_release
                                else -> R.string.update_check_button
                            }), style = MaterialTheme.typography.titleMedium)
                            val detail = when (updateState) {
                                is UpdateState.Downloading -> stringResource(R.string.update_downloading,
                                    (100 * updateState.progress).toInt())
                                is UpdateState.UpdateAvailable -> stringResource(R.string.update_available_title,
                                    updateState.info.latestVersion)
                                is UpdateState.ReadyToInstall -> stringResource(R.string.update_available_title,
                                    updateState.info.latestVersion)
                                else -> stringResource(R.string.update_available_title, version)
                            }
                            Text(stringResource(R.string.settings_update_channel, detail),
                                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                        }
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = colors.primary)
                    }
                }
            }
            if (wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(SectionGap)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SectionGap)) { personal() }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SectionGap)) { planAndHistory() }
                }
            } else {
                personal()
                planAndHistory()
            }
        }
    }
}

@Composable
private fun Section(label: Int, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(label), modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground)
        content()
    }
}

@Composable
private fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))) {
        Column(content = content)
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(Modifier.padding(start = 64.dp, end = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
internal fun PreferenceIcon(icon: ImageVector) {
    Box(Modifier.size(36.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), CircleShape),
        contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun Preference(
    icon: ImageVector,
    title: Int,
    value: String? = null,
    subtitle: String? = null,
    expanded: Boolean? = null,
    reducedMotion: Boolean = false,
    click: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val state = expanded?.let { stringResource(if (it) R.string.settings_expanded else R.string.settings_collapsed) }
    val target = if (expanded == true) 180f else 0f
    val angle = if (reducedMotion) target else animateFloatAsState(target, tween(REVEAL_MS), label = "Details").value
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Button, onClick = click)
        .semantics { if (state != null) stateDescription = state }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PreferenceIcon(icon)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        Icon(if (expanded == null) Icons.AutoMirrored.Outlined.KeyboardArrowRight else Icons.Outlined.KeyboardArrowDown,
            null, Modifier.size(20.dp).graphicsLayer { rotationZ = angle }, tint = colors.onSurfaceVariant)
    }
}

@Composable
private fun PlanOverview(plan: BillingPlan, today: Long, edit: () -> Unit) {
    val window = plan.windowAt(today)
    val length = ChronoUnit.DAYS.between(window.firstDate, window.lastDate).toInt() + 1
    val day = ChronoUnit.DAYS.between(window.firstDate, DateTimeUtils.toZonedDateTime(today).toLocalDate()).toInt() + 1
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = stringResource(R.string.billing_edit),
        onClick = edit).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val monthly = plan.interval == BillingInterval.MONTHLY
                Text(if (plan.hasAllowance) stringResource(
                    if (monthly) R.string.settings_plan_monthly else R.string.settings_plan_days, plan.allowanceGb)
                else stringResource(if (monthly) R.string.plan_monthly_unlimited else R.string.plan_days_unlimited),
                    style = MaterialTheme.typography.headlineSmall)
                Text(window.label, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            Icon(Icons.Outlined.Edit, stringResource(R.string.billing_edit), Modifier.size(36.dp)
                .background(colors.surfaceVariant, CircleShape).padding(9.dp), tint = colors.onSurface)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            repeat(length) { index ->
                Box(Modifier.weight(1f).height(8.dp)
                    .background(if (index < day) colors.primary else colors.outlineVariant, CircleShape))
            }
        }
        Text(stringResource(R.string.settings_cycle_day, day, length, DateTimeUtils.formatShortDate(window.end)),
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}
