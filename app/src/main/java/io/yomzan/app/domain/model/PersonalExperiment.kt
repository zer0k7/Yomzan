package io.yomzan.app.domain.model

import java.time.LocalDate
import java.util.concurrent.TimeUnit

internal const val EXPERIMENT_DAYS = 7

internal enum class ExperimentMetric { SCREEN, APP, MOBILE }

internal data class ExperimentGoal(
    val metric: ExperimentMetric,
    val limit: Int,
    val pkg: String? = null,
    val label: String? = null
) {
    init {
        require(limit >= 0 && (metric == ExperimentMetric.MOBILE || limit <= DailyAppGoal.MAX))
        if (metric == ExperimentMetric.APP) require(!pkg.isNullOrBlank() && !label.isNullOrBlank())
        else require(pkg == null && label == null)
    }

    val threshold = if (metric == ExperimentMetric.MOBILE) limit * BillingPlan.BYTES_PER_MB
        else TimeUnit.MINUTES.toMillis(limit.toLong())
}

internal data class ExperimentDay(
    val date: LocalDate, val before: Long?, val actual: Long?, val elapsed: Boolean
)

internal data class ExperimentReport(
    val start: LocalDate, val goal: ExperimentGoal, val days: List<ExperimentDay>,
    val otherAppsChange: Long?
) {
    val last = days.last().date
    val elapsed = days.count { it.elapsed }
    val finished = elapsed == EXPERIMENT_DAYS
    val recorded = days.count { it.actual != null }
    val met = days.count { it.actual != null && it.actual <= goal.threshold }
    val paired = days.filter { it.before != null && it.actual != null }
    val change = if (paired.isEmpty()) null else paired.sumOf { requireNotNull(it.actual) - requireNotNull(it.before) }
}

/** Pair each completed IST day with the same weekday immediately before the experiment. */
internal fun evaluateExperiment(
    goal: ExperimentGoal,
    start: LocalDate,
    today: LocalDate,
    values: Map<LocalDate, Long>,
    screen: Map<LocalDate, Long> = emptyMap()
): ExperimentReport {
    val days = List(EXPERIMENT_DAYS) { offset ->
        val date = start.plusDays(offset.toLong())
        fun observed(day: LocalDate) = values[day]?.takeIf { day < today && it >= 0 }
        ExperimentDay(date, observed(date.minusWeeks(1)), observed(date), date < today)
    }
    val paired = days.filter { it.before != null && it.actual != null }
    val others = if (goal.metric == ExperimentMetric.APP && paired.isNotEmpty() && paired.all {
            (screen[it.date] ?: -1L) >= requireNotNull(it.actual) &&
                (screen[it.date.minusWeeks(1)] ?: -1L) >= requireNotNull(it.before)
        }) {
        paired.sumOf {
            (screen.getValue(it.date) - requireNotNull(it.actual)) -
                (screen.getValue(it.date.minusWeeks(1)) - requireNotNull(it.before))
        }
    } else null
    return ExperimentReport(start, goal, days, others)
}
