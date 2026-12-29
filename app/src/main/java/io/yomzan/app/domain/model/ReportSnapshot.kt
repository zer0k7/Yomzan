package io.yomzan.app.domain.model

import io.yomzan.app.core.util.DateTimeUtils
import java.time.ZoneOffset

/** Midnight IST boundaries. The right endpoint is always excluded. */
data class ReportWindow(val start: Long, val end: Long) {
    init { require(start < end) }

    val label get() = if (firstDate.year == lastDate.year) DateTimeUtils.formatDateRange(start, end - 1)
        else "${DateTimeUtils.formatDate(start)} \u2013 ${DateTimeUtils.formatDate(end - 1)}"
    val firstDate get() = DateTimeUtils.toZonedDateTime(start).toLocalDate()
    val lastDate get() = DateTimeUtils.toZonedDateTime(end - 1).toLocalDate()

    companion object {
        fun dates(first: Long, last: Long = first) =
            ReportWindow(DateTimeUtils.getStartOfDay(first), DateTimeUtils.getEndOfDay(last))

        fun forData(period: DataPeriod, reference: Long, plan: BillingPlan): ReportWindow = when (period) {
            DataPeriod.DAY -> dates(reference)
            DataPeriod.WEEK -> ReportWindow(DateTimeUtils.getStartOfWeek(reference), DateTimeUtils.getEndOfWeek(reference))
            DataPeriod.MONTH -> ReportWindow(DateTimeUtils.getStartOfMonth(reference), DateTimeUtils.getEndOfMonth(reference))
            DataPeriod.BILLING_CYCLE -> plan.windowAt(reference)
        }
    }
}

// Material date pickers encode the chosen calendar date at midnight UTC.
fun pickerDate(instant: Long): Long = DateTimeUtils.toZonedDateTime(instant).toLocalDate()
    .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

sealed interface ReportSnapshot {
    val window: ReportWindow

    data class ScreenTime(
        override val window: ReportWindow,
        val apps: List<AppUsageInfo>,
        val filter: ReportFilter = ReportFilter(),
        val hour: Int? = null
    ) : ReportSnapshot

    data class Network(
        override val window: ReportWindow,
        val summary: DailyDataUsageSummary,
        val filter: DataFilter,
        // App search and Wi-Fi filters must not change the carrier allowance.
        val periodMobileBytes: Long = summary.totalMobileBytes
    ) : ReportSnapshot

    data class History(override val window: ReportWindow) : ReportSnapshot
}

fun TimelineData.snapshot(hour: Int?): ReportSnapshot.ScreenTime {
    val activeHour = hour.takeIf { period == TimelinePeriod.DAY }
    val apps = if (activeHour == null) topApps else hourlySlots.firstOrNull { it.hour == activeHour }?.appBreakdown.orEmpty()
    return ReportSnapshot.ScreenTime(ReportWindow(startEpochMillis, endEpochMillis), apps, hour = activeHour)
}

/** Aggregate and hour details must describe the tapped row, including its saved controls. */
internal fun ReportSnapshot.ScreenTime.detailFor(packageName: String): AppDetailInfo? {
    val app = apps.firstOrNull { it.packageName == packageName } ?: return null
    val total = apps.sumOf { it.totalTimeForegroundMillis }.coerceAtLeast(1L)
    return AppDetailInfo(
        packageName = app.packageName,
        appLabel = app.appLabel,
        category = app.category,
        isRemoved = app.isRemoved,
        isDistraction = app.isDistraction,
        isWifiPreferred = app.isWifiPreferred,
        dailyLimitMinutes = app.dailyLimitMinutes,
        todayForegroundMillis = app.totalTimeForegroundMillis,
        todayLaunchCount = app.launchCount,
        todayAvgSessionMillis = app.avgSessionDurationMillis,
        percentageOfTotalDaily = app.totalTimeForegroundMillis.toFloat() / total,
        hourlySlots = emptyList(),
        recentDaysUsage = emptyList(),
        ghostOpensCount = 0
    )
}
