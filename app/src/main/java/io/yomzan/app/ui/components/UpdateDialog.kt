package io.yomzan.app.ui.components

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.yomzan.app.BuildConfig
import io.yomzan.app.R
import io.yomzan.app.core.updater.AppUpdateInfo
import io.yomzan.app.core.updater.Failure
import io.yomzan.app.core.updater.UpdateState
import io.yomzan.app.core.util.DataSizeUtils
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UpdateDialog(
    updateState: UpdateState,
    isVisible: Boolean,
    onDismiss: () -> Unit,
    onDownload: (AppUpdateInfo) -> Unit,
    onInstall: (File) -> Unit,
    onRetry: () -> Unit
) {
    if (!isVisible || updateState is UpdateState.Idle) return
    val context = LocalContext.current
    val ready = updateState as? UpdateState.ReadyToInstall
    var canInstall by remember(ready) { mutableStateOf(false) }
    var accessError by remember(ready) { mutableStateOf(false) }
    if (ready != null) {
        LifecycleResumeEffect(ready) {
            canInstall = context.packageManager.canRequestPackageInstalls()
            onPauseOrDispose { }
        }
    }
    val title = when (updateState) {
        is UpdateState.UpdateAvailable -> stringResource(R.string.update_available_title, updateState.info.latestVersion)
        is UpdateState.ReadyToInstall -> stringResource(R.string.update_ready_title)
        is UpdateState.Downloading -> stringResource(R.string.update_downloading, (100 * updateState.progress).toInt())
        UpdateState.Checking -> stringResource(R.string.update_checking)
        UpdateState.UpToDate -> stringResource(R.string.update_up_to_date)
        is UpdateState.Error -> stringResource(R.string.update_failed_title)
        UpdateState.Idle -> return
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(0.92f).heightIn(max = 640.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Column(Modifier.padding(horizontal = 22.dp, vertical = 16.dp)) {
                Column(
                    modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(title, style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
                    when (updateState) {
                        is UpdateState.UpdateAvailable -> {
                            val info = updateState.info
                            SupportingText(stringResource(R.string.update_available_desc,
                                BuildConfig.VERSION_NAME, DataSizeUtils.formatBytes(info.apkSize)))
                            Highlights(info)
                        }
                        is UpdateState.ReadyToInstall -> {
                            SupportingText(stringResource(R.string.update_ready_desc, updateState.info.latestVersion))
                            if (!canInstall) SupportingText(stringResource(R.string.update_install_access))
                            if (accessError) Text(stringResource(R.string.update_install_failed), color = MaterialTheme.colorScheme.error)
                            Highlights(updateState.info)
                        }
                        is UpdateState.Downloading -> {
                            LinearProgressIndicator(progress = { updateState.progress }, modifier = Modifier.fillMaxWidth())
                            SupportingText(stringResource(R.string.update_progress,
                                DataSizeUtils.formatBytes(updateState.downloadedBytes),
                                DataSizeUtils.formatBytes(updateState.info.apkSize)))
                        }
                        UpdateState.Checking -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        UpdateState.UpToDate -> SupportingText(stringResource(R.string.update_up_to_date_desc, BuildConfig.VERSION_NAME))
                        is UpdateState.Error -> SupportingText(stringResource(when (updateState.reason) {
                            Failure.CHECK -> R.string.update_failed_desc
                            Failure.ASSET -> R.string.update_asset_failed
                            Failure.DOWNLOAD -> R.string.update_download_failed
                            Failure.INTEGRITY -> R.string.update_integrity_failed
                            Failure.INSTALL -> R.string.update_install_failed
                        }))
                        UpdateState.Idle -> Unit
                    }
                }

                Spacer(Modifier.height(16.dp))
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    val dismiss = when (updateState) {
                        is UpdateState.Downloading -> R.string.update_hide
                        is UpdateState.UpdateAvailable, is UpdateState.ReadyToInstall -> R.string.update_button_later
                        else -> R.string.button_close
                    }
                    TextButton(onClick = onDismiss) { Text(stringResource(dismiss)) }
                    when (updateState) {
                        is UpdateState.UpdateAvailable -> Button(onClick = { onDownload(updateState.info) }) {
                            Text(stringResource(R.string.update_button_download))
                        }
                        is UpdateState.ReadyToInstall -> Button(onClick = {
                            if (canInstall) {
                                onInstall(updateState.apkFile)
                            } else {
                                val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.fromParts("package", context.packageName, null))
                                accessError = runCatching { context.startActivity(intent) }.isFailure
                            }
                        }) {
                            Text(stringResource(if (canInstall) R.string.update_button_install else R.string.update_allow_install))
                        }
                        is UpdateState.Error -> Button(onClick = onRetry) { Text(stringResource(R.string.update_retry)) }
                        else -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun SupportingText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    }) {
        Text(stringResource(R.string.update_full_notes))
    }
    if (failed) SupportingText(stringResource(R.string.update_browser_failed))
}

@Composable
private fun ReleaseSection(title: String, items: List<String>) {
    if (items.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { heading() })
        items.forEach { item ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.padding(top = 8.dp).size(5.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                Text(buildAnnotatedString {
                    append(item)
                    val split = item.indexOf(" — ")
                    if (split > 0) addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), 0, split)
                }, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
