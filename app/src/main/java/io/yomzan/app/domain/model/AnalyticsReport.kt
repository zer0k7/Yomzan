package io.yomzan.app.domain.model

import io.yomzan.app.core.util.DateTimeUtils
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

enum class ReportMetric {
    TIME, LAUNCHES;

    fun value(app: AppUsageInfo) = when (this) {
        TIME -> app.totalTimeForegroundMillis
        LAUNCHES -> app.launchCount.toLong()
    }
}

enum class ReportPeriod(val length: Long) { TODAY(1), WEEK(7), MONTH(30), CUSTOM(0) }

private fun LocalDate.midnight() = atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()

data class ReportSelection(
    val today: LocalDate = DateTimeUtils.nowInIst().toLocalDate(),
    val period: ReportPeriod = ReportPeriod.WEEK,
    val custom: ReportWindow? = null
) {
    val window = if (period == ReportPeriod.CUSTOM) requireNotNull(custom) else
        ReportWindow(today.minusDays(period.length - 1).midnight(), today.plusDays(1).midnight())
    val days = ChronoUnit.DAYS.between(window.firstDate, window.lastDate) + 1
    val previous = ReportWindow(window.firstDate.minusDays(days).midnight(), window.start)
    fun dates(first: Long, last: Long): ReportSelection {
        val todayStart = today.midnight()
        return copy(period = ReportPeriod.CUSTOM, custom = ReportWindow.dates(
            minOf(first, last, todayStart), minOf(maxOf(first, last), todayStart)
        ))
    }
}

internal val AppUsageInfo.reportCategory get() = when {
    isRemoved -> AppCategory.REMOVED
    category == AppCategory.GAMING -> AppCategory.GAMES
    else -> category
}

internal fun AppUsageInfo.matches(filter: ReportFilter): Boolean {
    val query = filter.searchQuery.trim()
    val category = if (filter.selectedCategory == AppCategory.GAMING) AppCategory.GAMES else filter.selectedCategory
    return (category == AppCategory.ALL || category == reportCategory) &&
        (query.isEmpty() || appLabel.contains(query, true) || packageName.contains(query, true))
}

data class AppChange(val app: AppUsageInfo, val before: Long, val after: Long) {
    val difference = after - before
}

data class ReportAnalysis(
    val selection: ReportSelection,
    val snapshot: ReportSnapshot.ScreenTime,
    val metric: ReportMetric,
    val recordedDays: Int,
    val categories: List<Pair<AppCategory, Long>>,
    val matchedDays: Int,
    val changes: List<AppChange>
) {
    val totalTime = snapshot.apps.sumOf { it.totalTimeForegroundMillis }
    val launches = snapshot.apps.sumOf { it.launchCount.toLong() }
    val difference = changes.sumOf { it.difference }
}

/** Collapse repeated package rows once per Room emission. Filters only read the resulting app lists. */
class ReportHistory(val selection: ReportSelection, records: Map<LocalDate, List<AppUsageInfo>>) {
    private val current = records.filterKeys { it in selection.window.firstDate..selection.window.lastDate }
    private val apps = aggregate(current.values)
    private val paired = current.keys.filter { it < selection.today && it.minusDays(selection.days) in records }
    private val before = aggregate(paired.map { records.getValue(it.minusDays(selection.days)) })
    private val after = aggregate(paired.map { current.getValue(it) })

    fun analyze(filter: ReportFilter, metric: ReportMetric): ReportAnalysis {
        val results = apps.values.filter { it.matches(filter) }.sortedByDescending(metric::value)
        val groups = results.groupBy { it.reportCategory }.map { (category, rows) ->
            category to rows.sumOf(metric::value)
        }.filter { it.second > 0 }.sortedByDescending { it.second }
        val changes = (before.keys + after.keys).mapNotNull { pkg ->
            val old = before[pkg]
            val new = after[pkg]
            val app = new ?: requireNotNull(old)
            if (!app.matches(filter)) return@mapNotNull null
            AppChange(app, old?.let(metric::value) ?: 0L, new?.let(metric::value) ?: 0L)
        }.filter { it.difference != 0L }.sortedByDescending { abs(it.difference) }
        return ReportAnalysis(selection, ReportSnapshot.ScreenTime(selection.window, results, filter),
            metric, current.size, groups, paired.size, changes)
    }

    private fun aggregate(days: Collection<List<AppUsageInfo>>) =
        days.asSequence().flatten().groupBy { it.packageName }.mapValues { (_, rows) ->
            val time = rows.sumOf { it.totalTimeForegroundMillis }
            val launches = rows.sumOf { it.launchCount }
            val latest = rows.maxBy { it.lastTimeUsedMillis }
            latest.copy(
                totalTimeForegroundMillis = time,
                launchCount = launches,
                avgSessionDurationMillis = if (launches == 0) 0L else time / launches,
                isRemoved = rows.any { it.isRemoved }
            )
        }
}
