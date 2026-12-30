package io.yomzan.app.domain.model

import io.yomzan.app.core.util.DateTimeUtils
import java.time.LocalDate
import java.util.concurrent.TimeUnit

internal const val WEEK_DAYS = 7

/** End is the first excluded date, so a new review never includes today. */
internal data class ReviewWeek(val end: LocalDate) {
    private fun LocalDate.startMillis() = atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()
    val window = ReportWindow(end.minusWeeks(1).startMillis(), end.startMillis())
    val previousStart = end.minusWeeks(2).startMillis()
    val dates = DateTimeUtils.getDaysInRange(window.start, window.end)
    fun previous() = ReviewWeek(end.minusWeeks(1))
    fun next(today: LocalDate) = ReviewWeek(minOf(today, end.plusWeeks(1)))
}

internal data class ReviewDay(
    val screen: Long? = null, val mobile: Long? = null, val wifi: Long? = null,
    val topApp: String? = null, val launches: Long? = null
)

internal data class WeekMetric(
    val total: Long?, val recorded: Int, val change: Long?, val pairs: Int,
    val goal: Long?, val met: Int
)

internal class WeeklyReview(val week: ReviewWeek, records: Map<LocalDate, ReviewDay>, settings: UserSettings) {
    val days = week.dates.associateWith { records[it] ?: ReviewDay() }
    private val previous = week.dates.associateWith { records[it.minusWeeks(1)] }
    val screen = metric(TimeUnit.MINUTES.toMillis(settings.dailyGoalMinutes.toLong())) { it.screen }
    val mobile = metric(settings.dailyDataBudgetMb * BillingPlan.BYTES_PER_MB) { it.mobile }
    val wifi = metric { it.wifi }
    val empty = listOf(screen, mobile, wifi).all { it.total == null }
    val busiest = days.maxByOrNull { it.value.screen ?: -1L }?.takeIf { (it.value.screen ?: 0L) > 0 }?.key

    private fun metric(limit: Long = 0L, value: (ReviewDay) -> Long?): WeekMetric {
        val samples = days.values.mapNotNull(value)
        val deltas = days.mapNotNull { (date, day) ->
            val current = value(day) ?: return@mapNotNull null
            val before = previous[date]?.let(value) ?: return@mapNotNull null
            current - before
        }
        return WeekMetric(samples.takeIf { it.isNotEmpty() }?.sum(), samples.size,
            deltas.takeIf { it.isNotEmpty() }?.sum(), deltas.size, limit.takeIf { it > 0 },
            if (limit > 0) samples.count { it <= limit } else 0)
    }
}
