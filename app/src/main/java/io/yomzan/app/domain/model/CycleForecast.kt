package io.yomzan.app.domain.model

import io.yomzan.app.core.util.DateTimeUtils
import java.time.LocalDate
import kotlin.math.roundToLong

internal enum class CycleCoverage { READY, LEARNING, INCOMPLETE, SPENT }

internal data class ProjectedDay(
    val date: LocalDate,
    val additionalBytes: Long,
    val cycleBytes: Long
)

internal data class CycleForecast(
    val plan: BillingPlan,
    val asOf: Long,
    val used: Long,
    val coverage: CycleCoverage,
    val estimate: Estimate? = null,
    val days: List<ProjectedDay> = emptyList()
) {
    val projectedTotal get() = days.lastOrNull()?.cycleBytes
    val exhaustion get() = exhaustionAfter(0L)

    /** A hypothetical transfer happens now and never changes the measured usage. */
    fun exhaustionAfter(download: Long): LocalDate? {
        if (!plan.hasAllowance || coverage != CycleCoverage.READY || download < 0L) return null
        val threshold = plan.allowanceBytes - download
        return days.firstOrNull { it.cycleBytes >= threshold }?.date
    }

    fun matches(reading: NetworkReading, activePlan: BillingPlan): Boolean =
        plan == activePlan && reading.period == DataPeriod.BILLING_CYCLE &&
            reading.window == plan.windowAt(asOf) && reading.asOf == asOf &&
            !reading.full.incomplete && reading.full.totalMobileBytes == used
}

/** Only completed IST days train the model. The current cycle total includes today's measured bytes. */
internal fun cycleForecast(
    plan: BillingPlan,
    reading: NetworkReading,
    history: Map<LocalDate, Long>
): CycleForecast? {
    val now = reading.asOf
    val window = plan.windowAt(now)
    if (reading.period != DataPeriod.BILLING_CYCLE || reading.window != window ||
        reading.full.incomplete || now < plan.startMillis) return null
    val used = reading.full.totalMobileBytes
    if (used < 0) return null
    fun status(value: CycleCoverage) = CycleForecast(plan, now, used, value)
    val today = DateTimeUtils.toZonedDateTime(now).toLocalDate()
    val points = mutableMapOf<Long, Long>()
    for (point in reading.full.multiDayDataPoints) {
        if (points.put(point.dateEpochMillis, point.mobileBytes) != null) {
            return status(CycleCoverage.INCOMPLETE)
        }
    }
    // Missing days or a concurrent history correction require a new cycle reading.
    var accounted = used
    var date = window.firstDate
    while (date <= today) {
        val midnightKey = date.atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()
        val value = points.remove(midnightKey) ?: return status(CycleCoverage.INCOMPLETE)
        if (value !in 0L..accounted || (date < today && history[date] != value)) {
            return status(CycleCoverage.INCOMPLETE)
        }
        accounted -= value
        date = date.plusDays(1)
    }
    if (accounted != 0L || points.isNotEmpty()) {
        return status(CycleCoverage.INCOMPLETE)
    }
    if (plan.hasAllowance && used >= plan.allowanceBytes) return status(CycleCoverage.SPENT)

    val estimate = PersonalForecast.predict(history, today.plusDays(1))
        ?: return status(CycleCoverage.LEARNING)
    val typical = PersonalForecast.dailyRates(history, today, estimate)
    val midnight = DateTimeUtils.getEndOfDay(now)
    val fraction = (midnight - now).toDouble() / (midnight - DateTimeUtils.getStartOfDay(now))
    var cumulative = used
    val days = mutableListOf<ProjectedDay>()
    date = today
    while (date <= window.lastDate) {
        val daily = typical.getValue(date.dayOfWeek)
        val additional = if (date == today) (daily * fraction).roundToLong() else daily
        if (additional > Long.MAX_VALUE - cumulative) return status(CycleCoverage.INCOMPLETE)
        cumulative += additional
        days += ProjectedDay(date, additional, cumulative)
        date = date.plusDays(1)
    }
    return CycleForecast(plan, now, used, CycleCoverage.READY, estimate, days)
}
