package io.yomzan.app.ui.settings

import android.appwidget.AppWidgetManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.yomzan.app.domain.model.UserSettings
import io.yomzan.app.ui.widget.*

@Composable
internal fun WidgetPicker(settings: UserSettings, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var manual by remember { mutableStateOf(false) }
    var installed by remember { mutableStateOf(emptyMap<Int, Face>()) }
    LifecycleResumeEffect(context) {
        installed = YomzanWidgetUpdater.installed(context)
        manual = !AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported
        onPauseOrDispose { }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        WidgetGallery(
            installed = installed.values,
            manual = manual,
            onPin = { manual = !YomzanWidgetUpdater.requestPin(context, it) },
            onRefresh = { YomzanWidgetUpdater.updateAll(context) },
            onDismiss = onDismiss
        ) { face ->
            val config = LocalConfiguration.current
            val preview = remember(face, settings, config.uiMode, config.fontScale, config.densityDpi) {
                sampleWidget(context, face, settings)
            }
            Image(preview.bitmap.asImageBitmap(), preview.description.toString(),
                Modifier.aspectRatio(preview.width / preview.height).background(
                    Color(context.getColor(preview.backgroundColor)), MaterialTheme.shapes.large))
        }
    }
}
