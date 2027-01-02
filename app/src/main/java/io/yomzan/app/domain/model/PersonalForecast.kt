package io.yomzan.app.domain.model

import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToLong

internal enum class ForecastMethod { AVERAGE, RECENT, WEEKDAY, ADAPTIVE }

internal data class Estimate(
    val value: Long,
    val method: ForecastMethod,
    val observations: Int,
    val comparisons: Int,
    val validationError: Long?,
    val baselineError: Long?
)

/** Index by IST calendar day. The target is tomorrow, so today's partial total is never an input. */
internal object PersonalForecast {
    const val WINDOW = 28
    const val MIN_DAYS = 7
    const val REVIEW = 14
    private const val MIN_COMPARISONS = 7
    private const val RECENT_WEIGHT = 0.3
    private const val LEAD = 2L
    private const val MIN_WEEKDAYS = 2
    private const val BASELINE_DAYS = 14
    private const val SHIFT_DAYS = 5
    private const val SHIFT_MARGIN = 0.20
    private const val MIN_SHIFT_TRIALS = 2

    private fun samples(days: Map<LocalDate, Long>, target: LocalDate) =
        days.filterKeys { it in target.minusDays(WINDOW + 1L)..target.minusDays(LEAD) }
            .filterValues { it >= 0 }.toSortedMap()

    // Look for a sustained break outside two full weeks, including their weekends.
    // Stop at the first gap. Never join unrelated observations across missing days.
    private fun shiftedLevel(past: Map<LocalDate, Long>, target: LocalDate): Long? {
        val newestFirst = ArrayList<Long>(WINDOW)
        for (offset in 0 until WINDOW) {
            newestFirst.add(past[target.minusDays(LEAD + offset)] ?: break)
        }
        for (length in SHIFT_DAYS..(newestFirst.size - BASELINE_DAYS)) {
            val prior = newestFirst.subList(length, length + BASELINE_DAYS)
            val run = newestFirst.subList(0, length)
            val high = prior.maxOrNull() ?: continue
            val low = prior.minOrNull() ?: continue
            val higher = run.all { it > high && it - high >= high * SHIFT_MARGIN }
            val lower = run.all { it < low && low - it >= low * SHIFT_MARGIN }
            if (higher || lower) {
                return newestFirst.take(SHIFT_DAYS).sorted()[SHIFT_DAYS / 2]
            }
        }
        return null
    }

    private fun candidates(days: Map<LocalDate, Long>, target: LocalDate): Map<ForecastMethod, Long> {
        val past = samples(days, target)
        if (past.size < MIN_DAYS || target.minusDays(LEAD) !in past) return emptyMap()
        val weekday = past.filterKeys { it.dayOfWeek == target.dayOfWeek }
        return buildMap {
            put(ForecastMethod.AVERAGE, past.values.average().roundToLong())
            val recent = past.values.drop(1).fold(past.values.first().toDouble()) { level, actual ->
                level + RECENT_WEIGHT * (actual - level)
            }
            put(ForecastMethod.RECENT, recent.roundToLong())
            if (weekday.size >= MIN_WEEKDAYS) {
                put(ForecastMethod.WEEKDAY, weekday.values.average().roundToLong())
            }
            shiftedLevel(past, target)?.let { put(ForecastMethod.ADAPTIVE, it) }
        }
    }

    // Freeze the training window at today. Never feed projected days into the next prediction.
    fun dailyRates(days: Map<LocalDate, Long>, today: LocalDate, estimate: Estimate): Map<DayOfWeek, Long> {
        val past = samples(days, today.plusDays(1))
        val average = past.values.average().roundToLong()
        return DayOfWeek.values().associateWith { weekday ->
            if (estimate.method != ForecastMethod.WEEKDAY) estimate.value
            else {
                val matches = past.filterKeys { it.dayOfWeek == weekday }
                if (matches.size >= MIN_WEEKDAYS) matches.values.average().roundToLong() else average
            }
        }
    }

    fun predict(days: Map<LocalDate, Long>, target: LocalDate): Estimate? {
        val values = candidates(days, target)
        if (values.isEmpty()) return null
        // Score all eligible methods on exactly the same past dates and forecast horizon.
        val trials = samples(days, target).entries.mapNotNull { (date, actual) ->
            val prior = candidates(days, date)
            if (prior.isEmpty()) null else prior.mapValues { abs(it.value - actual) }
        }.takeLast(REVIEW)
        val scores = if (trials.size < MIN_COMPARISONS) emptyMap() else {
            values.keys.filter { method ->
                if (method == ForecastMethod.ADAPTIVE) trials.count { method in it } >= MIN_SHIFT_TRIALS
                else trials.all { method in it }
            }.associateWith { method ->
                // The adaptive strategy follows the recent trend until a break is visible.
                // Score even the days before detection, so the comparison stays fair.
                trials.map { errors -> errors[method] ?: errors.getValue(ForecastMethod.RECENT) }
                    .average().roundToLong()
            }
        }
        // Average is first in insertion order and wins ties.
        val selected = scores.minByOrNull { it.value }?.key ?: ForecastMethod.AVERAGE
        return Estimate(values.getValue(selected), selected, samples(days, target).size,
            trials.size, scores[selected], scores[ForecastMethod.AVERAGE])
    }
}

internal data class AppTimeDelta(val label: String, val millis: Long)
internal data class TimeShift(val decrease: AppTimeDelta, val increase: AppTimeDelta, val net: Long)

internal fun timeShift(changes: List<AppTimeDelta>, net: Long): TimeShift? {
    val down = changes.minByOrNull { it.millis } ?: return null
    val up = changes.maxByOrNull { it.millis } ?: return null
    if (down.millis >= 0 || up.millis <= 0) return null
    return TimeShift(down, up, net)
}
