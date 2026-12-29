package io.yomzan.app.ui.settings

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.yomzan.app.R
import io.yomzan.app.domain.model.CustomAppOverride
import io.yomzan.app.domain.model.DailyAppGoal
import io.yomzan.app.ui.components.AppControls
import io.yomzan.app.ui.components.AppIconView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class InstalledApp(val pkg: String, val label: String)

@Composable
internal fun AppGoalSheet(viewModel: SettingsViewModel, close: () -> Unit) {
    val context = LocalContext.current
    val overrides by viewModel.overrides.collectAsStateWithLifecycle()
    val apps by produceState<List<InstalledApp>?>(null, context) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(launcher, 0).distinctBy { it.activityInfo.packageName }.map {
                InstalledApp(it.activityInfo.packageName, it.loadLabel(pm).toString())
            }.sortedBy { it.label.lowercase() }
        }
    }
    var search by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val app = apps?.find { it.pkg == selected }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val busy by rememberUpdatedState(saving)
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !busy })
    ModalBottomSheet(onDismissRequest = close, sheetState = state, containerColor = MaterialTheme.colorScheme.surface) {
        LazyColumn(Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp),
            contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (apps == null || overrides == null) {
                item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            } else if (app == null) {
                item {
                    Text(stringResource(R.string.app_controls), style = MaterialTheme.typography.headlineSmall)
                    OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), singleLine = true,
                        shape = MaterialTheme.shapes.medium, label = { Text(stringResource(R.string.app_goal_search)) })
                }
                val matches = apps.orEmpty().filter { it.label.contains(search.trim(), ignoreCase = true) }
                    .sortedByDescending { overrides?.get(it.pkg)?.dailyLimitMinutes != null }
                if (matches.isEmpty()) item { Text(stringResource(R.string.app_goal_empty)) }
                items(matches, key = { it.pkg }) { candidate ->
                    Row(Modifier.fillMaxWidth().clickable { selected = candidate.pkg }.heightIn(min = 56.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppIconView(candidate.pkg, candidate.label, false)
                        Text(candidate.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        overrides?.get(candidate.pkg)?.dailyLimitMinutes?.let {
                            Text(io.yomzan.app.core.util.DateTimeUtils.formatDurationMinutes(it.toLong()))
                        }
                    }
                }
            } else {
                item(key = app.pkg) {
                    val saved = overrides?.get(app.pkg) ?: CustomAppOverride(app.pkg)
                    var goal by rememberSaveable { mutableStateOf(saved.dailyLimitMinutes?.toString()) }
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(app.label, style = MaterialTheme.typography.headlineSmall)
                        AppControls(app.pkg, goal, saving) {
                            goal = it
                            failed = false
                        }
                        if (failed) Text(stringResource(R.string.settings_save_failed), color = MaterialTheme.colorScheme.error)
                        Button(onClick = {
                            saving = true
                            scope.launch {
                                try {
                                    viewModel.saveAppGoal(saved.copy(dailyLimitMinutes = goal?.toIntOrNull()))
                                    close()
                                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    failed = true
                                } finally {
                                    saving = false
                                }
                            }
                        }, enabled = DailyAppGoal.validDraft(goal) && !saving, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(if (saving) R.string.onboarding_saving else R.string.button_save))
                        }
                        TextButton(onClick = { selected = null; failed = false }, enabled = !saving) {
                            Text(stringResource(R.string.button_cancel))
                        }
                    }
                }
            }
        }
    }
}
