package io.yomzan.app.domain.model

import io.yomzan.app.core.util.DateTimeUtils
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

enum class BillingInterval { MONTHLY, EVERY_28_DAYS }

data class BillingPlan(
    val start: LocalDate,
    val interval: BillingInterval,
    val allowanceGb: Int
) {
    // Zero keeps cycle dates active without creating a budget.
    init { require(allowanceGb == 0 || allowanceGb in ALLOWANCE_RANGE) }

    val hasAllowance get() = allowanceGb > 0

    val startMillis get() = start.midnightIst()
    val allowanceBytes get() = allowanceGb * BYTES_PER_GB

    fun windowAt(reference: Long): ReportWindow {
        val date = DateTimeUtils.toZonedDateTime(reference).toLocalDate()
        return when (interval) {
            BillingInterval.EVERY_28_DAYS -> {
                // Floor division also aligns dates before the chosen start.
                val index = Math.floorDiv(ChronoUnit.DAYS.between(start, date), INTERVAL_DAYS)
                val first = start.plusDays(index * INTERVAL_DAYS)
                ReportWindow(first.midnightIst(), first.plusDays(INTERVAL_DAYS).midnightIst())
            }
            BillingInterval.MONTHLY -> {
                // Always count from the original date. February must not move a March 31 renewal.
                val months = ChronoUnit.MONTHS.between(YearMonth.from(start), YearMonth.from(date))
                val index = if (date < start.plusMonths(months)) months - 1 else months
                ReportWindow(start.plusMonths(index).midnightIst(), start.plusMonths(index + 1).midnightIst())
            }
        }
    }

    companion object {
        private const val INTERVAL_DAYS = 28L
        const val BYTES_PER_MB = 1024L * 1024L
        private const val BYTES_PER_GB = 1024L * BYTES_PER_MB
        const val LEGACY_ALLOWANCE_GB = 50
        val ALLOWANCE_RANGE = 1..9999

        // Legacy settings only stored the day number. Pick the last real occurrence
        // of that day, including when the current month is shorter.
        fun monthly(day: Int = 1, gb: Int = 0, today: LocalDate = DateTimeUtils.nowInIst().toLocalDate()): BillingPlan {
            val ordinal = day.coerceIn(1, 31)
            var month = YearMonth.from(today)
            if (today.dayOfMonth < ordinal) month = month.minusMonths(1)
            while (month.lengthOfMonth() < ordinal) month = month.minusMonths(1)
            return BillingPlan(month.atDay(ordinal), BillingInterval.MONTHLY, gb)
        }
    }
}

private fun LocalDate.midnightIst() = atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()

data class MobileBudget(
    val window: ReportWindow,
    val used: Long,
    val allowance: Long,
    val asOf: Long
) {
    init { require(used >= 0 && allowance > 0) }

    val remaining = (allowance - used).coerceAtLeast(0L)
    val overage = (used - allowance).coerceAtLeast(0L)
    val percent = (100.0 * used / allowance).toInt()
    val progress = (used.toFloat() / allowance).coerceIn(0f, 1f)
    val active = asOf in window.start until window.end
    val daysLeft = if (active) {
        ChronoUnit.DAYS.between(DateTimeUtils.toZonedDateTime(asOf).toLocalDate(), window.lastDate) + 1
    } else 0L
    val dailyShare = if (daysLeft > 0) remaining / daysLeft else 0L

    // Only project exhaustion inside this period. A short sample at midnight is unreliable.
    val projectedExhaustion: Long? get() {
        val elapsed = asOf - window.start
        if (!active || used == 0L || remaining == 0L || elapsed < MIN_SAMPLE_MILLIS) return null
        val timeLeft = remaining.toDouble() * elapsed / used
        return if (timeLeft < window.end - asOf) asOf + timeLeft.toLong() else null
    }

    private companion object {
        const val MIN_SAMPLE_MILLIS = 60L * 60L * 1000L
    }
}
