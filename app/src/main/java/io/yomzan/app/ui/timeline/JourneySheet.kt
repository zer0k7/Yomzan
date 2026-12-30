package io.yomzan.app.ui.timeline

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.yomzan.app.domain.model.AppJourney
import io.yomzan.app.domain.model.TimelineData
import io.yomzan.app.domain.model.journey
import io.yomzan.app.ui.components.AppIconView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun JourneySheet(day: TimelineData, hour: Int?, close: () -> Unit, onApp: (String) -> Unit) {
    val journey by produceState<AppJourney?>(null, day, hour) {
        value = withContext(Dispatchers.Default) { day.journey(hour) }
    }
    ModalBottomSheet(onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface) {
        JourneyContent(journey, day.startEpochMillis, hour, close, onApp) { app ->
            AppIconView(app.packageName, app.appLabel, app.isRemoved, size = 36.dp)
        }
    }
}
