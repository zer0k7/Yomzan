package io.yomzan.app.ui.settings

import android.content.ActivityNotFoundException
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.yomzan.app.core.util.PermissionHelper

@Composable
internal fun TrackingHealthSheet(onDismiss: () -> Unit, model: TrackingHealthViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(model) {
        model.refresh()
        onPauseOrDispose { }
    }
    fun settings(access: Boolean) {
        try {
            if (access) PermissionHelper.openUsageStatsSettings(context) else PermissionHelper.openAppSettings(context)
        } catch (_: ActivityNotFoundException) {
            model.settingsFailed()
        } catch (_: SecurityException) {
            model.settingsFailed()
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            TrackingHealthContent(state, onDismiss, model::sync, model::refresh, ::settings)
        }
    }
}
