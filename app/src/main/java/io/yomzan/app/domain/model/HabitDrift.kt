package io.yomzan.app.domain.model

import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlin.math.abs

internal const val DRIFT_WEEKS = 4
internal const val MATCHED_WEEKDAYS = 4
internal const val DRIFT_PERCENT = 10
private const val WEEK_LENGTH = 7
internal const val DRIFT_DAYS = WEEK_LENGTH * DRIFT_WEEKS
internal const val NIGHT_STORAGE_DAYS = DRIFT_DAYS + 1
private const val MEBIBYTE = 1024L * 1024L

internal enum class DriftMetric(val minimumChange: Long) {
    SCREEN(TimeUnit.MINUTES.toMillis(15)),
    NIGHT(TimeUnit.MINUTES.toMillis(5)),
    MOBILE(50L * MEBIBYTE)
}

internal enum class DriftDirection { RISING, FALLING, MIXED, INSUFFICIENT }

internal data class DriftWeek(val start: LocalDate, val samples: Map<LocalDate, Long>) {
    val median = samples.values.toList().median()
}
internal data class HabitDrift(
    val metric: DriftMetric,
    val matched: Int,
    val readings: Int,
    val weeks: List<DriftWeek>,
    val direction: DriftDirection
) {
    val change: Long get() = if (weeks.isEmpty()) 0L else weeks.last().median - weeks.first().median
}

private fun List<Long>.median(): Long {
    val ordered = sorted()
    val upper = ordered[size / 2]
    val lower = ordered[(size - 1) / 2]
    return lower + (upper - lower) / 2
}

/** Compare the same weekdays in every week. A missing reading is never a zero. */
internal fun habitDrift(metric: DriftMetric, today: LocalDate, readings: Map<LocalDate, Long>): HabitDrift {
    val first = today.minusDays(DRIFT_DAYS.toLong())
    val available = readings.filter { (day, amount) -> day >= first && day < today && amount >= 0 }
    val starts = List(DRIFT_WEEKS) { first.plusWeeks(it.toLong()) }
    val matched = (0 until WEEK_LENGTH).filter { offset ->
        starts.all { it.plusDays(offset.toLong()) in available }
    }
    if (matched.size < MATCHED_WEEKDAYS) {
        return HabitDrift(metric, matched.size, available.size, emptyList(), DriftDirection.INSUFFICIENT)
    }
    val weeks = starts.map { start ->
        val dates = matched.map { start.plusDays(it.toLong()) }
        DriftWeek(start, dates.associateWith { available.getValue(it) })
    }
    val baseline = weeks.first().median
    val difference = abs(weeks.last().median - baseline)
    val enough = difference >= metric.minimumChange && difference >= baseline * (DRIFT_PERCENT / 100.0)
    val steps = weeks.zipWithNext { before, after -> after.median.compareTo(before.median) }
    val direction = when {
        enough && steps.all { it > 0 } -> DriftDirection.RISING
        enough && steps.all { it < 0 } -> DriftDirection.FALLING
        else -> DriftDirection.MIXED
    }
    return HabitDrift(metric, matched.size, available.size, weeks, direction)
}

/** Nights are dated by the morning they end. Both sides of midnight must be verified. */
internal data class MidnightHours(val firstHour: Long, val lastHour: Long)

internal fun nightTotals(hours: Map<LocalDate, MidnightHours>): Map<LocalDate, Long> {
    val valid = 0L..TimeUnit.HOURS.toMillis(1)
    return hours.mapNotNull { (morning, reading) ->
        val evening = hours[morning.minusDays(1)] ?: return@mapNotNull null
        if (evening.lastHour !in valid || reading.firstHour !in valid) return@mapNotNull null
        morning to evening.lastHour + reading.firstHour
    }.toMap()
}
