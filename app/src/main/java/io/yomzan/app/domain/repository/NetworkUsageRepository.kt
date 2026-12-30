package io.yomzan.app.domain.repository

import io.yomzan.app.domain.model.DailyDataUsageSummary
import io.yomzan.app.domain.model.DataFilter
import kotlinx.coroutines.flow.Flow

interface NetworkUsageRepository {
    fun getDailyDataUsage(dateMillis: Long, filter: DataFilter): Flow<DailyDataUsageSummary>
    fun getDataUsageRange(startMillis: Long, endMillis: Long, filter: DataFilter): Flow<DailyDataUsageSummary>
    /** Cycle-wide mobile total after the worker has refreshed today. */
    suspend fun getSyncedMobileBytes(startMillis: Long, endMillis: Long): Long
    /** True only for a fresh reading, never a fallback to saved history. */
    suspend fun syncDataUsage(dateMillis: Long): Boolean
    suspend fun syncDateRange(startMillis: Long, endMillis: Long)
}
