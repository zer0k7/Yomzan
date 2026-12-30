package io.yomzan.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.data.backup.BackupCipher
import io.yomzan.app.data.backup.BackupInfo

internal enum class BackupStep { HOME, CREATE, UNLOCK, REVIEW, SAVED, RESTORED }
internal data class BackupState(
    val step: BackupStep = BackupStep.HOME,
    val info: BackupInfo? = null,
    val busy: Boolean = false,
    val error: Int? = null
)

private val actionSize = Modifier.fillMaxWidth().heightIn(min = 52.dp)

@Composable
internal fun BackupContent(
    state: BackupState, close: () -> Unit, back: () -> Unit, create: () -> Unit,
    pick: () -> Unit, submit: (String) -> Unit, restore: () -> Unit
) {
    val step = state.step
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val complete = step == BackupStep.SAVED || step == BackupStep.RESTORED
    val title = when (step) {
        BackupStep.HOME -> R.string.backup_home
        BackupStep.CREATE -> R.string.backup_password_title
        BackupStep.UNLOCK -> R.string.backup_unlock_title
        BackupStep.REVIEW -> R.string.backup_review_title
        BackupStep.SAVED -> R.string.backup_saved
        BackupStep.RESTORED -> R.string.backup_restored
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (step != BackupStep.HOME && !complete) {
                IconButton(onClick = back, enabled = !state.busy) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.backup_back))
                }
            } else {
                Box(Modifier.size(48.dp).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(if (complete) Icons.Outlined.Check else Icons.Outlined.Lock, null, tint = colors.onPrimaryContainer)
                }
            }
            Text(stringResource(title), Modifier.weight(1f).semantics { heading() },
                style = type.headlineSmall, fontWeight = FontWeight.Bold)
            if (!complete) IconButton(onClick = close, enabled = !state.busy) {
                Icon(Icons.Outlined.Close, stringResource(R.string.button_close))
            }
        }
        state.error?.let {
            Text(stringResource(it), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = type.bodyMedium, color = colors.error)
        }
        if (state.busy) {
            val label = when (step) {
                BackupStep.CREATE -> R.string.backup_writing
                BackupStep.REVIEW -> R.string.backup_applying
                else -> R.string.backup_checking
            }
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(stringResource(label), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        } else when (step) {
            BackupStep.HOME -> {
                Text(stringResource(R.string.backup_intro), style = type.bodyLarge)
                Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    Included(Icons.Outlined.History, R.string.backup_history, R.string.backup_history_detail)
                    Included(Icons.Outlined.Flag, R.string.backup_goals, R.string.backup_goals_detail)
                    Included(Icons.Outlined.Tune, R.string.backup_settings, R.string.backup_settings_detail)
                }
                Text(stringResource(R.string.backup_device_note), style = type.bodySmall, color = colors.onSurfaceVariant)
                Button(onClick = create, modifier = actionSize) {
                    Icon(Icons.Outlined.FileDownload, null)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.backup_create))
                }
                OutlinedButton(onClick = pick, modifier = actionSize) {
                    Icon(Icons.Outlined.Restore, null)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.backup_pick))
                }
            }
            BackupStep.CREATE, BackupStep.UNLOCK -> PasswordEntry(step == BackupStep.CREATE, submit)
            BackupStep.REVIEW -> {
                BackupSummary(requireNotNull(state.info))
                Text(stringResource(R.string.backup_replace_note), style = type.bodyMedium)
                Button(onClick = restore, modifier = actionSize,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError)) {
                    Text(stringResource(R.string.backup_replace))
                }
                OutlinedButton(onClick = close, modifier = actionSize) { Text(stringResource(R.string.button_cancel)) }
            }
            BackupStep.SAVED, BackupStep.RESTORED -> {
                state.info?.let { BackupSummary(it) }
                Text(stringResource(if (step == BackupStep.SAVED) R.string.backup_saved_hint else R.string.backup_restored_hint))
                Button(onClick = close, modifier = actionSize) { Text(stringResource(R.string.button_done)) }
            }
        }
    }
}

@Composable
private fun Included(icon: ImageVector, title: Int, detail: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(icon, null, Modifier.padding(top = 2.dp), tint = MaterialTheme.colorScheme.primary)
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(detail), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun BackupSummary(info: BackupInfo) {
    val colors = MaterialTheme.colorScheme
    val range = when {
        info.first == null || info.last == null -> stringResource(R.string.backup_no_history)
        info.first == info.last -> DateTimeUtils.formatDate(info.first)
        else -> stringResource(R.string.backup_range, DateTimeUtils.formatDate(info.first), DateTimeUtils.formatDate(info.last))
    }
    Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.primary.copy(alpha = 0.09f),
        contentColor = colors.onSurface) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.backup_created, DateTimeUtils.formatDateTime(info.created)),
                style = MaterialTheme.typography.labelLarge, color = colors.primary)
            Text(range, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            HorizontalDivider(color = colors.outlineVariant)
            Text(stringResource(R.string.backup_day_counts, info.screenDays, info.dataDays))
            Text(stringResource(R.string.backup_goal_count, info.appGoals))
        }
    }
}

@Composable
private fun PasswordEntry(creating: Boolean, submit: (String) -> Unit) {
    // Never persist passwords in a saved instance state or navigation argument.
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    val mismatch = repeat.isNotEmpty() && password != repeat
    val valid = if (creating) password.length >= BackupCipher.MIN_PASSWORD && password.isNotBlank() && password == repeat
        else password.isNotEmpty()
    Text(if (creating) stringResource(R.string.backup_password_hint, BackupCipher.MIN_PASSWORD)
        else stringResource(R.string.backup_unlock_hint))
    PasswordField(R.string.backup_password, password, next = creating) { password = it }
    if (creating) {
        PasswordField(R.string.backup_confirm_password, repeat, error = mismatch) { repeat = it }
        if (mismatch) Text(stringResource(R.string.backup_mismatch), color = MaterialTheme.colorScheme.error)
        Text(stringResource(R.string.backup_destination), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Button(onClick = {
        submit(password)
        password = ""
        repeat = ""
    }, enabled = valid, modifier = actionSize) {
        Text(stringResource(if (creating) R.string.backup_save else R.string.backup_preview))
    }
}

@Composable
private fun PasswordField(label: Int, value: String, next: Boolean = false, error: Boolean = false, change: (String) -> Unit) {
    var show by remember { mutableStateOf(false) }
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(stringResource(label)) },
        singleLine = true, isError = error, shape = MaterialTheme.shapes.large,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = if (next) ImeAction.Next else ImeAction.Done),
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { show = !show }) {
                Icon(if (show) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    stringResource(if (show) R.string.backup_hide_password else R.string.backup_show_password))
            }
        })
}
