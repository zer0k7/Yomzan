package io.yomzan.app.data.export

import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.data.local.entity.AppDataUsageEntity
import io.yomzan.app.data.local.entity.AppUsageEntity
import io.yomzan.app.domain.model.ReportSnapshot
import io.yomzan.app.domain.model.ReportWindow
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.time.LocalDate

class CombinedPdfTest {
    @Test fun reopensPaginatedTimelineAndBothAppSections() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val start = LocalDate.of(2026, 1, 26)
        fun midnight(date: LocalDate) = date.atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()
        val history = CombinedHistory()
        val days = 13L
        for (offset in 0L until days) {
            val date = start.plusDays(offset)
            val usage = AppUsageEntity(0, midnight(date), "music", "Music", 90_000, 3)
            val data = AppDataUsageEntity(0, midnight(date), "music", "Music", mobileRxBytes = 2048)
            history.add(SavedDay(date, listOf(usage), listOf(data), null))
        }
        val report = ReportSnapshot.History(ReportWindow(midnight(start), midnight(start.plusDays(days))))
        val palette = ReportPalette(Color.WHITE, Color.BLACK, Color.DKGRAY, Color.BLUE, Color.LTGRAY)
        val file = File.createTempFile("combined", ".pdf", context.cacheDir)
        try {
            file.outputStream().use { ReportRenderer(context, report, palette, history).pdf(it) }
            val renderer = PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY))
            try {
                // 12 + 1 days, then one page each for Analytics and Data.
                assertEquals(4, renderer.pageCount)
                repeat(renderer.pageCount) { index -> renderer.openPage(index).close() }
            } finally {
                renderer.close()
            }
        } finally {
            file.delete()
        }
    }
}
