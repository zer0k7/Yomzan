package io.yomzan.app.domain.model

import io.yomzan.app.core.util.DateTimeUtils

internal const val SPIKE_LOOKBACK = 7
internal const val SPIKE_MIN_DAYS = 3
internal const val SPIKE_EXTRA_MB = 25
private const val MIN_EXTRA = SPIKE_EXTRA_MB * BillingPlan.BYTES_PER_MB

/** A whole-day comparison has no meaningful interpretation for an hour, a search or Wi-Fi. */
internal val NetworkSelection.spikeDay: Long?
    get() = reference.takeIf {
        period == DataPeriod.DAY && filter.selectedHour == null && filter.searchQuery.isBlank() &&
            (filter.networkType == NetworkTypeFilter.ALL || filter.networkType == NetworkTypeFilter.MOBILE)
    }

internal fun comparisonDays(day: Long): List<Long> {
    val date = DateTimeUtils.toZonedDateTime(day).toLocalDate()
    return (SPIKE_LOOKBACK downTo 1).map {
        date.minusDays(it.toLong()).atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()
    }
}

internal data class SpikeApp(
    val packageName: String,
    val label: String,
    val current: MobileTransfer,
    val previous: Map<Long, MobileTransfer?>
) {
    private val samples = previous.values.filterNotNull().map { it.bytes }.filter { it > 0L }.sorted()
    val sampleCount = samples.size
    val usual: Long? = if (sampleCount < SPIKE_MIN_DAYS) null else {
        // Round half a byte up. Subtraction avoids overflowing when averaging large counters.
        val lower = samples[(sampleCount - 1) / 2]
        val upper = samples[sampleCount / 2]
        upper - (upper - lower) / 2
    }
    val extra = usual?.let { current.bytes - it }
    val isSpike = extra != null && usual != null && extra >= MIN_EXTRA && extra >= usual
}

internal data class SpikeReport(val day: Long, val through: Long, val apps: List<SpikeApp>, val readableDays: Int) {
    val flagged = apps.filter { it.isSpike }.sortedWith(
        compareByDescending<SpikeApp> { it.extra }.thenBy { it.packageName }
    )
    val compared = apps.count { it.usual != null }
    val excess = flagged.fold(0L) { sum, app -> Math.addExact(sum, requireNotNull(app.extra)) }
}

internal fun spikeReport(
    day: Long,
    through: Long,
    current: Map<String, MobileTransfer>,
    history: Map<Long, Map<String, MobileTransfer>>,
    label: (String) -> String
): SpikeReport {
    val dates = comparisonDays(day)
    val apps = current.mapNotNull { (pkg, transfer) ->
        if (transfer.bytes == 0L) return@mapNotNull null
        val previous = dates.associateWith { date -> history[date]?.get(pkg)?.takeIf { it.bytes > 0 } }
        SpikeApp(pkg, label(pkg), transfer, previous)
    }.sortedWith(compareByDescending<SpikeApp> { it.current.bytes }.thenBy { it.packageName })
    return SpikeReport(day, through, apps, dates.count { it in history })
}

/** Export exactly the mobile counters displayed for the selected bar. */
internal fun SpikeReport.snapshot(app: SpikeApp, date: Long): ReportSnapshot.Network {
    val transfer = if (date == day) app.current else requireNotNull(app.previous[date])
    val row = DataUsageInfo(app.packageName, app.label,
        mobileRxBytes = transfer.received, mobileTxBytes = transfer.sent)
    return ReportSnapshot.Network(
        ReportWindow.dates(date),
        DailyDataUsageSummary(date, totalMobileRxBytes = transfer.received,
            totalMobileTxBytes = transfer.sent, appUsageList = listOf(row)),
        DataFilter(networkType = NetworkTypeFilter.MOBILE, searchQuery = app.packageName)
    )
}
