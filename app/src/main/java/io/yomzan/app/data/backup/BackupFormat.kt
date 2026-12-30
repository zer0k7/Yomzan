package io.yomzan.app.data.backup

import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.*
import java.io.DataInputStream
import java.io.DataOutputStream
import java.time.LocalDate

/** Fixed v1 projection, independent of Room's column order. No SQL or identifiers come from a file. */
internal enum class BackupTable(val table: String, names: String) {
    SETTINGS("user_settings", "id theme accent onboarded screenMinutes dataMb startDay interval allowanceGb warning lastAlert"),
    SCREEN("daily_summaries", "dateStartEpochMillis totalScreenTimeMillis topPackageName topAppLabel activeAppsCount lastUpdatedEpochMillis hasFullEventWindow"),
    ACTIVITY("app_usage_records", "id dateStartEpochMillis packageName appLabel foregroundTimeMillis launchCount lastTimeUsedMillis isRemoved category"),
    DATA("daily_data_summaries", "dateStartEpochMillis totalWifiRxBytes totalWifiTxBytes totalWifiBytes totalMobileRxBytes totalMobileTxBytes totalMobileBytes totalHotspotBytes grandTotalBytes lastUpdatedEpochMillis"),
    TRAFFIC("app_data_usage", "id dateStartEpochMillis packageName appLabel wifiRxBytes wifiTxBytes mobileRxBytes mobileTxBytes isRemoved isHotspot"),
    OVERRIDES("app_custom_overrides", "packageName customCategory isDistraction dailyLimitMinutes isWifiPreferred updatedAtEpochMillis");

    val columns = names.split(' ')
    val projection = columns.joinToString(",")
    val insert = "INSERT INTO $table ($projection) VALUES (${columns.joinToString(",") { "?" }})"
}

internal data class BackupInfo(
    val created: Long, val first: Long?, val last: Long?,
    val screenDays: Int, val dataDays: Int, val appGoals: Int
)

internal object BackupFormat {
    private const val MAX_TEXT = 256 * 1024
    private const val MAX_DATE = 32_503_680_000_000L // 3000-01-01 UTC
    private const val MAX_BYTES = Long.MAX_VALUE / 1_000_000
    private val text = setOf("theme", "accent", "interval", "topPackageName", "topAppLabel",
        "packageName", "appLabel", "category", "customCategory")
    private val nullable = setOf("lastAlert", "topPackageName", "topAppLabel", "customCategory", "dailyLimitMinutes")

    private fun validate(name: String, value: Any?) {
        if (value == null) {
            require(name in nullable)
            return
        }
        if (name in text) {
            require(value is String)
            when (name) {
                "theme" -> ThemeMode.valueOf(value)
                "accent" -> AccentColorPreset.valueOf(value)
                "interval" -> BillingInterval.valueOf(value)
                "packageName" -> require(value.isNotBlank())
            }
            return
        }
        require(value is Long)
        when (name) {
            "id" -> require(value in 1 until Long.MAX_VALUE)
            "onboarded", "warning", "isRemoved", "isHotspot", "isDistraction",
            "isWifiPreferred", "hasFullEventWindow" -> require(value in 0L..1L)
            "screenMinutes", "dailyLimitMinutes" -> require(value in 0L..DailyAppGoal.MAX.toLong())
            "dataMb", "activeAppsCount", "launchCount" -> require(value in 0L..Int.MAX_VALUE.toLong())
            "allowanceGb" -> require(value in 0L..BillingPlan.ALLOWANCE_RANGE.last.toLong())
            "startDay" -> require(LocalDate.ofEpochDay(value).year in 1970..2999)
            "dateStartEpochMillis" -> require(value in 0..MAX_DATE && DateTimeUtils.getStartOfDay(value) == value)
            else -> require(value in 0..if (name.endsWith("Bytes")) MAX_BYTES else MAX_DATE)
        }
    }

    fun writeRow(out: DataOutputStream, table: BackupTable, value: (Int) -> Any?) {
        out.writeBoolean(true)
        table.columns.forEachIndexed { index, name ->
            val item = value(index)
            validate(name, item)
            if (name in nullable) out.writeBoolean(item != null)
            when (item) {
                is Long -> out.writeLong(item)
                is String -> {
                    val bytes = item.toByteArray()
                    require(bytes.size <= MAX_TEXT)
                    out.writeInt(bytes.size)
                    out.write(bytes)
                }
            }
        }
    }

    private fun DataInputStream.flag(): Boolean = readUnsignedByte().also { require(it <= 1) } == 1

    /** The same parser is used for the preview and atomic import. */
    fun read(input: DataInputStream, accept: (BackupTable, List<Any?>) -> Unit = { _, _ -> }): BackupInfo {
        val created = input.readLong()
        require(created in 1..MAX_DATE)
        var first: Long? = null
        var last: Long? = null
        var screen = 0
        var data = 0
        var goals = 0
        for (table in BackupTable.entries) {
            var rows = 0
            while (input.flag()) {
                val row = table.columns.map { name ->
                    val value: Any? = when {
                        name in nullable && !input.flag() -> null
                        name in text -> {
                            val length = input.readInt()
                            require(length in 0..MAX_TEXT)
                            ByteArray(length).also(input::readFully).decodeToString(throwOnInvalidSequence = true)
                        }
                        else -> input.readLong()
                    }
                    validate(name, value)
                    value
                }
                when (table) {
                    BackupTable.SETTINGS -> require(rows == 0 && row.first() == 1L)
                    BackupTable.SCREEN, BackupTable.DATA -> {
                        val day = row.first() as Long
                        first = minOf(first ?: day, day)
                        last = maxOf(last ?: day, day)
                        if (table == BackupTable.SCREEN) screen++ else data++
                    }
                    BackupTable.OVERRIDES -> if (row[table.columns.indexOf("dailyLimitMinutes")] != null) goals++
                    else -> Unit
                }
                accept(table, row)
                rows++
            }
            if (table == BackupTable.SETTINGS) require(rows == 1)
        }
        return BackupInfo(created, first, last, screen, data, goals)
    }
}
