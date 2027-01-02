package io.yomzan.app.data.repository

import androidx.room.withTransaction
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.data.local.YomzanDatabase
import io.yomzan.app.data.local.dao.ExperimentRow
import io.yomzan.app.domain.model.*
import java.time.LocalDate
import javax.inject.Inject

internal data class ExperimentBook(
    val today: LocalDate,
    val starts: List<LocalDate>,
    val report: ExperimentReport?
) {
    val canStart get() = starts.firstOrNull()?.plusWeeks(1)?.let { today >= it } ?: true
}

class ExperimentRepository @Inject constructor(private val db: YomzanDatabase) {
    private val dao get() = db.intelligenceDao()
    private fun LocalDate.midnight() = atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()
    private fun Long.date() = DateTimeUtils.toZonedDateTime(this).toLocalDate()

    internal suspend fun start(goal: ExperimentGoal, expectedStart: LocalDate) = db.withTransaction {
        check(dao.enabled() == true)
        val today = DateTimeUtils.nowInIst().toLocalDate()
        check(expectedStart == today.plusDays(1))
        val latest = dao.experiments().firstOrNull()
        check(latest == null || !LocalDate.ofEpochDay(latest.startDay).plusWeeks(1).isAfter(today))
        dao.startExperiment(ExperimentRow(expectedStart.toEpochDay(), goal.metric.name,
            goal.limit, goal.pkg, goal.label))
    }

    internal suspend fun delete(start: LocalDate) = db.withTransaction {
        check(dao.enabled() == true)
        dao.deleteExperiment(start.toEpochDay())
    }

    internal suspend fun read(selected: LocalDate?): ExperimentBook = db.withTransaction {
        check(dao.enabled() == true)
        val today = DateTimeUtils.nowInIst().toLocalDate()
        val rows = dao.experiments()
        val starts = rows.map { LocalDate.ofEpochDay(it.startDay) }
        val row = rows.firstOrNull { it.startDay == selected?.toEpochDay() } ?: rows.firstOrNull()
            ?: return@withTransaction ExperimentBook(today, starts, null)
        val start = LocalDate.ofEpochDay(row.startDay)
        val goal = ExperimentGoal(ExperimentMetric.valueOf(row.metric), row.target, row.pkg, row.label)
        val from = start.minusWeeks(1).midnight()
        val end = minOf(today, start.plusWeeks(1)).midnight()
        val screen = dao.screen(from, end).associate { it.day.date() to it.amount }
        val values = when (goal.metric) {
            ExperimentMetric.MOBILE -> dao.mobile(from, end).associate { it.day.date() to it.amount }
            ExperimentMetric.SCREEN -> screen
            ExperimentMetric.APP -> {
                val usage = dao.simulationRows(from, end).filter { it.pkg == goal.pkg }
                    .associate { it.day to it.active }
                dao.verifiedAppDays(from, end).associate { it.day.date() to (usage[it.day] ?: 0L) }
            }
        }
        ExperimentBook(today, starts, evaluateExperiment(goal, start, today, values, screen))
    }
}
