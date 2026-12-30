package io.yomzan.app.ui.components

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.yomzan.app.BuildConfig
import io.yomzan.app.R
import io.yomzan.app.core.updater.AppUpdateInfo
import io.yomzan.app.core.updater.Failure
import io.yomzan.app.core.updater.UpdateState
import io.yomzan.app.core.util.DataSizeUtils
import java.io.File

private val Inset = 24.dp
private val SectionGap = 20.dp

@Composable
internal fun UpdateSheet(
    updateState: UpdateState,
    isVisible: Boolean,
    alertsEnabled: Boolean?,
    alertError: Boolean,
    onAlertsChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onDownload: (AppUpdateInfo) -> Unit,
    onInstall: (File) -> Unit,
    onRetry: () -> Unit
) {
    if (!isVisible || updateState == UpdateState.Idle) return
    val context = LocalContext.current
    val ready = updateState as? UpdateState.ReadyToInstall
    var canInstall by remember(ready) { mutableStateOf(false) }
    var accessError by remember(ready) { mutableStateOf(false) }
    if (ready != null) {
        LifecycleResumeEffect(ready) {
            canInstall = context.packageManager.canRequestPackageInstalls()
            if (canInstall) accessError = false
            onPauseOrDispose { }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.extraLarge.copy(bottomStart = CornerSize(0.dp), bottomEnd = CornerSize(0.dp))
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            // Only the release details scroll. Keep the next action within thumb reach.
            key(updateState::class) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                    .padding(horizontal = Inset).padding(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(SectionGap)) {
                    UpdateHeader(updateState, onDismiss, onRetry)
                    when (updateState) {
                        UpdateState.Checking -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        is UpdateState.Downloading -> DownloadProgress(updateState)
                        is UpdateState.UpdateAvailable -> Highlights(updateState.info)
                        is UpdateState.ReadyToInstall -> {
                            if (!canInstall) Text(stringResource(R.string.update_install_access),
                                style = MaterialTheme.typography.bodyMedium)
                            if (accessError) Text(stringResource(R.string.update_install_failed),
                                color = MaterialTheme.colorScheme.error)
                            Highlights(updateState.info)
                        }
                        else -> Unit
                    }
                    if (updateState !is UpdateState.Downloading && updateState != UpdateState.Checking) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ReleaseAlertSetting(alertsEnabled, alertError, onAlertsChange)
                    }
                }
            }
            val action = when (updateState) {
                is UpdateState.UpdateAvailable -> R.string.update_button_download
                is UpdateState.ReadyToInstall -> if (canInstall) R.string.update_button_install else R.string.update_allow_install
                is UpdateState.Error -> R.string.update_retry
                is UpdateState.Downloading -> R.string.update_hide
                else -> null
            }
            if (action != null) {
                val icon = when (updateState) {
                    is UpdateState.UpdateAvailable -> Icons.Outlined.Download
                    is UpdateState.ReadyToInstall -> if (canInstall) Icons.Outlined.InstallMobile else Icons.Outlined.Settings
                    is UpdateState.Downloading -> Icons.Outlined.KeyboardArrowDown
                    else -> Icons.Outlined.Refresh
                }
                Button(
                    modifier = Modifier.padding(horizontal = Inset).fillMaxWidth().heightIn(min = 54.dp),
                    onClick = {
                        when (updateState) {
                            is UpdateState.UpdateAvailable -> onDownload(updateState.info)
                            is UpdateState.ReadyToInstall -> {
                                if (canInstall) onInstall(updateState.apkFile)
                                else accessError = runCatching {
                                    context.startActivity(Intent(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                        Uri.fromParts("package", context.packageName, null)))
                                }.isFailure
                            }
                            is UpdateState.Error -> onRetry()
                            else -> onDismiss()
                        }
                    }
                ) {
                    Icon(icon, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(action), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
private fun UpdateHeader(state: UpdateState, onDismiss: () -> Unit, onRefresh: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val label = when (state) {
        is UpdateState.UpdateAvailable -> stringResource(R.string.update_available_label)
        is UpdateState.ReadyToInstall -> stringResource(R.string.update_ready_title)
        else -> stringResource(R.string.update_source)
    }
    val title = when (state) {
        is UpdateState.UpdateAvailable -> stringResource(R.string.update_available_title, state.info.latestVersion)
        is UpdateState.ReadyToInstall -> stringResource(R.string.update_available_title, state.info.latestVersion)
        is UpdateState.Downloading -> if (state.downloadedBytes == state.info.apkSize)
            stringResource(R.string.update_verifying) else stringResource(R.string.update_downloading, (100 * state.progress).toInt())
        UpdateState.Checking -> stringResource(R.string.update_checking)
        UpdateState.UpToDate -> stringResource(R.string.update_up_to_date)
        is UpdateState.Error -> stringResource(R.string.update_failed_title)
        UpdateState.Idle -> return
    }
    val description = when (state) {
        is UpdateState.UpdateAvailable -> stringResource(R.string.update_available_desc,
            BuildConfig.VERSION_NAME, DataSizeUtils.formatBytes(state.info.apkSize))
        is UpdateState.ReadyToInstall -> stringResource(R.string.update_ready_desc,
            DataSizeUtils.formatBytes(state.info.apkSize))
        is UpdateState.Downloading -> stringResource(R.string.update_progress,
            DataSizeUtils.formatBytes(state.downloadedBytes), DataSizeUtils.formatBytes(state.info.apkSize))
        UpdateState.Checking -> stringResource(R.string.update_check_source)
        UpdateState.UpToDate -> stringResource(R.string.update_up_to_date_desc, BuildConfig.VERSION_NAME)
        is UpdateState.Error -> stringResource(when (state.reason) {
            Failure.CHECK -> R.string.update_failed_desc
            Failure.ASSET -> R.string.update_asset_failed
            Failure.DOWNLOAD -> R.string.update_download_failed
            Failure.INTEGRITY -> R.string.update_integrity_failed
            Failure.INSTALL -> R.string.update_install_failed
        })
        UpdateState.Idle -> return
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Image(painterResource(R.drawable.ic_yomzan_logo), null,
                Modifier.size(48.dp).clip(MaterialTheme.shapes.medium))
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                color = colors.primary, fontWeight = FontWeight.SemiBold)
            if (state is UpdateState.UpdateAvailable || state is UpdateState.ReadyToInstall) {
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Outlined.Refresh, stringResource(R.string.update_check_button), tint = colors.primary)
                }
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Outlined.Close, stringResource(R.string.button_close), tint = colors.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics {
                heading()
                if (state !is UpdateState.Downloading) liveRegion = LiveRegionMode.Polite
            })
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state is UpdateState.ReadyToInstall || state == UpdateState.UpToDate) {
                Icon(Icons.Outlined.CheckCircle, null, Modifier.size(19.dp), tint = colors.primary)
            }
            Text(description, style = MaterialTheme.typography.bodyMedium,
                color = if (state is UpdateState.Error) colors.error else colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun DownloadProgress(state: UpdateState.Downloading) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val track = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape)
        if (state.downloadedBytes == state.info.apkSize) LinearProgressIndicator(track)
        else LinearProgressIndicator(progress = { state.progress }, modifier = track)
        Text(stringResource(R.string.update_background), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Highlights(info: AppUpdateInfo) {
    val context = LocalContext.current
    var failed by remember(info) { mutableStateOf(false) }
    ReleaseSection(stringResource(R.string.update_whats_new), info.releaseNotes.features)
    ReleaseSection(stringResource(R.string.update_fixes), info.releaseNotes.fixes)
    TextButton(onClick = {
        failed = runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.releaseUrl)))
        }.isFailure
    }, contentPadding = PaddingValues(horizontal = 4.dp)) {
        Text(stringResource(R.string.update_full_notes))
        Spacer(Modifier.width(8.dp))
        Icon(Icons.Outlined.OpenInNew, null, Modifier.size(18.dp))
    }
    if (failed) Text(stringResource(R.string.update_browser_failed), color = MaterialTheme.colorScheme.error)
}

@Composable
private fun ReleaseSection(title: String, items: List<String>) {
    if (items.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() })
        items.forEach { item ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.padding(top = 8.dp).size(6.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                val emphasis = item.indexOf(". ").takeIf { it > 0 }?.plus(1) ?: item.indexOf(" — ")
                val strong = MaterialTheme.colorScheme.onSurface
                Text(buildAnnotatedString {
                    append(item)
                    if (emphasis > 0) addStyle(SpanStyle(color = strong, fontWeight = FontWeight.SemiBold), 0, emphasis)
                }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
