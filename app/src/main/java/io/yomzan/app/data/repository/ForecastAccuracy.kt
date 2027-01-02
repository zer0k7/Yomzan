package io.yomzan.app.data.repository

import io.yomzan.app.core.util.DateTimeUtils

internal const val REVIEW_WEEK = 7

internal data class ForecastAccuracy(
    val pending: ForecastResult?,
    val days: List<ForecastResult>,
    val meanError: Long?
) {
    val completed = days.count { it.actual != null }
    val over = days.count { it.actual?.let { actual -> it.forecast.predicted > actual } == true }
    val under = days.count { it.actual?.let { actual -> it.forecast.predicted < actual } == true }
    val exact = completed - over - under
    val peak = days.maxOfOrNull { maxOf(it.forecast.predicted, it.actual ?: 0L) }?.coerceAtLeast(1L) ?: 1L
}

// Anchor the window to the report so an overnight refresh cannot mix two IST dates.
internal fun MetricReport.accuracy(tomorrow: Long, rangeDays: Int): ForecastAccuracy {
    val today = DateTimeUtils.toZonedDateTime(tomorrow).minusDays(1)
    val end = today.toInstant().toEpochMilli()
    val start = today.minusDays(rangeDays.toLong()).toInstant().toEpochMilli()
    val saved = history.filter { it.forecast.created < it.forecast.target }
    val days = saved.filter { it.forecast.target in start until end }.sortedByDescending { it.forecast.target }
    return ForecastAccuracy(saved.firstOrNull { it.forecast.target == end }, days, days.meanAbsoluteError())
}
