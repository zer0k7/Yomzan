package io.yomzan.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DataSizeUtils.formatBytes
import io.yomzan.app.domain.model.DataUsageInfo
import io.yomzan.app.domain.model.ReportSnapshot

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DataAppDetailBottomSheet(
    app: DataUsageInfo,
    report: ReportSnapshot.Network,
    saving: Boolean,
    failed: Boolean,
    preferWifi: (Boolean) -> Unit,
    onDismissRequest: () -> Unit
) {
    val busy by rememberUpdatedState(saving)
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !busy })
    ModalBottomSheet(onDismissRequest = { if (!saving) onDismissRequest() }, sheetState = state,
        containerColor = MaterialTheme.colorScheme.surface) {
        DataAppContent(app, report, saving, failed, preferWifi, onDismissRequest)
    }
}

@Composable
internal fun DataAppContent(
    app: DataUsageInfo, report: ReportSnapshot.Network, saving: Boolean, failed: Boolean,
    preferWifi: (Boolean) -> Unit, close: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val styles = MaterialTheme.typography
    val installed = !app.isRemoved && !app.isHotspot && !app.packageName.startsWith("system.uid.")
    val hour = report.filter.selectedHour
    val period = if (hour == null) report.window.label else stringResource(R.string.timeline_detail_hour,
        report.window.label, stringResource(R.string.export_hour, hour))
    Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            .padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            AppIdentity(app.packageName, app.appLabel, app.isRemoved, period, showPackage = installed)
            Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(formatBytes(app.totalBytes), style = styles.displaySmall)
                    val total = report.summary.grandTotalBytes
                    if (total > 0 && app.totalBytes <= total) {
                        val ratio = (100.0 * app.totalBytes / total).toInt()
                        Text(stringResource(R.string.network_per_app, ratio),
                            style = styles.bodyMedium, color = colors.onSurfaceVariant)
                    }
                    if (app.totalBytes > 0) {
                        Row(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape),
                            horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            if (app.mobileTotalBytes > 0) Box(Modifier.weight(app.mobileTotalBytes.toFloat())
                                .fillMaxHeight().background(colors.primary))
                            if (app.wifiTotalBytes > 0) Box(Modifier.weight(app.wifiTotalBytes.toFloat())
                                .fillMaxHeight().background(colors.tertiary))
                        }
                    }
                    TransferLine(R.string.network_mobile, app.mobileTotalBytes, colors.primary)
                    TransferLine(R.string.data_filter_wifi, app.wifiTotalBytes, colors.tertiary)
                    HorizontalDivider(color = colors.outlineVariant)
                    TransferLine(R.string.network_received, app.mobileRxBytes + app.wifiRxBytes)
                    TransferLine(R.string.network_sent, app.mobileTxBytes + app.wifiTxBytes)
                }
            }
            if (installed) {
                PreferenceSwitch(R.string.app_wifi_preferred, R.string.app_wifi_help,
                    app.isWifiPreferred, !saving, preferWifi)
                if (failed) Text(stringResource(R.string.network_preference_error), color = colors.error)
                AndroidAppActions(app.packageName, saving, showTimer = false)
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
        Button(onClick = close, enabled = !saving,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp).heightIn(min = 48.dp)) {
            Text(stringResource(if (saving) R.string.onboarding_saving else R.string.button_done))
        }
    }
}

@Composable
private fun TransferLine(label: Int, bytes: Long, dot: androidx.compose.ui.graphics.Color? = null) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (dot != null) Box(Modifier.size(10.dp).background(dot, CircleShape))
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(formatBytes(bytes), style = MaterialTheme.typography.titleMedium)
    }
}
