package io.yomzan.app.data.export

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.data.local.dao.NetworkUsageDao
import io.yomzan.app.data.local.dao.UsageDao
import io.yomzan.app.domain.model.ExportFormat
import io.yomzan.app.domain.model.ReportSnapshot
import io.yomzan.app.domain.model.ReportWindow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.io.Writer
import javax.inject.Inject

data class ExportRequest(val report: ReportSnapshot, val format: ExportFormat, val palette: ReportPalette) {
    val mime get() = when (format) {
        ExportFormat.PDF -> "application/pdf"
        ExportFormat.IMAGE -> "image/png"
        ExportFormat.CSV -> "text/csv"
    }
    val fileName: String get() {
        val dates = report.window
        val range = if (dates.firstDate == dates.lastDate) dates.firstDate.toString() else "${dates.firstDate}_${dates.lastDate}"
        val kind = when (report) {
            is ReportSnapshot.ScreenTime -> "screen-time"
            is ReportSnapshot.Network -> "data"
            is ReportSnapshot.History -> "history"
        }
        val extension = if (format == ExportFormat.IMAGE) "png" else format.name.lowercase()
        return "Yomzan-$kind-$range.$extension"
    }
}

class ReportStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val usageDao: UsageDao,
    private val networkDao: NetworkUsageDao
) {
    private val resolver get() = context.contentResolver

    suspend fun write(request: ExportRequest, share: Boolean, document: Uri?): Uri = withContext(Dispatchers.IO) {
        when {
            share -> {
                val directory = File(context.cacheDir, "reports").apply { mkdirs() }
                val file = File.createTempFile("Yomzan-", "-${request.fileName}", directory)
                try {
                    file.outputStream().use { render(request, it) }
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                } catch (failure: Exception) {
                    file.delete()
                    throw failure
                }
            }
            document != null -> {
                requireNotNull(resolver.openOutputStream(document, "wt")).use { render(request, it) }
                document
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> publish(request)
            else -> error("Missing document destination")
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun publish(request: ExportRequest): Uri {
        val image = request.format == ExportFormat.IMAGE
        val collection = if (image) MediaStore.Images.Media.EXTERNAL_CONTENT_URI else MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val folder = if (image) Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_DOWNLOADS
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, request.fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, request.mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/Yomzan")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = requireNotNull(resolver.insert(collection, values))
        try {
            requireNotNull(resolver.openOutputStream(uri)).use { render(request, it) }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            check(resolver.update(uri, values, null, null) == 1)
            return uri
        } catch (failure: Exception) {
            resolver.delete(uri, null, null)
            throw failure
        }
    }

    private suspend fun render(request: ExportRequest, output: OutputStream) {
        val report = request.report
        when (request.format) {
            ExportFormat.PDF -> ReportRenderer(context, report, request.palette).pdf(output)
            ExportFormat.IMAGE -> ReportRenderer(context, report, request.palette).png(output)
            ExportFormat.CSV -> {
                val writer = output.bufferedWriter()
                if (report is ReportSnapshot.History) writeHistory(writer, report.window)
                else writer.writeReportCsv(report)
                writer.flush()
            }
        }
    }

    // Stream one day at a time so years of records fit on low-memory devices.
    private suspend fun writeHistory(writer: Writer, window: ReportWindow) {
        writer.csvRow("date_ist", "package", "app", "removed", "screen_ms", "launches",
            "wifi_rx_bytes", "wifi_tx_bytes", "mobile_rx_bytes", "mobile_tx_bytes")
        for (date in DateTimeUtils.getDaysInRange(window.start, window.end)) {
            val start = date.atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()
            val screen = usageDao.getUsageForDateDirect(start).associateBy { it.packageName }
            val data = networkDao.getAppUsagesForRangeDirect(start, DateTimeUtils.getEndOfDay(start))
                .associateBy { it.packageName }
            for (pkg in screen.keys + data.keys) {
                val app = screen[pkg]
                val bytes = data[pkg]
                writer.csvRow(date, pkg, app?.appLabel ?: bytes?.appLabel, app?.isRemoved == true || bytes?.isRemoved == true,
                    app?.foregroundTimeMillis, app?.launchCount, bytes?.wifiRxBytes, bytes?.wifiTxBytes,
                    bytes?.mobileRxBytes, bytes?.mobileTxBytes)
            }
        }
    }
}
