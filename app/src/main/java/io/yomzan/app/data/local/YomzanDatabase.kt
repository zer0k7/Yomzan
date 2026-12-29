package io.yomzan.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import io.yomzan.app.core.util.Constants
import io.yomzan.app.data.local.dao.AppOverrideDao
import io.yomzan.app.data.local.dao.NetworkUsageDao
import io.yomzan.app.data.local.dao.UsageDao
import io.yomzan.app.data.local.entity.AppDataUsageEntity
import io.yomzan.app.data.local.entity.AppOverrideEntity
import io.yomzan.app.data.local.entity.AppUsageEntity
import io.yomzan.app.data.local.entity.DailyDataUsageEntity
import io.yomzan.app.data.local.entity.DailySummaryEntity

@Database(
    entities = [
        AppUsageEntity::class,
        DailySummaryEntity::class,
        AppOverrideEntity::class,
        DailyDataUsageEntity::class,
        AppDataUsageEntity::class,
    ],
    version = Constants.DATABASE_VERSION,
    exportSchema = false
)
abstract class YomzanDatabase : RoomDatabase() {
    abstract fun usageDao(): UsageDao
    abstract fun appOverrideDao(): AppOverrideDao
    abstract fun networkUsageDao(): NetworkUsageDao
}
