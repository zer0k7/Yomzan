package io.yomzan.app.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.yomzan.app.R
import io.yomzan.app.domain.model.CycleAlertPolicy
import io.yomzan.app.worker.CycleAlert

@Composable
internal fun CycleAlertSetting(
    enabled: Boolean,
    allowanceGb: Int,
    usageAccess: Boolean,
    viewModel: SettingsViewModel
) {
    val context = LocalContext.current
    val change by viewModel.alertChange.collectAsStateWithLifecycle()
    var allowed by rememberSaveable { mutableStateOf(CycleAlert.allowed(context)) }
    var denied by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(change) {
        allowed = CycleAlert.allowed(context)
        if (allowed) denied = false
        onPauseOrDispose { }
    }
    val requestPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = granted && CycleAlert.allowed(context)
        denied = !allowed
        if (allowed) viewModel.setCycleAlertEnabled(true)
    }
    val blocked = !allowed && (enabled || denied || change == AlertChange.BLOCKED)
    val editable = change != AlertChange.SAVING && (usageAccess || enabled)
    val description = when {
        !usageAccess -> stringResource(R.string.cycle_alert_needs_usage)
        blocked -> stringResource(if (enabled) R.string.cycle_alert_paused else R.string.cycle_alert_blocked)
        else -> stringResource(R.string.cycle_alert_description, CycleAlertPolicy.THRESHOLD_PERCENT, allowanceGb)
    }

    Row(
        modifier = Modifier.fillMaxWidth().toggleable(
            value = enabled, enabled = editable, role = Role.Switch
        ) { turnOn ->
            when {
                !turnOn -> viewModel.setCycleAlertEnabled(false)
                blocked -> CycleAlert.openSystemSettings(context)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED ->
                    requestPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                else -> viewModel.setCycleAlertEnabled(true)
            }
        }.padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PreferenceIcon(Icons.Outlined.NotificationsNone)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(stringResource(R.string.cycle_alert_title), style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = enabled, onCheckedChange = null, enabled = editable,
            colors = SwitchDefaults.colors(uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                uncheckedBorderColor = MaterialTheme.colorScheme.onSurfaceVariant))
    }
    if (blocked && usageAccess) {
        TextButton(modifier = Modifier.padding(horizontal = 12.dp), onClick = { CycleAlert.openSystemSettings(context) }) {
            Text(stringResource(R.string.cycle_alert_system_settings))
        }
    }
    if (change == AlertChange.FAILED) {
        Text(stringResource(R.string.cycle_alert_error), modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
    }
}
