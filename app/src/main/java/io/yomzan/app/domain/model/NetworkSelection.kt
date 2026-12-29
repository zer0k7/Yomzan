package io.yomzan.app.domain.model

import io.yomzan.app.core.util.DateTimeUtils
import java.math.BigDecimal
import java.math.RoundingMode

data class NetworkSelection(
    val today: Long = DateTimeUtils.getStartOfDay(),
    val date: Long? = null,
    val period: DataPeriod = DataPeriod.DAY,
    val filter: DataFilter = DataFilter()
) {
    val reference get() = date ?: today
    fun window(plan: BillingPlan) = ReportWindow.forData(period, reference, plan)

    fun pick(millis: Long, unit: DataPeriod = period) = copy(
        date = DateTimeUtils.getStartOfDay(millis).takeIf { it < today },
        period = unit, filter = filter.copy(selectedHour = null)
    )

    fun switch(unit: DataPeriod) = when (unit) {
        DataPeriod.BILLING_CYCLE -> NetworkSelection(today = today, period = unit)
        else -> pick(reference, unit)
    }

    fun move(forward: Boolean, plan: BillingPlan): NetworkSelection {
        val current = window(plan)
        if (forward && current.end > today) return this
        val target = if (forward) current.end else current.start - 1
        val next = ReportWindow.forData(period, target, plan)
        return pick(if (today in next.start until next.end) today else next.start)
    }

    fun atMidnight(newToday: Long) = when {
        newToday == today -> this
        date == null || date >= newToday -> copy(today = newToday, date = null, filter = filter.copy(selectedHour = null))
        else -> copy(today = newToday)
    }
}

data class NetworkReading(
    val window: ReportWindow,
    val period: DataPeriod,
    val full: DailyDataUsageSummary,
    val hour: Int?,
    val scoped: DailyDataUsageSummary,
    val asOf: Long
) {
    fun snapshot(selection: NetworkSelection, plan: BillingPlan): ReportSnapshot.Network? {
        if (selection.window(plan) != window || selection.period != period || selection.filter.selectedHour != hour) return null
        return ReportSnapshot.Network(window, scoped.filtered(selection.filter), selection.filter, full.totalMobileBytes)
    }

    fun budget(settings: UserSettings): MobileBudget? {
        val limit = when (period) {
            DataPeriod.DAY -> settings.dailyDataBudgetMb * BillingPlan.BYTES_PER_MB
            DataPeriod.BILLING_CYCLE -> settings.billingPlan.allowanceBytes
            else -> return null
        }
        if (limit <= 0 || full.incomplete) return null
        return MobileBudget(window, full.totalMobileBytes, limit, asOf)
    }
}

data class DownloadEstimate(val remaining: Long, val excess: Long, val dailyShare: Long)

/** Simulate a file transfer without modifying the saved counters or the plan. */
fun MobileBudget.afterDownload(input: String, gigabytes: Boolean): DownloadEstimate? {
    if (!active || !FILE_SIZE.matches(input)) return null
    val unit = BillingPlan.BYTES_PER_MB * if (gigabytes) 1024L else 1L
    val bytes = BigDecimal(input.replace(',', '.')).multiply(BigDecimal.valueOf(unit))
        .setScale(0, RoundingMode.CEILING).longValueExact()
    if (bytes <= 0) return null
    val left = (remaining - bytes).coerceAtLeast(0L)
    return DownloadEstimate(left, (bytes - remaining).coerceAtLeast(0L), left / daysLeft)
}

private val FILE_SIZE = Regex("[0-9]{1,8}([.,][0-9]{1,3})?")
