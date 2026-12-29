package io.yomzan.app.data.export

import io.yomzan.app.domain.model.ReportSnapshot
import java.io.Writer

internal fun Writer.csvRow(vararg fields: Any?) {
    append(fields.joinToString(",") { field ->
        val value = field?.toString().orEmpty()
        val escaped = value.replace("\"", "\"\"")
        val guard = if (field is String && value.trimStart().firstOrNull() in setOf('=', '+', '-', '@')) "'" else ""
        "\"$guard$escaped\""
    })
    append("\r\n")
}

internal fun Writer.writeReportCsv(report: ReportSnapshot) {
    val start = report.window.firstDate
    val end = report.window.lastDate
    when (report) {
        is ReportSnapshot.ScreenTime -> {
            csvRow("start_ist", "end_ist", "hour_ist", "package", "app", "category", "removed", "screen_ms", "launches")
            for (app in report.apps) {
                csvRow(start, end, report.hour, app.packageName, app.appLabel, app.category, app.isRemoved,
                    app.totalTimeForegroundMillis, app.launchCount.takeIf { report.hour == null })
            }
        }
        is ReportSnapshot.Network -> {
            csvRow("start_ist", "end_ist", "hour_ist", "package", "app", "removed", "wifi_rx_bytes", "wifi_tx_bytes",
                "mobile_rx_bytes", "mobile_tx_bytes", "total_bytes")
            for (app in report.summary.appUsageList) {
                csvRow(start, end, report.filter.selectedHour, app.packageName, app.appLabel, app.isRemoved, app.wifiRxBytes, app.wifiTxBytes,
                    app.mobileRxBytes, app.mobileTxBytes, app.totalBytes)
            }
        }
        is ReportSnapshot.History -> error("History must be streamed from Room")
    }
}
