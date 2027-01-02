package io.yomzan.app.data.repository

import androidx.room.withTransaction
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.data.local.YomzanDatabase
import io.yomzan.app.data.local.dao.ForecastRow
import io.yomzan.app.data.local.dao.LearningControl
import io.yomzan.app.data.local.dao.Reading
import io.yomzan.app.domain.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.roundToLong

internal enum class LearningAction { REFRESH, ENABLE, PAUSE, DELETE }

internal data class ForecastResult(val forecast: ForecastRow, val actual: Long?) {
    val error = actual?.let { abs(it - forecast.predicted) }
}

internal data class MetricReport(
    val tomorrow: ForecastRow?,
    val completeDays: Int,
    val yesterdayReady: Boolean,
    val history: List<ForecastResult>,
    val recent: List<Long?> = emptyList()
) {
    val meanError get() = history.meanAbsoluteError()
}

internal fun List<ForecastResult>.meanAbsoluteError() =
    mapNotNull { it.error }.takeIf { it.isNotEmpty() }?.average()?.roundToLong()

internal data class IntelligenceReport(
    val enabled: Boolean?,
    val target: Long,
    val screen: MetricReport? = null,
    val mobile: MetricReport? = null,
    val shift: TimeShift? = null,
    val pairedDays: Int = 0,
    val trends: List<HabitDrift> = emptyList(),
    val anomalies: UsageAnomalies? = null
)

@Singleton
class IntelligenceRepository @Inject constructor(private val database: YomzanDatabase) {
    private val dao get() = database.intelligenceDao()
    internal fun latestExperiment() = dao.latestExperiment().distinctUntilChanged()
    private fun LocalDate.start() = atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()
    private fun Long.date() = DateTimeUtils.toZonedDateTime(this).toLocalDate()

    internal suspend fun learn() {
        if (dao.enabled() == true) report(background = true)
    }

    internal suspend fun simulation(): SimulationHistory = database.withTransaction {
        check(dao.enabled() == true)
        val today = DateTimeUtils.nowInIst().toLocalDate()
        val start = today.minusDays(SIMULATION_WINDOW.toLong()).start()
        val end = today.start()
        val records = dao.simulationRows(start, end).groupBy { it.day }
        val dates = dao.verifiedAppDays(start, end).map { it.day }.sortedDescending()
        val apps = dates.flatMap { records[it].orEmpty() }.groupBy { it.pkg }.mapNotNull { (pkg, rows) ->
            if (rows.first().removed || pkg.startsWith("system.uid.")) return@mapNotNull null
            val days = rows.filter { it.active > 0 }.map { SimulationDay(it.day, it.active, it.mobile) }
            if (days.isEmpty()) null else SimulationApp(pkg, rows.first().label, days)
        }.sortedWith(compareByDescending<SimulationApp> { it.total }.thenBy { it.pkg })
        SimulationHistory(dates, apps)
    }

    internal fun observeCycle(plan: BillingPlan, reading: NetworkReading): Flow<CycleForecast?> =
        dao.observeControl().distinctUntilChanged().mapLatest { control ->
            if (control?.enabled != true) return@mapLatest null
            val today = reading.asOf.date()
            val start = today.minusDays(2L * PersonalForecast.WINDOW + 1).start()
            val days = dao.mobile(start, today.start()).associate { it.day.date() to it.amount }
            cycleForecast(plan, reading, days)
        }.flowOn(Dispatchers.Default)

    /** Capture inputs, controls and forecasts atomically with respect to restore and history deletion. */
    internal suspend fun report(
        action: LearningAction = LearningAction.REFRESH,
        background: Boolean = false
    ): IntelligenceReport = database.withTransaction {
        when (action) {
            LearningAction.ENABLE -> dao.setControl(LearningControl(enabled = true))
            LearningAction.PAUSE -> dao.setControl(LearningControl(enabled = false))
            LearningAction.DELETE -> {
                dao.clear()
                dao.clearMidnight()
                dao.clearExperiments()
                dao.resetControl()
            }
            LearningAction.REFRESH -> Unit
        }
        val today = DateTimeUtils.nowInIst().toLocalDate()
        val tomorrow = today.plusDays(1)
        val target = tomorrow.start()
        val enabled = dao.enabled()
        if (enabled != true) return@withTransaction IntelligenceReport(enabled, target)

        val reviewStart = today.minusDays(PersonalForecast.REVIEW.toLong()).start()
        dao.prune(reviewStart)
        val nightStart = today.minusDays(NIGHT_STORAGE_DAYS.toLong()).start()
        dao.pruneMidnight(nightStart)
        val existing = dao.history(reviewStart, target)
        if (background && existing.count { it.target == target } == METRICS) {
            return@withTransaction IntelligenceReport(enabled, target)
        }
        // Each historical trial needs its own window before its target.
        val start = today.minusDays(2L * PersonalForecast.WINDOW + 1).start()
        val end = today.start()
        val screen = dao.screen(start, end)
        val mobile = dao.mobile(start, end)
        suspend fun metric(key: String, readings: List<Reading>): MetricReport {
            val days = readings.associate { it.day.date() to it.amount }
            val records = existing.filter { it.metric == key }
            var next = records.firstOrNull { it.target == target }
            if (next == null) {
                val estimate = PersonalForecast.predict(days, tomorrow)
                val now = System.currentTimeMillis()
                if (estimate != null && now in end until target) {
                    val row = ForecastRow(target, key, now, estimate.value, estimate.method.name,
                        estimate.observations, estimate.comparisons, estimate.validationError, estimate.baselineError)
                    dao.record(row)
                    next = row
                }
            }
            return MetricReport(next,
                days.keys.count { it >= today.minusDays(PersonalForecast.WINDOW.toLong()) },
                today.minusDays(1) in days,
                records.filter { it.target < target }.map { ForecastResult(it, days[it.target.date()]) },
                List(PREVIEW_DAYS) { index -> days[today.minusDays((PREVIEW_DAYS - index).toLong())] })
        }
        val screenReport = metric(SCREEN, screen)
        val mobileReport = metric(MOBILE, mobile)
        if (background) return@withTransaction IntelligenceReport(enabled, target)
        val first = today.minusWeeks(2).start()
        val middle = today.minusWeeks(1).start()
        val yesterday = today.minusDays(1)
        val matches = comparisonDates(yesterday)
        val verified = dao.verifiedAppDays(matches.last().start(), end)
        val fortnight = verified.filter { it.day >= first }
        val shift = if (fortnight.size == FORTNIGHT) {
            val net = fortnight.sumOf { if (it.day >= middle) it.amount else -it.amount }
            val changes = dao.changes(first, middle, end).map { AppTimeDelta(it.appLabel, it.change) }
            if (changes.sumOf { it.millis } == net) timeShift(changes, net) else null
        } else null
        val hours = dao.midnightReadings(nightStart, end).associate {
            it.day.date() to MidnightHours(it.firstHour, it.lastHour)
        }
        val screenDays = screen.associate { it.day.date() to it.amount }
        val mobileDays = mobile.associate { it.day.date() to it.amount }
        val trends = listOf(
            habitDrift(DriftMetric.SCREEN, today, screenDays),
            habitDrift(DriftMetric.NIGHT, today, nightTotals(hours)),
            habitDrift(DriftMetric.MOBILE, today, mobileDays)
        )
        val appDays = verified.map { it.day.date() }.filter { it == yesterday || it in matches }
            .associateWith { date ->
                database.usageDao().getUsageForDateDirect(date.start()).associate {
                    it.packageName to AppObservation(it.appLabel, it.foregroundTimeMillis, it.isRemoved)
                }
            }
        IntelligenceReport(enabled, target, screenReport, mobileReport, shift, fortnight.size, trends,
            usageAnomalies(yesterday, screenDays, mobileDays, appDays))
    }

    private companion object {
        const val SCREEN = "screen"
        const val MOBILE = "mobile"
        const val METRICS = 2
        const val FORTNIGHT = 14
        const val PREVIEW_DAYS = 7
    }
}
