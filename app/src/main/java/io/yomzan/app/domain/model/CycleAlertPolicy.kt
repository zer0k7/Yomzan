package io.yomzan.app.domain.model

/** Use the delivery instant so editing the start date cannot repeat a warning within a cycle. */
object CycleAlertPolicy {
    const val THRESHOLD_PERCENT = 90

    fun isEligible(enabled: Boolean, window: ReportWindow, now: Long, lastSentAt: Long?): Boolean =
        enabled && now in window.start until window.end && (lastSentAt == null || lastSentAt < window.start)

    fun thresholdReached(used: Long, plan: BillingPlan): Boolean {
        if (!plan.hasAllowance) return false
        // Round up to the first whole byte at or above 90 percent.
        val threshold = (plan.allowanceBytes * THRESHOLD_PERCENT + 99L) / 100L
        return used >= threshold
    }
}
