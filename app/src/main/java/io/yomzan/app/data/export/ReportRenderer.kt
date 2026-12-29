package io.yomzan.app.data.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import android.text.TextUtils
import io.yomzan.app.R
import io.yomzan.app.core.util.DataSizeUtils.formatBytes
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.core.util.DateTimeUtils.formatDuration
import io.yomzan.app.domain.model.ReportSnapshot
import java.io.OutputStream

data class ReportPalette(val paper: Int, val ink: Int, val muted: Int, val accent: Int, val panel: Int)

internal class ReportRenderer(
    private val context: Context,
    private val report: ReportSnapshot,
    private val colors: ReportPalette,
    history: CombinedHistory? = null
) {
    private companion object {
        const val WIDTH = 595
        const val HEIGHT = 842
        const val MARGIN = 36f
        const val LOGO_SIZE = 24
        const val LOGO_TOP = 21
        const val LOGO_GAP = 7f
        const val LOGO_RADIUS = 6f
        const val RIGHT = WIDTH - MARGIN
        const val ROW_START = 224
        const val ROW_HEIGHT = 48
        const val FOOTER = 42
        const val PAGE_SIZE = (HEIGHT - ROW_START - FOOTER) / ROW_HEIGHT
        const val MAX_IMAGE_HEIGHT = 8192
        const val IMAGE_SCALE = 2f
    }

    private data class Row(val label: String, val detail: String, val value: String, val amount: Long)
    private data class Section(
        val title: String, val total: String, val detail: String, val rows: List<Row>,
        val column: Int, val count: Int = R.string.export_apps
    ) {
        val peak = rows.maxOfOrNull { it.amount }?.coerceAtLeast(1L) ?: 1L
    }
    private val sections: List<Section>
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val logo = context.getDrawable(R.drawable.ic_yomzan_logo)?.apply {
        setBounds(MARGIN.toInt(), LOGO_TOP, MARGIN.toInt() + LOGO_SIZE, LOGO_TOP + LOGO_SIZE)
    }
    private val logoMask = android.graphics.Path().apply {
        logo?.bounds?.let { bounds ->
            addRoundRect(android.graphics.RectF(bounds), LOGO_RADIUS, LOGO_RADIUS, android.graphics.Path.Direction.CW)
        }
    }

    init {
        val removed = context.getString(R.string.category_removed)
        sections = when (report) {
            is ReportSnapshot.ScreenTime -> {
                val rows = report.apps.map {
                    val secondary = when {
                        it.isRemoved -> removed
                        report.hour != null -> it.packageName
                        else -> context.getString(R.string.export_launches, it.launchCount)
                    }
                    Row(it.appLabel, secondary, formatDuration(it.totalTimeForegroundMillis), it.totalTimeForegroundMillis)
                }
                listOf(Section(context.getString(R.string.comparison_screen_time),
                    formatDuration(rows.sumOf { it.amount }),
                    report.hour?.let { context.getString(R.string.export_hour, it) }
                        ?: context.getString(R.string.export_launches, report.apps.sumOf { it.launchCount }),
                    rows, R.string.report_total_time))
            }
            is ReportSnapshot.Network -> {
                val data = report.summary
                val rows = data.appUsageList.map {
                    Row(appName(it.appLabel, it.isRemoved && it.packageName != "system.uid.removed"),
                        networkSplit(it.wifiTotalBytes, it.mobileTotalBytes), formatBytes(it.totalBytes), it.totalBytes)
                }
                listOf(Section(context.getString(R.string.data_title), formatBytes(data.grandTotalBytes),
                    (report.filter.selectedHour?.let { context.getString(R.string.export_hour, it) + " · " } ?: "") +
                        networkSplit(data.totalWifiBytes, data.totalMobileBytes), rows, R.string.data_total_bandwidth))
            }
            is ReportSnapshot.History -> combinedSections(requireNotNull(history))
        }
    }

    private fun appName(name: String, removed: Boolean) =
        if (removed) context.getString(R.string.export_removed, name) else name

    private fun combinedSections(history: CombinedHistory): List<Section> {
        val missing = context.getString(R.string.export_missing)
        val time = history.days.mapNotNull { it.time }.takeIf { it.isNotEmpty() }?.sum()?.let { formatDuration(it) } ?: missing
        val launches = if (history.days.any { it.time != null })
            context.getString(R.string.export_launches, history.days.sumOf { it.launches }) else missing
        val hasData = history.days.any { it.bytes != null }
        val daily = history.days.map { day ->
            val bytes = day.bytes?.let { formatBytes(it) } ?: missing
            Row(DateTimeUtils.formatDate(day.date.atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()),
                if (day.time == null) bytes else context.getString(R.string.export_day_activity, day.launches, bytes),
                day.time?.let { formatDuration(it) } ?: missing, day.time ?: 0L)
        }
        val activity = history.apps.values.filter { it.time > 0 || it.launches > 0 }
            .sortedByDescending { it.time }.map {
                Row(appName(it.label, it.removed), context.getString(R.string.export_launches, it.launches),
                    formatDuration(it.time), it.time)
            }
        val traffic = history.apps.filterValues { it.bytes > 0 }.map { (pkg, app) ->
            Row(appName(app.label, app.removed && pkg != "system.uid.removed"),
                networkSplit(app.wifi, app.mobile), formatBytes(app.bytes), app.bytes)
        }.toMutableList()
        val unassigned = history.unassignedWifi + history.unassignedMobile
        if (unassigned > 0) {
            traffic += Row(context.getString(R.string.export_unassigned),
                networkSplit(history.unassignedWifi, history.unassignedMobile), formatBytes(unassigned), unassigned)
        }
        traffic.sortByDescending { it.amount }
        return listOf(
            Section(context.getString(R.string.nav_timeline), time, launches, daily, R.string.report_total_time, R.string.export_recorded_days),
            Section(context.getString(R.string.nav_report), launches, time, activity, R.string.report_total_time),
            Section(context.getString(R.string.data_title), if (hasData) formatBytes(history.mobile + history.wifi) else missing,
                if (hasData) networkSplit(history.wifi, history.mobile) else "",
                traffic, R.string.data_total_bandwidth, R.string.export_sources)
        )
    }

    private fun networkSplit(wifi: Long, mobile: Long) =
        context.getString(R.string.export_split, formatBytes(wifi), formatBytes(mobile))

    fun pdf(output: OutputStream) {
        val document = PdfDocument()
        try {
            val pages = sections.flatMap { section ->
                section.rows.chunked(PAGE_SIZE).ifEmpty { listOf(emptyList()) }.map { section to it }
            }
            pages.forEachIndexed { index, (section, items) ->
                val page = document.startPage(PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, index + 1).create())
                try {
                    draw(page.canvas, HEIGHT, section, items, index + 1, pages.size)
                } finally {
                    document.finishPage(page)
                }
            }
            document.writeTo(output)
        } finally {
            document.close()
        }
    }

    fun png(output: OutputStream) {
        val section = sections.single()
        val rows = section.rows
        val height = ROW_START + ROW_HEIGHT * rows.size.coerceAtLeast(1) + FOOTER
        val scale = minOf(IMAGE_SCALE, MAX_IMAGE_HEIGHT.toFloat() / height)
        val bitmap = Bitmap.createBitmap((WIDTH * scale).toInt(), (height * scale).toInt(), Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.scale(scale, scale)
            draw(canvas, height, section, rows, 1, 1)
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
        } finally {
            bitmap.recycle()
        }
    }

    private fun draw(canvas: Canvas, height: Int, section: Section, items: List<Row>, page: Int, pages: Int) {
        val (title, total, detail, rows, column) = section
        fun text(value: String, x: Float, y: Float, size: Float, color: Int = colors.ink,
                 bold: Boolean = false, right: Boolean = false, width: Float = RIGHT - MARGIN) {
            paint.textSize = size
            paint.color = color
            paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            paint.textAlign = if (right) Paint.Align.RIGHT else Paint.Align.LEFT
            val label = TextUtils.ellipsize(value, paint, width, TextUtils.TruncateAt.END)
            canvas.drawText(label.toString(), x, y, paint)
        }
        canvas.drawColor(colors.paper)
        paint.color = colors.accent
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), 5f, paint)
        logo?.let {
            val save = canvas.save()
            canvas.clipPath(logoMask)
            it.draw(canvas)
            canvas.restoreToCount(save)
        }
        val brandLeft = if (logo == null) MARGIN else MARGIN + LOGO_SIZE + LOGO_GAP
        text(context.getString(R.string.app_name), brandLeft, 39f, 16f, bold = true)
        text(context.getString(R.string.export_dates, report.window.label), RIGHT, 39f, 12f, colors.muted, right = true)
        paint.color = colors.panel
        canvas.drawRoundRect(MARGIN, 58f, RIGHT, 171f, 14f, 14f, paint)
        text(title, MARGIN + 18, 84f, 13f, colors.muted, true)
        text(total, MARGIN + 18, 126f, 34f, bold = true)
        text(detail, MARGIN + 18, 153f, 12f, colors.muted)
        text(context.getString(section.count, rows.size), MARGIN, 206f, 14f, bold = true)
        text(context.getString(column), RIGHT, 206f, 12f, colors.muted, right = true)
        items.forEachIndexed { index, row ->
            val y = (ROW_START + index * ROW_HEIGHT).toFloat()
            text(row.label, MARGIN, y + 12, 14f, bold = true, width = RIGHT - MARGIN - 145)
            text(row.value, RIGHT, y + 12, 14f, bold = true, right = true, width = 140f)
            text(row.detail, MARGIN, y + 28, 11f, colors.muted, width = 290f)
            val left = RIGHT - 208f
            paint.color = colors.panel
            canvas.drawRoundRect(left, y + 22, RIGHT, y + 28, 3f, 3f, paint)
            paint.color = colors.accent
            canvas.drawRoundRect(left, y + 22, left + (RIGHT - left) * row.amount / section.peak, y + 28, 3f, 3f, paint)
        }
        if (items.isEmpty()) text(context.getString(R.string.export_empty), MARGIN, ROW_START + 16f, 14f)
        text(context.getString(R.string.export_page, page, pages), RIGHT, height - 20f, 11f, colors.muted, right = true)
    }
}
