package io.yomzan.app.ui.settings

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.yomzan.app.BuildConfig
import io.yomzan.app.R
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.core.util.PermissionHelper
import io.yomzan.app.domain.model.AccentColorPreset
import io.yomzan.app.domain.model.ThemeMode
import io.yomzan.app.ui.components.BillingPlanEditor
import io.yomzan.app.ui.lock.LocalAppLock
import io.yomzan.app.ui.lock.LockSettings
import io.yomzan.app.ui.export.ExportPanel
import io.yomzan.app.ui.export.ExportViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    onIntelligence: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
    exports: ExportViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val lock = LocalAppLock.current
    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val feedback by viewModel.dataActionMessage.collectAsStateWithLifecycle()
    val erasing by viewModel.erasing.collectAsStateWithLifecycle()
    val goalSave by viewModel.goalSave.collectAsStateWithLifecycle()
    var granted by remember { mutableStateOf(PermissionHelper.hasUsageStatsPermission(context)) }
    var panel by rememberSaveable { mutableStateOf<SettingsAction?>(null) }
    var today by remember { mutableLongStateOf(DateTimeUtils.getStartOfDay()) }
    LifecycleResumeEffect(context) {
        granted = PermissionHelper.hasUsageStatsPermission(context)
        today = DateTimeUtils.getStartOfDay()
        onPauseOrDispose { }
    }
    LaunchedEffect(today) {
        delay((DateTimeUtils.getEndOfDay(today) - System.currentTimeMillis()).coerceAtLeast(1L))
        today = DateTimeUtils.getStartOfDay()
    }
    LaunchedEffect(goalSave) {
        if (goalSave == GoalSave.SAVED) {
            panel = null
            viewModel.resetGoalSave()
        }
    }
    val messages = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val links = LocalUriHandler.current
    val message = feedback?.let { stringResource(it) }
    LaunchedEffect(message) {
        if (message != null) {
            messages.showSnackbar(message)
            viewModel.acknowledgeMessage()
        }
    }
    Box(Modifier.fillMaxSize()) {
        SettingsContent(
            settings = settings, granted = granted, today = today, version = BuildConfig.VERSION_NAME,
            erasing = erasing, lockEnabled = lock.state.enabled == true, updateState = updateState,
            onAction = {
                when (it) {
                    SettingsAction.INTELLIGENCE -> if (!erasing) onIntelligence()
                    SettingsAction.HEALTH, SettingsAction.BACKUP -> if (!erasing) panel = it
                    SettingsAction.EXPORT -> exports.history()
                    SettingsAction.UPDATE -> viewModel.checkForUpdates()
                    SettingsAction.PRIVACY -> {
                        runCatching { links.openUri(context.getString(R.string.settings_privacy_url)) }
                            .onFailure { scope.launch { messages.showSnackbar(context.getString(R.string.settings_privacy_failed)) } }
                    }
                    else -> panel = it
                }
            },
            appearance = {
                Appearance(settings.themeMode, settings.accentColor, viewModel::setThemeMode, viewModel::setAccentColor)
            },
            warning = { CycleAlertSetting(settings.cycleAlertEnabled, settings.billingPlan.allowanceGb, granted, viewModel) },
            logo = { Image(painterResource(R.drawable.ic_yomzan_logo), null, Modifier.fillMaxSize()) }
        )
        SnackbarHost(messages, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 100.dp)) {
            Snackbar(it, shape = MaterialTheme.shapes.large,
                containerColor = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface)
        }
    }

    val close = { panel = null }
    when (panel) {
        SettingsAction.LOCK -> SettingsSheet(onDismiss = close, saving = lock.state.busy) {
            LockSettings(lock)
        }
        SettingsAction.HEALTH -> TrackingHealthSheet(onDismiss = close)
        SettingsAction.BACKUP -> BackupSheet(onDismiss = close)
        SettingsAction.WIDGETS -> WidgetPicker(settings, onDismiss = close)
        SettingsAction.APPS -> AppGoalSheet(viewModel, close)
        SettingsAction.PLAN -> BillingPlanEditor(settings.billingPlan, onDismiss = close, onSaved = close)
        SettingsAction.SCREEN, SettingsAction.DAILY -> {
            val goal = if (panel == SettingsAction.SCREEN) DailyGoal.SCREEN else DailyGoal.DATA
            val initial = if (goal == DailyGoal.SCREEN) settings.dailyGoalMinutes else settings.dailyDataBudgetMb
            SettingsSheet(onDismiss = {
                viewModel.resetGoalSave()
                close()
            }, saving = goalSave == GoalSave.SAVING) {
                GoalEditor(goal, initial, goalSave) { viewModel.saveGoal(goal, it) }
            }
        }
        SettingsAction.ACCESS -> SettingsSheet(onDismiss = close) {
            Text(stringResource(R.string.settings_permission_usage), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(if (granted) R.string.settings_access_enabled else R.string.onboarding_usage_desc))
            Button(onClick = {
                close()
                PermissionHelper.openUsageStatsSettings(context)
            }, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                Text(stringResource(if (granted) R.string.settings_access_open else R.string.onboarding_usage_grant_button))
            }
        }
        SettingsAction.ERASE -> SettingsSheet(onDismiss = close) {
            Icon(Icons.Outlined.DeleteOutline, null, tint = MaterialTheme.colorScheme.error)
            Text(stringResource(R.string.settings_clear_data_confirm_title), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.settings_clear_data_confirm_body))
            Button(onClick = {
                close()
                viewModel.clearUsageData()
            }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError),
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                Text(stringResource(R.string.settings_clear_data_confirm_button))
            }
        }
        else -> Unit
    }
    ExportPanel(exports)
}

@Composable
private fun SettingsSheet(onDismiss: () -> Unit, saving: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val busy by rememberUpdatedState(saving)
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !busy })
    ModalBottomSheet(onDismissRequest = { if (!saving) onDismiss() }, sheetState = state,
        shape = MaterialTheme.shapes.extraLarge, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            content()
            TextButton(onClick = onDismiss, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.button_cancel))
            }
        }
    }
}

@Composable
internal fun Appearance(
    theme: ThemeMode,
    accent: AccentColorPreset,
    changeTheme: (ThemeMode) -> Unit,
    changeAccent: (AccentColorPreset) -> Unit
) {
    val context = LocalContext.current
    val dynamic = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else null
    AppearancePicker(theme, accent, dynamic, changeTheme, changeAccent)
}
