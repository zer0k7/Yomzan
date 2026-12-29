package io.yomzan.app.ui.components

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DataSizeUtils.formatBytes
import io.yomzan.app.domain.model.DataUsageInfo
import io.yomzan.app.domain.model.ReportSnapshot

@Composable
internal fun DataAppDetailBottomSheet(
    app: DataUsageInfo,
    report: ReportSnapshot.Network,
    saving: Boolean,
    failed: Boolean,
    preferWifi: (Boolean) -> Unit,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    var unavailable by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val styles = MaterialTheme.typography
    val ratio = (100.0 * app.totalBytes / report.summary.grandTotalBytes.coerceAtLeast(1)).toInt()
    ModalBottomSheet(onDismissRequest = onDismissRequest,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface, shape = MaterialTheme.shapes.extraLarge) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            .navigationBarsPadding().padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AppIconView(app.packageName, app.appLabel, app.isRemoved)
                Column(Modifier.weight(1f)) {
                    Text(app.appLabel, style = styles.headlineSmall)
                    val hour = report.filter.selectedHour
                    Text(if (hour == null) report.window.label else stringResource(R.string.timeline_detail_hour,
                        report.window.label, stringResource(R.string.export_hour, hour)),
                        style = styles.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
            YomzanCard(Modifier.fillMaxWidth(), backgroundColor = colors.surfaceVariant, elevation = 0.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(formatBytes(app.totalBytes), style = styles.displayMedium)
                    if (ratio in 0..100) Text(stringResource(R.string.network_per_app, ratio),
                        style = styles.bodyMedium, color = colors.onSurfaceVariant)
                    TransferLine(R.string.network_mobile, app.mobileTotalBytes)
                    TransferLine(R.string.data_filter_wifi, app.wifiTotalBytes)
                    HorizontalDivider(color = colors.outlineVariant)
                    TransferLine(R.string.network_received, app.mobileRxBytes + app.wifiRxBytes)
                    TransferLine(R.string.network_sent, app.mobileTxBytes + app.wifiTxBytes)
                }
            }
            if (!app.isRemoved && !app.isHotspot && !app.packageName.startsWith("system.uid.")) {
                Row(Modifier.fillMaxWidth().toggleable(value = app.isWifiPreferred, enabled = !saving,
                    role = Role.Switch, onValueChange = preferWifi).padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.app_wifi_preferred), style = styles.titleLarge)
                        Text(stringResource(R.string.app_wifi_help), style = styles.bodyMedium, color = colors.onSurfaceVariant)
                    }
                    Switch(checked = app.isWifiPreferred, onCheckedChange = null, enabled = !saving)
                }
                if (failed) Text(stringResource(R.string.network_preference_error), color = colors.error)
                OutlinedButton(onClick = {
                    try {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", app.packageName, null)))
                    } catch (_: RuntimeException) {
                        unavailable = true
                    }
                }, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
                    Text(stringResource(R.string.network_system_settings))
                }
                if (unavailable) Text(stringResource(R.string.network_settings_failed), color = colors.error)
            }
        }
    }
}

@Composable
private fun TransferLine(label: Int, bytes: Long) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(formatBytes(bytes), style = MaterialTheme.typography.titleMedium)
    }
}
