package io.yomzan.app.ui.settings

import android.appwidget.AppWidgetManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.yomzan.app.R
import io.yomzan.app.domain.model.UserSettings
import io.yomzan.app.ui.widget.*

private val Face.description: Int get() = when (this) {
    Face.DASHBOARD -> R.string.widget_dashboard_desc
    Face.GOAL -> R.string.widget_goal_desc
    Face.ZEN -> R.string.widget_zen_desc
    Face.COMMAND -> R.string.widget_command_center_desc
    Face.TIMELINE -> R.string.widget_timeline_desc
    Face.DATA -> R.string.widget_data_desc
    Face.HABITS -> R.string.widget_habits_desc
    Face.PILL -> R.string.widget_pill_desc
}

@Composable
internal fun WidgetPicker(settings: UserSettings) {
    val context = LocalContext.current
    var selected by rememberSaveable { mutableStateOf(Face.DASHBOARD) }
    var manual by remember { mutableStateOf(false) }
    var refreshed by remember { mutableStateOf(false) }
    var installed by remember { mutableStateOf(emptyMap<Int, Face>()) }
    LifecycleResumeEffect(context) {
        installed = YomzanWidgetUpdater.installed(context)
        manual = !AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported
        onPauseOrDispose { }
    }
    Text(stringResource(R.string.widgets_title), style = MaterialTheme.typography.headlineSmall)
    Text(stringResource(R.string.widget_sample), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    val preview = remember(selected, settings, LocalConfiguration.current.uiMode) {
        sampleWidget(context, selected, settings)
    }
    Box(Modifier.fillMaxWidth().height(184.dp).background(MaterialTheme.colorScheme.surfaceVariant,
        MaterialTheme.shapes.extraLarge).padding(12.dp), contentAlignment = Alignment.Center) {
        Image(preview.bitmap.asImageBitmap(), preview.description.toString(),
            Modifier.aspectRatio(preview.width / preview.height).background(
                Color(context.getColor(preview.backgroundColor)), MaterialTheme.shapes.large))
    }
    Text(stringResource(selected.description), style = MaterialTheme.typography.bodyLarge)
    val count = installed.values.count { it == selected }
    if (count > 0) Text(stringResource(R.string.widget_pinned, count), color = MaterialTheme.colorScheme.primary)
    Column {
        for (row in Face.entries.chunked(2)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (face in row) {
                    FilterChip(selected == face, onClick = { selected = face },
                        label = { Text(stringResource(face.title)) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp))
                }
            }
        }
    }
    if (manual) {
        Text(stringResource(R.string.widget_manual))
    } else {
        Button(onClick = { manual = !YomzanWidgetUpdater.requestPin(context, selected) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
            Text(stringResource(R.string.widget_add))
        }
    }
    if (installed.isNotEmpty()) {
        TextButton(onClick = {
            YomzanWidgetUpdater.updateAll(context)
            refreshed = true
        }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(if (refreshed) R.string.widget_refresh_requested else R.string.widget_refresh))
        }
    }
}
