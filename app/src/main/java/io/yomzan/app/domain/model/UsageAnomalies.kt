package io.yomzan.app.domain.model

import java.time.LocalDate
import java.util.concurrent.TimeUnit

internal const val ANOMALY_WEEKS = 4
internal const val REQUIRED_MATCHES = 3
internal enum class AnomalyMetric(val minimum: Long) {
    SCREEN(TimeUnit.MINUTES.toMillis(30)),
    MOBILE(100 * BillingPlan.BYTES_PER_MB),
    APP(TimeUnit.MINUTES.toMillis(15))
}

internal data class AppObservation(val label: String, val millis: Long, val removed: Boolean)

internal data class UsageComparison(
    val metric: AnomalyMetric,
    val actual: Long?,
    val prior: Map<LocalDate, Long>,
    val app: AppObservation? = null
) {
    val median: Long? = prior.values.sorted().let { values ->
        if (values.size < REQUIRED_MATCHES) null else {
            val lower = values[(values.size - 1) / 2]
            lower + (values[values.size / 2] - lower) / 2
        }
    }
    val excess = if (actual == null || median == null) null else actual - median
    // Require a new high, a meaningful absolute increase and at least 50% above typical.
    val unusual = actual != null && median != null && excess != null &&
        prior.values.all { actual > it } && excess >= metric.minimum &&
        excess >= median / 2 + median % 2
}

internal data class UsageAnomalies(
    val date: LocalDate,
    val totals: List<UsageComparison>,
    val apps: List<UsageComparison>,
    val appDays: Int,
    val appsVerified: Boolean
) {
    val count = totals.count { it.unusual } + apps.size
}

internal fun comparisonDates(date: LocalDate) = (1L..ANOMALY_WEEKS.toLong()).map { date.minusWeeks(it) }

internal fun usageAnomalies(
    date: LocalDate,
    screen: Map<LocalDate, Long>,
    mobile: Map<LocalDate, Long>,
    verifiedApps: Map<LocalDate, Map<String, AppObservation>>
): UsageAnomalies {
    val dates = comparisonDates(date)
    fun total(metric: AnomalyMetric, readings: Map<LocalDate, Long>) = UsageComparison(
        metric, readings[date]?.takeIf { it >= 0 },
        dates.mapNotNull { day -> readings[day]?.takeIf { it >= 0 }?.let { day to it } }.toMap()
    )
    val appDates = dates.filter { it in verifiedApps }
    val apps = verifiedApps[date].orEmpty().mapNotNull { (pkg, app) ->
        if (app.millis < AnomalyMetric.APP.minimum) return@mapNotNull null
        // Absence is zero only after the package count and time total reconciled for that date.
        val prior = appDates.associateWith { verifiedApps.getValue(it)[pkg]?.millis ?: 0L }
        UsageComparison(AnomalyMetric.APP, app.millis, prior, app).takeIf { it.unusual }
    }.sortedByDescending { it.excess }
    return UsageAnomalies(date, listOf(total(AnomalyMetric.SCREEN, screen),
        total(AnomalyMetric.MOBILE, mobile)), apps, appDates.size, date in verifiedApps)
}
