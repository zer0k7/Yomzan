package io.yomzan.app.domain.model

import io.yomzan.app.core.util.DateTimeUtils
import java.time.LocalDate

/** Keep the displayed window, drill-down and export on the same IST calendar. */
data class TimelineSelection(
    val today: LocalDate = DateTimeUtils.nowInIst().toLocalDate(),
    val date: LocalDate = today,
    val period: TimelinePeriod = TimelinePeriod.DAY,
    val hour: Int? = null
) {
    val reference = date.atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()
    val window = when (period) {
        TimelinePeriod.DAY -> ReportWindow.dates(reference)
        TimelinePeriod.WEEK -> ReportWindow(DateTimeUtils.getStartOfWeek(reference), DateTimeUtils.getEndOfWeek(reference))
        TimelinePeriod.MONTH -> ReportWindow(DateTimeUtils.getStartOfMonth(reference), DateTimeUtils.getEndOfMonth(reference))
        TimelinePeriod.YEAR -> ReportWindow(DateTimeUtils.getStartOfYear(reference), DateTimeUtils.getEndOfYear(reference))
    }
    val canAdvance get() = window.lastDate < today

    fun select(day: LocalDate, unit: TimelinePeriod = period) =
        copy(date = minOf(day, today), period = unit, hour = null)

    fun move(forward: Boolean): TimelineSelection {
        if (forward && !canAdvance) return this
        val step = if (forward) 1L else -1L
        val target = when (period) {
            TimelinePeriod.DAY -> date.plusDays(step)
            TimelinePeriod.WEEK -> date.plusWeeks(step)
            TimelinePeriod.MONTH -> date.plusMonths(step)
            TimelinePeriod.YEAR -> date.plusYears(step)
        }
        return select(target)
    }

    fun atDay(newToday: LocalDate) = when {
        today == newToday -> this
        date == today || date > newToday -> copy(today = newToday, date = newToday, hour = null)
        else -> copy(today = newToday)
    }

    fun matches(data: TimelineData) = period == data.period &&
        window.start == data.startEpochMillis && window.end == data.endEpochMillis
}
