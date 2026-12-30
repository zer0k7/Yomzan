package io.yomzan.app.ui.datausage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import io.yomzan.app.ui.components.AppIconView

@Composable
internal fun SilentDrainSheet(state: DrainState, retry: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        DrainContent(state, retry, onDismiss,
            openSettings = { openDataSettings(context, it) },
            icon = { AppIconView(it.packageName, it.label, false) })
    }
}

private fun openDataSettings(context: Context, pkg: String): Boolean {
    val uri = Uri.fromParts("package", pkg, null)
    for (action in listOf(Settings.ACTION_IGNORE_BACKGROUND_DATA_RESTRICTIONS_SETTINGS,
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS)) {
        try {
            context.startActivity(Intent(action, uri))
            return true
        } catch (_: android.content.ActivityNotFoundException) {
            // Some launchers only expose app info.
        } catch (_: SecurityException) {
            // A device policy can restrict access to the data panel.
        }
    }
    return false
}
