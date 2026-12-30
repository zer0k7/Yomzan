package io.yomzan.app.domain.model

import io.yomzan.app.core.util.DateTimeUtils
import java.util.concurrent.TimeUnit

internal const val HEALTH_DAYS = 7
private val overdueAfter = TimeUnit.HOURS.toMillis(3)

internal enum class SyncSchedule { SCHEDULED, RUNNING, RETRYING, MISSING, UNKNOWN }
internal enum class HealthStatus { ACCESS_OFF, RESTRICTED, UNSCHEDULED, UNKNOWN, RETRYING, INCOMPLETE, WAITING, DELAYED, CURRENT }
internal enum class RecordStatus { SAVED, LIMITED, MISSING }

internal data class HealthRecord(val value: Long, val status: RecordStatus)
internal data class HealthDay(val start: Long, val screen: HealthRecord?, val network: HealthRecord?) {
    val needsScreen get() = screen?.status != RecordStatus.SAVED
    val needsNetwork get() = network?.status != RecordStatus.SAVED
}

internal fun healthDates(now: Long): List<Long> {
    val today = DateTimeUtils.toZonedDateTime(now).toLocalDate()
    return (HEALTH_DAYS downTo 1).map { days ->
        today.minusDays(days.toLong()).atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()
    }
}

/** Live reads on this installation only. Historical writes and restored snapshots cannot advance these times. */
internal data class SyncHistory(
    val lastSuccess: Long? = null,
    val lastBackground: Long? = null,
    val attempted: Long? = null,
    val screenRead: Boolean = false,
    val networkRead: Boolean = false
) {
    val failed get() = attempted != null && !(screenRead && networkRead)

    fun after(now: Long, screen: Boolean, network: Boolean, background: Boolean): SyncHistory {
        val ok = screen && network
        return SyncHistory(
            if (ok) now else lastSuccess?.takeIf { it <= now },
            if (ok && background) now else lastBackground?.takeIf { it <= now },
            now, screen, network
        )
    }
}

internal data class TrackingHealth(
    val now: Long,
    val access: Boolean,
    val restricted: Boolean,
    val schedule: SyncSchedule,
    val history: SyncHistory,
    val days: List<HealthDay>
) {
    val status: HealthStatus get() = when {
        !access -> HealthStatus.ACCESS_OFF
        restricted -> HealthStatus.RESTRICTED
        schedule == SyncSchedule.MISSING -> HealthStatus.UNSCHEDULED
        schedule == SyncSchedule.UNKNOWN -> HealthStatus.UNKNOWN
        schedule == SyncSchedule.RETRYING -> HealthStatus.RETRYING
        history.failed -> HealthStatus.INCOMPLETE
        history.lastSuccess == null || history.lastSuccess > now -> HealthStatus.WAITING
        now - history.lastSuccess >= overdueAfter -> HealthStatus.DELAYED
        history.lastBackground != null && now - history.lastBackground >= overdueAfter -> HealthStatus.DELAYED
        else -> HealthStatus.CURRENT
    }
}
