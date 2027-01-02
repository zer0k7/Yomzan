package io.yomzan.app.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import io.yomzan.app.core.util.Constants

// Bring schemas 1–5 to 6 before adding coverage.
private val legacyMigrations: List<Migration> = (1..5).map { version ->
    object : Migration(version, 6) {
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
}

private val eventCoverage = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // A saved total alone does not establish when Android's retained events began.
        db.execSQL("ALTER TABLE daily_summaries ADD COLUMN hasFullEventWindow INTEGER NOT NULL DEFAULT 0")
    }
}

private val settings = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE user_settings (
            id INTEGER NOT NULL PRIMARY KEY, theme TEXT NOT NULL, accent TEXT NOT NULL,
            onboarded INTEGER NOT NULL, screenMinutes INTEGER NOT NULL, dataMb INTEGER NOT NULL,
            startDay INTEGER NOT NULL, interval TEXT NOT NULL, allowanceGb INTEGER NOT NULL,
            warning INTEGER NOT NULL, lastAlert INTEGER)""")
    }
}

private val intelligence = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE learning_control (
            id INTEGER NOT NULL PRIMARY KEY, enabled INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE daily_forecasts (
            target INTEGER NOT NULL, metric TEXT NOT NULL, created INTEGER NOT NULL,
            predicted INTEGER NOT NULL, method TEXT NOT NULL, observations INTEGER NOT NULL,
            comparisons INTEGER NOT NULL, validationError INTEGER, baselineError INTEGER,
            PRIMARY KEY(target, metric))""")
    }
}

private val midnightHours = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE midnight_hours (
            day INTEGER NOT NULL PRIMARY KEY, firstHour INTEGER NOT NULL,
            lastHour INTEGER NOT NULL, dailyTotal INTEGER NOT NULL)""")
    }
}

private val experiments = object : Migration(10, Constants.DATABASE_VERSION) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE personal_experiments (
            startDay INTEGER NOT NULL PRIMARY KEY, metric TEXT NOT NULL,
            target INTEGER NOT NULL, pkg TEXT, label TEXT)""")
    }
}

internal val historyMigrations: Array<Migration> =
    (legacyMigrations + eventCoverage + settings + intelligence + midnightHours + experiments).toTypedArray()
