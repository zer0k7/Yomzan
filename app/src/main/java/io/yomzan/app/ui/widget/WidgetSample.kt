package io.yomzan.app.ui.widget

import android.content.Context
import io.yomzan.app.R
import io.yomzan.app.domain.model.*
import java.util.concurrent.TimeUnit

/** The picker never reads the user's activity or sends sample records to Room. */
internal fun sampleWidget(context: Context, face: Face, settings: UserSettings): AndroidWidgetSurface {
    val widths = when (face) {
        Face.ZEN, Face.GOAL -> 158
        else -> 326
    }
    val height = if (face == Face.PILL) 68 else 154
    val minutes = listOf(2, 0, 0, 0, 0, 0, 0, 3, 7, 12, 3, 6, 8, 4, 2, 3, 14, 5, 2, 11, 4, 0, 0, 0)
    val unlocks = listOf(0, 0, 0, 0, 0, 0, 0, 1, 4, 3, 9, 2, 6, 4, 0, 3, 7, 1, 4, 6, 2, 0, 0, 0)
    val apps = context.resources.getStringArray(R.array.widget_examples).zip(listOf(35L, 22L, 17L, 6L, 4L, 2L))
        .map { (name, time) -> AppUsageInfo(name, name, TimeUnit.MINUTES.toMillis(time)) }
    val usage = DailyUsageSummary(0, TimeUnit.MINUTES.toMillis(minutes.sum().toLong()), null, null, apps.size, apps,
        minutes.mapIndexed { hour, count -> HourlyUsageSlot(hour, TimeUnit.MINUTES.toMillis(count.toLong())) },
        HabitInsights(deviceUnlocks = unlocks.sum(), ghostOpensCount = 17, hourlyUnlocks = unlocks))
    val data = DailyDataUsageSummary(0, totalWifiRxBytes = 2048L * BillingPlan.BYTES_PER_MB,
        totalMobileRxBytes = 850L * BillingPlan.BYTES_PER_MB)
    return AndroidWidgetSurface(context, settings, face, widths, height).apply {
        drawFace(face, settings, usage, data, access = true)
    }
}
