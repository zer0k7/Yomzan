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
import kotlinx.coroutines.flow.first
import javax.inject.Inject

internal class EmptyHistory : Exception()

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
        if (report is ReportSnapshot.History) {
            when (request.format) {
                ExportFormat.PDF -> {
                    val history = CombinedHistory()
                    forEachDay(report.window, history::add)
                    ReportRenderer(context, report, request.palette, history).pdf(output)
                }
                ExportFormat.CSV -> {
                    val writer = output.bufferedWriter()
                    writer.historyHeader()
                    forEachDay(report.window) { it.writeCsv(writer) }
                    writer.flush()
                }
                ExportFormat.IMAGE -> error("Combined history supports only PDF and CSV")
            }
            return
        }
        when (request.format) {
            ExportFormat.PDF -> ReportRenderer(context, report, request.palette).pdf(output)
            ExportFormat.IMAGE -> ReportRenderer(context, report, request.palette).png(output)
            ExportFormat.CSV -> {
                val writer = output.bufferedWriter()
                writer.writeReportCsv(report)
                writer.flush()
            }
        }
    }

    // Stream one day at a time so years of records fit on low-memory devices.
    private suspend fun forEachDay(window: ReportWindow, consume: (SavedDay) -> Unit) {
        var found = false
        val totals = networkDao.getDailySummariesForRange(window.start, window.end).first()
            .associateBy { it.dateStartEpochMillis }
        for (date in DateTimeUtils.getDaysInRange(window.start, window.end)) {
            val start = date.atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()
            if (start > System.currentTimeMillis()) break
            val day = SavedDay(date, usageDao.getUsageForDateDirect(start),
                networkDao.getAppUsagesForRangeDirect(start, DateTimeUtils.getEndOfDay(start)), totals[start])
            if (day.hasRecords) {
                consume(day)
                found = true
            }
        }
        if (!found) throw EmptyHistory()
    }
}
