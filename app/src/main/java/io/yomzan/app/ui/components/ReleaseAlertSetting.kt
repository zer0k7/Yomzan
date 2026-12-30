package io.yomzan.app.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.yomzan.app.R
import io.yomzan.app.worker.ReleaseAlerts

@Composable
internal fun ReleaseAlertSetting(enabled: Boolean?, saveFailed: Boolean, onChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(ReleaseAlerts.allowed(context)) }
    var denied by rememberSaveable { mutableStateOf(false) }
    var settingsFailed by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = granted && ReleaseAlerts.allowed(context)
        denied = !allowed
        if (allowed) onChange(true)
    }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        allowed = ReleaseAlerts.allowed(context)
        if (allowed && enabled == false) onChange(true)
        denied = !allowed
    }
    LifecycleResumeEffect(enabled) {
        allowed = ReleaseAlerts.allowed(context)
        if (allowed) denied = false
        onPauseOrDispose { }
    }
    val blocked = !allowed && (denied || enabled == true)
    Column {
        Row(Modifier.fillMaxWidth().toggleable(
            value = enabled == true, enabled = enabled != null, role = Role.Switch,
            onValueChange = { turnOn ->
                settingsFailed = false
                when {
                    !turnOn -> onChange(false)
                    ReleaseAlerts.allowed(context) -> onChange(true)
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !denied &&
                        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED ->
                        request.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else -> denied = true
                }
            }
        ).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.update_alerts), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(if (blocked) R.string.update_alerts_blocked else R.string.update_alerts_desc),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = enabled == true, onCheckedChange = null, enabled = enabled != null)
        }
        if (blocked) {
            TextButton(onClick = {
                settingsFailed = runCatching { settings.launch(ReleaseAlerts.settingsIntent(context)) }.isFailure
            }) { Text(stringResource(R.string.update_alerts_settings)) }
        }
        if (settingsFailed || saveFailed) {
            Text(stringResource(R.string.update_alerts_error), color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium)
        }
    }
}
