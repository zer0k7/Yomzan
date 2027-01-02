package io.yomzan.app.domain.model

import java.util.concurrent.TimeUnit
import kotlin.math.roundToLong

internal const val SIMULATION_WINDOW = 28
internal const val MIN_SIMULATION_DAYS = 7
internal const val MIN_DATA_SAMPLES = 3
internal const val DEFAULT_CUT = 30
internal const val FULL_PERCENT = 100
internal val simulationPeriods = listOf(7, 30, 365)

internal data class SimulationDay(val day: Long, val active: Long, val mobile: Long?)
internal data class SimulationApp(val pkg: String, val label: String, val days: List<SimulationDay>) {
    val total = days.sumOf { it.active }
    val maxMinutes = ((days.maxOf { it.active } - 1) / TimeUnit.MINUTES.toMillis(1) + 1).toInt()
}
internal data class SimulationHistory(val dates: List<Long>, val apps: List<SimulationApp>)
internal data class SimulationResult(
    val gross: Long,
    val net: Long,
    val mobile: Long?
)

/** Replay the requested cut on each observed day. Complete inactive days contribute zero. */
internal fun SimulationApp.simulate(
    completeDays: Int, cutMinutes: Int, reusedPercent: Int, period: Int
): SimulationResult {
    require(completeDays in MIN_SIMULATION_DAYS..SIMULATION_WINDOW && days.size <= completeDays)
    require(cutMinutes in 0..maxMinutes && reusedPercent in 0..FULL_PERCENT && period in simulationPeriods)
    val cut = TimeUnit.MINUTES.toMillis(cutMinutes.toLong())
    val scale = period.toDouble() / completeDays
    val gross = (days.sumOf { minOf(it.active, cut) } * scale).roundToLong()
    val net = (gross * ((FULL_PERCENT - reusedPercent).toDouble() / FULL_PERCENT)).roundToLong()
    // This is a scenario for this app alone. Android cannot separate all background traffic.
    val mobile = if (days.size >= MIN_DATA_SAMPLES && days.all { it.mobile != null }) {
        val proportional = days.sumOf {
            requireNotNull(it.mobile).toDouble() * minOf(it.active, cut) / it.active
        }
        (proportional * scale).roundToLong()
    } else null
    return SimulationResult(gross, net, mobile)
}
