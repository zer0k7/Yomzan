package io.yomzan.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import io.yomzan.app.data.local.entity.AppUsageEntity
import io.yomzan.app.data.local.entity.DailySummaryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface UsageDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateUsageList(records: List<AppUsageEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateSummary(summary: DailySummaryEntity)

    @Query("SELECT * FROM app_usage_records WHERE dateStartEpochMillis = :dateStartEpoch ORDER BY foregroundTimeMillis DESC")
    fun getUsageForDate(dateStartEpoch: Long): Flow<List<AppUsageEntity>>

    @Query("SELECT * FROM app_usage_records WHERE dateStartEpochMillis = :dateStartEpoch ORDER BY foregroundTimeMillis DESC")
    suspend fun getUsageForDateDirect(dateStartEpoch: Long): List<AppUsageEntity>

    @Query("SELECT * FROM app_usage_records WHERE dateStartEpochMillis >= :startEpoch AND dateStartEpochMillis < :endEpoch ORDER BY foregroundTimeMillis DESC")
    fun getUsageForRange(startEpoch: Long, endEpoch: Long): Flow<List<AppUsageEntity>>

    @Query("SELECT * FROM app_usage_records WHERE dateStartEpochMillis >= :startEpoch AND dateStartEpochMillis < :endEpoch ORDER BY foregroundTimeMillis DESC")
    suspend fun getUsageForRangeDirect(startEpoch: Long, endEpoch: Long): List<AppUsageEntity>

    @Query("SELECT * FROM daily_summaries WHERE dateStartEpochMillis >= :startEpoch AND dateStartEpochMillis < :endEpoch ORDER BY dateStartEpochMillis ASC")
    fun getSummariesInRange(startEpoch: Long, endEpoch: Long): Flow<List<DailySummaryEntity>>

    @Query("SELECT * FROM daily_summaries WHERE dateStartEpochMillis = :dateStartEpoch LIMIT 1")
    suspend fun getSummaryForDate(dateStartEpoch: Long): DailySummaryEntity?

    @Query("SELECT * FROM app_usage_records WHERE isRemoved = 1 ORDER BY dateStartEpochMillis DESC")
    fun getRemovedAppsUsage(): Flow<List<AppUsageEntity>>

    @Transaction
    suspend fun activePackagesForDrain(day: Long): Set<String>? {
        val summary = getSummaryForDate(day) ?: return null
        if (!summary.hasFullEventWindow || summary.totalScreenTimeMillis <= 0) return null
        val rows = getUsageForDateDirect(day)
        if (rows.size != summary.activeAppsCount ||
            rows.sumOf { it.foregroundTimeMillis } != summary.totalScreenTimeMillis) return null
        return rows.filter { it.foregroundTimeMillis > 0 || it.launchCount > 0 }
            .mapTo(hashSetOf()) { it.packageName }
    }

    @Query("UPDATE app_usage_records SET isRemoved = 1 WHERE packageName = :packageName")
    suspend fun markAppAsRemoved(packageName: String)

    @Query("SELECT DISTINCT packageName FROM app_usage_records WHERE isRemoved = 0")
    suspend fun getAllRecordedPackageNames(): List<String>

    @Query("SELECT MIN(dateStartEpochMillis) FROM daily_summaries")
    suspend fun getEarliestRecordedDate(): Long?

    @Query("SELECT COUNT(*) FROM daily_summaries")
    suspend fun getTotalDaysTracked(): Int

    @Query("SELECT * FROM daily_summaries ORDER BY dateStartEpochMillis ASC")
    suspend fun getAllSummariesDirect(): List<DailySummaryEntity>

    @Query("SELECT * FROM daily_summaries WHERE dateStartEpochMillis >= :startEpoch AND dateStartEpochMillis < :endEpoch ORDER BY dateStartEpochMillis ASC")
    suspend fun getSummariesInRangeDirect(startEpoch: Long, endEpoch: Long): List<DailySummaryEntity>

    @Query("SELECT enabled FROM learning_control WHERE id = 1")
    suspend fun learningEnabled(): Boolean?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveMidnight(row: MidnightRow)

    @Transaction
    suspend fun upsertDayUsageAndSummary(
        usageRecords: List<AppUsageEntity>,
        summary: DailySummaryEntity,
        midnight: MidnightRow? = null
    ) {
        insertOrUpdateUsageList(usageRecords)
        insertOrUpdateSummary(summary)
        // Read consent inside the write transaction so a concurrent pause or reset wins.
        if (midnight != null && summary.hasFullEventWindow && midnight.day == summary.dateStartEpochMillis &&
            midnight.dailyTotal == summary.totalScreenTimeMillis && learningEnabled() == true) {
            saveMidnight(midnight)
        }
    }
}
