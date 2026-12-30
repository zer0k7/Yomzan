package io.yomzan.app.ui.datausage

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import io.yomzan.app.domain.model.ReportSnapshot
import io.yomzan.app.ui.components.AppIconView

@Composable
internal fun SpikeSheet(
    state: SpikeState, close: () -> Unit, retry: () -> Unit, export: (ReportSnapshot.Network) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        SpikeContent(state, close, retry, export) { AppIconView(it.packageName, it.label, false) }
    }
}
