package io.yomzan.app.ui.components

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.DailyAppGoal

@Composable
internal fun AppControls(packageName: String, input: String?, saving: Boolean, change: (String?) -> Unit) {
    AppGoalInput(input, saving, change)
    AndroidAppActions(packageName, saving, showTimer = true)
}

@Composable
internal fun AndroidAppActions(packageName: String, saving: Boolean, showTimer: Boolean) {
    val context = LocalContext.current
    var timerFailed by remember(packageName) { mutableStateOf(false) }
    var settingsFailed by remember(packageName) { mutableStateOf(false) }
    val timer = remember(packageName, showTimer) {
        if (showTimer && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.ACTION_APP_USAGE_SETTINGS).putExtra(Intent.EXTRA_PACKAGE_NAME, packageName)
                .takeIf { it.resolveActivity(context.packageManager) != null }
        } else null
    }
    fun open(intent: Intent, onFailure: () -> Unit) {
        try {
            context.startActivity(intent)
        } catch (_: android.content.ActivityNotFoundException) {
            onFailure()
        } catch (_: SecurityException) {
            onFailure()
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (showTimer) {
            val supported = timer != null && !timerFailed
            Text(stringResource(if (supported) R.string.app_timer_help else R.string.app_timer_unavailable),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (supported && timer != null) {
                OutlinedButton(onClick = { open(timer) { timerFailed = true } }, enabled = !saving,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.app_timer_open))
                }
            }
        }
        OutlinedButton(onClick = {
            settingsFailed = false
            open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))) {
                settingsFailed = true
            }
        }, enabled = !saving, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.network_system_settings))
        }
        if (settingsFailed) Text(stringResource(R.string.network_settings_failed), color = MaterialTheme.colorScheme.error)
    }
}

@Composable
internal fun DailyGoalStatus(minutes: Int?, used: Long) {
    if (minutes == null || minutes <= 0) return
    val remaining = DailyAppGoal.remaining(minutes, used)
    Text(stringResource(if (remaining < 0L) R.string.app_goal_over else R.string.app_goal_remaining,
        DateTimeUtils.formatDuration(kotlin.math.abs(remaining))),
        style = MaterialTheme.typography.labelMedium,
        color = if (remaining < 0L) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
}
