package io.yomzan.app.ui.settings

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.ui.widget.YomzanWidgetUpdater

@Composable
internal fun BackupSheet(onDismiss: () -> Unit, model: BackupViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), model::select)
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream"), model::destination)
    val close = {
        if (!state.busy) {
            model.reset()
            onDismiss()
        }
    }
    fun launchPicker(action: () -> Unit) {
        try { action() }
        catch (_: ActivityNotFoundException) { model.pickerFailed() }
        catch (_: SecurityException) { model.pickerFailed() }
    }
    LaunchedEffect(state.step) {
        if (state.step == BackupStep.RESTORED) runCatching { YomzanWidgetUpdater.updateAll(context) }
    }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !state.busy })
    ModalBottomSheet(onDismissRequest = close, sheetState = sheet,
        containerColor = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.extraLarge) {
        key(state.step) {
            Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
                BackupContent(state, close, model::reset, model::create,
                    pick = { launchPicker { pick.launch(arrayOf("*/*")) } },
                    submit = { password ->
                        if (state.step == BackupStep.CREATE) {
                            model.beforeSave(password)
                            val stamp = DateTimeUtils.nowInIst().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm"))
                            launchPicker { save.launch("Yomzan-$stamp.yomzan") }
                        } else model.inspect(password)
                    }, restore = model::restore)
            }
        }
    }
}
