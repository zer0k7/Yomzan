package io.yomzan.app.ui.lock

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.domain.model.*

internal data class LockControls(
    val state: AppLockState,
    val authenticate: (LockAction) -> Unit,
    val lockNow: () -> Unit,
    val retry: () -> Unit
)

internal val LocalAppLock = staticCompositionLocalOf<LockControls> { error("Missing lock controls") }

@Composable
private fun LockError(issue: LockIssue?) {
    val message = when (issue) {
        LockIssue.NO_CREDENTIAL -> R.string.lock_credential
        LockIssue.UNAVAILABLE -> R.string.lock_unavailable
        LockIssue.STORAGE -> R.string.lock_storage
        null -> return
    }
    Text(stringResource(message), color = MaterialTheme.colorScheme.error)
}

@Composable
internal fun LockScreen(controls: LockControls) {
    val state = controls.state
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer) {
                Icon(Icons.Outlined.Lock, null, Modifier.padding(20.dp).size(36.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Text(stringResource(R.string.lock_screen), Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Text(stringResource(R.string.lock_hint), textAlign = TextAlign.Center)
            LockError(state.issue)
            if (state.enabled == null && state.issue == null) CircularProgressIndicator()
            else Button(onClick = {
                if (state.enabled == null) controls.retry() else controls.authenticate(LockAction.UNLOCK)
            }, enabled = !state.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(stringResource(if (state.enabled == null) R.string.update_retry else R.string.lock_unlock))
            }
        }
    }
}

@Composable
internal fun LockSettings(controls: LockControls) {
    val state = controls.state
    val enabled = state.enabled == true
    Icon(Icons.Outlined.Lock, null, tint = MaterialTheme.colorScheme.primary)
    Text(stringResource(if (enabled) R.string.lock_enabled else R.string.lock_off),
        style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
    Text(stringResource(R.string.lock_explain))
    Text(stringResource(R.string.lock_privacy), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    LockError(state.issue)
    if (enabled) Button(onClick = controls.lockNow, enabled = !state.busy,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(R.string.lock_now))
    }
    OutlinedButton(onClick = { controls.authenticate(if (enabled) LockAction.DISABLE else LockAction.ENABLE) },
        enabled = !state.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(if (enabled) R.string.lock_disable else R.string.lock_enable))
    }
}
