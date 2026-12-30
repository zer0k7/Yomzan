package io.yomzan.app.domain.model

import io.yomzan.app.core.util.DateTimeUtils

internal const val DRAIN_DAYS = 7

internal fun drainWindow(now: Long): ReportWindow {
    val end = DateTimeUtils.getStartOfDay(now)
    val start = DateTimeUtils.toZonedDateTime(end).minusDays(DRAIN_DAYS.toLong())
    return ReportWindow(start.toInstant().toEpochMilli(), end)
}

internal data class MobileTransfer(val received: Long, val sent: Long) {
    init { require(received >= 0 && sent >= 0) }
    val bytes = Math.addExact(received, sent)
    operator fun plus(other: MobileTransfer) =
        MobileTransfer(Math.addExact(received, other.received), Math.addExact(sent, other.sent))
}

internal data class DrainApp(
    val packageName: String,
    val label: String,
    val byDay: Map<Long, MobileTransfer>
) {
    val total = byDay.values.fold(MobileTransfer(0, 0), MobileTransfer::plus)
}

private val drainRanking = compareByDescending<DrainApp> { it.total.bytes }.thenBy { it.packageName }

internal data class DrainReport(
    val window: ReportWindow,
    // Null means missing evidence. A measured zero is a separate state.
    val dailyBytes: Map<Long, Long?>,
    val apps: List<DrainApp>
) {
    fun appsOn(day: Long?): List<DrainApp> {
        if (day == null) return apps
        return apps.mapNotNull { app ->
            app.byDay[day]?.let { app.copy(byDay = mapOf(day to it)) }
        }.sortedWith(drainRanking)
    }

    val checked = dailyBytes.count { it.value != null }
    val totalBytes = apps.fold(0L) { total, app -> Math.addExact(total, app.total.bytes) }
}

/** Combine by package within each completed IST day before adding days together. */
internal class DrainScan(private val window: ReportWindow) {
    private val days = DateTimeUtils.getDaysInRange(window.start, window.end).associateTo(linkedMapOf<Long, Long?>()) {
        it.atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli() to null
    }
    private val matches = mutableMapOf<String, MutableMap<Long, MobileTransfer>>()

    fun record(day: Long, active: Set<String>?, traffic: Map<String, MobileTransfer>?) {
        if (day !in days || days[day] != null || active.isNullOrEmpty() || traffic == null) return
        val quiet = traffic.filter { (pkg, transfer) -> pkg !in active && transfer.bytes > 0 }
        days[day] = quiet.values.fold(0L) { sum, value -> Math.addExact(sum, value.bytes) }
        quiet.forEach { (pkg, transfer) -> matches.getOrPut(pkg) { linkedMapOf() }[day] = transfer }
    }

    fun report(label: (String) -> String): DrainReport {
        val apps = matches.map { (pkg, totals) -> DrainApp(pkg, label(pkg), totals.toMap()) }
            .sortedWith(drainRanking)
        return DrainReport(window, days.toMap(), apps)
    }
}
