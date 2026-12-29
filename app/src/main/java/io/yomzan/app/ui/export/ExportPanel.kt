package io.yomzan.app.ui.export

import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.yomzan.app.R
import io.yomzan.app.data.export.ExportRequest
import io.yomzan.app.data.export.ReportPalette
import io.yomzan.app.domain.model.ExportFormat
import io.yomzan.app.domain.model.ReportSnapshot
import io.yomzan.app.domain.model.ReportWindow
import io.yomzan.app.ui.components.YomzanDateRangePickerDialog
import io.yomzan.app.ui.components.YomzanSnackbar
import io.yomzan.app.ui.components.SnackbarType
import kotlinx.coroutines.delay

private const val FEEDBACK_MS = 4500L

@Composable
fun ExportPanel(model: ExportViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val destination = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        model.documentSelected(if (it.resultCode == android.app.Activity.RESULT_OK) it.data?.data else null)
    }

    LaunchedEffect(state.share) {
        val (uri, mime) = state.share ?: return@LaunchedEffect
        try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, context.getString(R.string.export_action_share)))
            model.dismiss()
        } catch (_: Exception) {
            model.failed()
        }
    }
    if (state.busy || state.message != null) {
        Box(Modifier.fillMaxSize().padding(bottom = 96.dp), contentAlignment = Alignment.BottomCenter) {
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 24.dp))
            state.message?.let { message ->
                YomzanSnackbar(true, stringResource(message),
                    if (message == R.string.export_failed) SnackbarType.ERROR else SnackbarType.INFO)
                LaunchedEffect(message) {
                    delay(FEEDBACK_MS)
                    model.dismiss()
                }
            }
        }
    }
    var selectedFormat by rememberSaveable { mutableStateOf(ExportFormat.PDF) }
    val source = state.report ?: return
    var combined by rememberSaveable { mutableStateOf(false) }
    var combinedStart by rememberSaveable(source.window) { mutableLongStateOf(source.window.start) }
    var combinedEnd by rememberSaveable(source.window) { mutableLongStateOf(source.window.end) }
    val report = if (combined) ReportSnapshot.History(ReportWindow(combinedStart, combinedEnd)) else source
    var picking by rememberSaveable { mutableStateOf(false) }
    val history = report is ReportSnapshot.History
    val format = if (history && selectedFormat == ExportFormat.IMAGE) ExportFormat.PDF else selectedFormat
    if (picking) {
        YomzanDateRangePickerDialog(report.window.start, report.window.end - 1, { picking = false }) { start, end ->
            picking = false
            val dates = ReportWindow.dates(start, end)
            if (combined) {
                combinedStart = dates.start
                combinedEnd = dates.end
            } else model.selectRange(source, dates)
        }
        return
    }

    val palette = with(MaterialTheme.colorScheme) {
        ReportPalette(background.toArgb(), onBackground.toArgb(), onSurfaceVariant.toArgb(),
            primary.toArgb(), surfaceVariant.toArgb())
    }
    val request = ExportRequest(report, format, palette)
    ModalBottomSheet(
        onDismissRequest = model::dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)
            .padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.export_dialog_title), style = MaterialTheme.typography.headlineSmall)
            if (source !is ReportSnapshot.History) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!combined, { combined = false }, label = { Text(stringResource(R.string.export_current)) })
                    FilterChip(combined, { combined = true }, label = { Text(stringResource(R.string.export_combined)) })
                }
            }
            val description = when (report) {
                is ReportSnapshot.ScreenTime -> stringResource(R.string.export_screen_count, report.apps.size) +
                    (report.hour?.let { " · " + stringResource(R.string.export_hour, it) } ?: "")
                is ReportSnapshot.Network -> stringResource(R.string.export_network_count, report.summary.appUsageList.size) +
                    (report.filter.selectedHour?.let { " · " + stringResource(R.string.export_hour, it) } ?: "")
                is ReportSnapshot.History -> stringResource(R.string.export_history_desc)
            }
            Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (history) Text(stringResource(R.string.export_all_scope), style = MaterialTheme.typography.bodyMedium)
            val total = when (report) {
                is ReportSnapshot.ScreenTime -> io.yomzan.app.core.util.DateTimeUtils.formatDuration(
                    report.apps.sumOf { it.totalTimeForegroundMillis })
                is ReportSnapshot.Network -> io.yomzan.app.core.util.DataSizeUtils.formatBytes(
                    report.summary.grandTotalBytes)
                is ReportSnapshot.History -> null
            }
            if (total != null) Text(total, style = MaterialTheme.typography.headlineMedium)
            OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.export_dates, report.window.label))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (option in listOf(ExportFormat.PDF, ExportFormat.IMAGE, ExportFormat.CSV)) {
                    if (history && option == ExportFormat.IMAGE) continue
                    val label = when (option) {
                        ExportFormat.PDF -> R.string.export_pdf
                        ExportFormat.IMAGE -> R.string.export_png
                        ExportFormat.CSV -> R.string.export_csv
                    }
                    FilterChip(format == option, { selectedFormat = option }, label = { Text(stringResource(label)) })
                }
            }
            val direct = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
            val location = when {
                !direct -> R.string.export_choose
                format == ExportFormat.IMAGE -> R.string.export_gallery
                else -> R.string.export_downloads
            }
            Text(stringResource(location), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = {
                if (direct) model.export(request, false)
                else {
                    model.requestDocument(request)
                    try {
                        destination.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = request.mime
                            putExtra(Intent.EXTRA_TITLE, request.fileName)
                        })
                    } catch (_: Exception) {
                        model.failed()
                    }
                }
            }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.button_save)) }
            TextButton(onClick = { model.export(request, true) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.export_action_share))
            }
        }
    }
}
