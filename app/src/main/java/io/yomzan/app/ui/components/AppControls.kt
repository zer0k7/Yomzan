package io.yomzan.app.ui.components

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.DailyAppGoal

@Composable
internal fun AppControls(packageName: String, input: String, change: (String) -> Unit) {
    val context = LocalContext.current
    var failed by remember(packageName) { mutableStateOf(false) }
    val timer = remember(packageName) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.ACTION_APP_USAGE_SETTINGS).putExtra(Intent.EXTRA_PACKAGE_NAME, packageName)
                .takeIf { it.resolveActivity(context.packageManager) != null }
        } else null
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.app_daily_goal), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.app_goal_help), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(value = input, onValueChange = change, modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.settings_minutes)) }, singleLine = true,
            shape = MaterialTheme.shapes.medium, isError = !DailyAppGoal.valid(input),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            supportingText = {
                if (!DailyAppGoal.valid(input)) Text(stringResource(R.string.settings_range, 1, DailyAppGoal.MAX))
                else if (input.isNotEmpty()) Text(DateTimeUtils.formatDurationMinutes(input.toLong()))
                else Text(stringResource(R.string.app_goal_off))
            })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            DailyAppGoal.presets.forEach { minutes ->
                TextButton(onClick = { change(minutes.toString()) }, contentPadding = PaddingValues(6.dp)) {
                    Text(DateTimeUtils.formatDurationMinutes(minutes.toLong()))
                }
            }
            TextButton(onClick = { change("") }, contentPadding = PaddingValues(6.dp)) {
                Text(stringResource(R.string.app_goal_clear))
            }
        }
        if (timer != null && !failed) {
            Text(stringResource(R.string.app_timer_help), style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = {
                try {
                    context.startActivity(timer)
                } catch (_: android.content.ActivityNotFoundException) {
                    failed = true
                } catch (_: SecurityException) {
                    failed = true
                }
            }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.app_timer_open))
            }
        } else {
            Text(stringResource(R.string.app_timer_unavailable), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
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
