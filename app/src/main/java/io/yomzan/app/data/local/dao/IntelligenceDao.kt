package io.yomzan.app.data.local.dao

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "learning_control")
data class LearningControl(@PrimaryKey val id: Int = 1, val enabled: Boolean)

@Entity(tableName = "personal_experiments")
data class ExperimentRow(
    @PrimaryKey val startDay: Long, val metric: String, val target: Int, val pkg: String?, val label: String?
)

@Entity(tableName = "daily_forecasts", primaryKeys = ["target", "metric"])
data class ForecastRow(
    val target: Long,
    val metric: String,
    val created: Long,
    val predicted: Long,
    val method: String,
    val observations: Int,
    val comparisons: Int,
    val validationError: Long?,
    val baselineError: Long?
)

data class Reading(val day: Long, val amount: Long)
data class AppDelta(val appLabel: String, val change: Long)

data class SimulationRow(
    val day: Long, val pkg: String, val label: String, val active: Long,
    val removed: Boolean, val mobile: Long?
)

@Entity(tableName = "midnight_hours")
data class MidnightRow(@PrimaryKey val day: Long, val firstHour: Long, val lastHour: Long, val dailyTotal: Long)

@Dao
interface IntelligenceDao {
    @Insert
    suspend fun startExperiment(row: ExperimentRow)

    @Query("SELECT * FROM personal_experiments ORDER BY startDay DESC")
    suspend fun experiments(): List<ExperimentRow>

    @Query("SELECT startDay FROM personal_experiments ORDER BY startDay DESC LIMIT 1")
    fun latestExperiment(): Flow<Long?>

    @Query("DELETE FROM personal_experiments WHERE startDay = :startDay")
    suspend fun deleteExperiment(startDay: Long)

    @Query("DELETE FROM personal_experiments")
    suspend fun clearExperiments()

    @Query("""SELECT a.dateStartEpochMillis AS day, a.packageName AS pkg, a.appLabel AS label,
        a.foregroundTimeMillis AS active, a.isRemoved AS removed,
        CASE WHEN d.lastUpdatedEpochMillis >= a.dateStartEpochMillis + 86400000
          AND n.isRemoved = 0 AND n.isHotspot = 0 AND n.mobileRxBytes >= 0 AND n.mobileTxBytes >= 0
          AND n.mobileRxBytes + n.mobileTxBytes <= d.totalMobileBytes
          THEN n.mobileRxBytes + n.mobileTxBytes ELSE NULL END AS mobile
        FROM app_usage_records a
        LEFT JOIN app_data_usage n ON n.dateStartEpochMillis = a.dateStartEpochMillis
          AND n.packageName = a.packageName
        LEFT JOIN daily_data_summaries d ON d.dateStartEpochMillis = a.dateStartEpochMillis
        WHERE a.dateStartEpochMillis >= :start AND a.dateStartEpochMillis < :end
        ORDER BY a.dateStartEpochMillis DESC""")
    suspend fun simulationRows(start: Long, end: Long): List<SimulationRow>

    @Query("""SELECT h.* FROM midnight_hours AS h
        JOIN daily_summaries AS s ON s.dateStartEpochMillis = h.day
        WHERE h.day >= :start AND h.day < :end AND s.hasFullEventWindow = 1
        AND h.dailyTotal = s.totalScreenTimeMillis""")
    suspend fun midnightReadings(start: Long, end: Long): List<MidnightRow>

    @Query("DELETE FROM midnight_hours WHERE day < :start")
    suspend fun pruneMidnight(start: Long)

    @Query("DELETE FROM midnight_hours")
    suspend fun clearMidnight()

    @Query("SELECT enabled FROM learning_control WHERE id = 1")
    suspend fun enabled(): Boolean?

    @Query("SELECT * FROM learning_control WHERE id = 1")
    fun observeControl(): Flow<LearningControl?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setControl(control: LearningControl)

    @Query("DELETE FROM learning_control")
    suspend fun resetControl()

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun record(row: ForecastRow)

    @Query("SELECT * FROM daily_forecasts WHERE target BETWEEN :start AND :end ORDER BY target DESC")
    suspend fun history(start: Long, end: Long): List<ForecastRow>

    @Query("DELETE FROM daily_forecasts")
    suspend fun clear()

    @Query("DELETE FROM daily_forecasts WHERE target < :start")
    suspend fun prune(start: Long)

    @Query("""SELECT dateStartEpochMillis AS day, totalScreenTimeMillis AS amount
        FROM daily_summaries WHERE dateStartEpochMillis >= :start AND dateStartEpochMillis < :end
        AND hasFullEventWindow = 1 AND totalScreenTimeMillis BETWEEN 0 AND 86400000""")
    suspend fun screen(start: Long, end: Long): List<Reading>

    // Verify each IST day before comparing weeks. Equal gaps in both weeks cancel in the net.
    @Query("""SELECT s.dateStartEpochMillis AS day, s.totalScreenTimeMillis AS amount
        FROM daily_summaries s LEFT JOIN app_usage_records a
        ON a.dateStartEpochMillis = s.dateStartEpochMillis
        WHERE s.dateStartEpochMillis >= :start AND s.dateStartEpochMillis < :end
        AND (s.dateStartEpochMillis - :start) % 86400000 = 0
        AND s.hasFullEventWindow = 1 AND s.totalScreenTimeMillis BETWEEN 0 AND 86400000
        GROUP BY s.dateStartEpochMillis, s.totalScreenTimeMillis, s.activeAppsCount
        HAVING COUNT(a.packageName) = s.activeAppsCount
        AND COALESCE(MIN(a.foregroundTimeMillis), 0) >= 0
        AND COALESCE(SUM(a.foregroundTimeMillis), 0) = s.totalScreenTimeMillis""")
    suspend fun verifiedAppDays(start: Long, end: Long): List<Reading>

    // IST days have a fixed 86,400,000 ms duration. Partial network reads carry the day start.
    @Query("""SELECT dateStartEpochMillis AS day, totalMobileBytes AS amount
        FROM daily_data_summaries WHERE dateStartEpochMillis >= :start AND dateStartEpochMillis < :end
        AND lastUpdatedEpochMillis >= dateStartEpochMillis + 86400000 AND totalMobileBytes >= 0""")
    suspend fun mobile(start: Long, end: Long): List<Reading>

    @Query("""SELECT MAX(appLabel) AS appLabel,
        SUM(CASE WHEN dateStartEpochMillis >= :middle THEN foregroundTimeMillis ELSE -foregroundTimeMillis END) AS change
        FROM app_usage_records WHERE dateStartEpochMillis >= :start AND dateStartEpochMillis < :end
        AND (dateStartEpochMillis - :start) % 86400000 = 0
        GROUP BY packageName ORDER BY packageName""")
    suspend fun changes(start: Long, middle: Long, end: Long): List<AppDelta>
}
