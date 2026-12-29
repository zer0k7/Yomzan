package io.yomzan.app.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import io.yomzan.app.core.util.Constants

// Users can skip releases. Upgrade directly from every previously shipped schema.
internal val historyMigrations: Array<Migration> = (1..5).map { version ->
    object : Migration(version, Constants.DATABASE_VERSION) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""CREATE TABLE IF NOT EXISTS app_custom_overrides (
                packageName TEXT NOT NULL PRIMARY KEY, customCategory TEXT,
                isDistraction INTEGER NOT NULL, dailyLimitMinutes INTEGER,
                isWifiPreferred INTEGER NOT NULL, updatedAtEpochMillis INTEGER NOT NULL)""")
            val hasWifiPreference = db.query("PRAGMA table_info(app_custom_overrides)").use { cursor ->
                val name = cursor.getColumnIndexOrThrow("name")
                generateSequence { if (cursor.moveToNext()) cursor.getString(name) else null }
                    .any { it == "isWifiPreferred" }
            }
            if (!hasWifiPreference) {
                db.execSQL("ALTER TABLE app_custom_overrides ADD COLUMN isWifiPreferred INTEGER NOT NULL DEFAULT 0")
            }
            db.execSQL("""CREATE TABLE IF NOT EXISTS daily_data_summaries (
                dateStartEpochMillis INTEGER NOT NULL PRIMARY KEY,
                totalWifiRxBytes INTEGER NOT NULL, totalWifiTxBytes INTEGER NOT NULL,
                totalWifiBytes INTEGER NOT NULL, totalMobileRxBytes INTEGER NOT NULL,
                totalMobileTxBytes INTEGER NOT NULL, totalMobileBytes INTEGER NOT NULL,
                totalHotspotBytes INTEGER NOT NULL, grandTotalBytes INTEGER NOT NULL,
                lastUpdatedEpochMillis INTEGER NOT NULL)""")
            db.execSQL("""CREATE TABLE IF NOT EXISTS app_data_usage (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, dateStartEpochMillis INTEGER NOT NULL,
                packageName TEXT NOT NULL, appLabel TEXT NOT NULL, wifiRxBytes INTEGER NOT NULL,
                wifiTxBytes INTEGER NOT NULL, mobileRxBytes INTEGER NOT NULL, mobileTxBytes INTEGER NOT NULL,
                isRemoved INTEGER NOT NULL, isHotspot INTEGER NOT NULL)""")
            db.execSQL("""CREATE UNIQUE INDEX IF NOT EXISTS index_app_data_usage_dateStartEpochMillis_packageName
                ON app_data_usage(dateStartEpochMillis, packageName)""")
            db.execSQL("""CREATE INDEX IF NOT EXISTS index_app_data_usage_dateStartEpochMillis
                ON app_data_usage(dateStartEpochMillis)""")
            db.execSQL("DROP TABLE IF EXISTS notification_events")
        }
    }
}.toTypedArray()
