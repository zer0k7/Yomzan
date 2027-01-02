package io.yomzan.app.data.backup

import android.database.Cursor
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteStatement
import io.yomzan.app.data.local.YomzanDatabase
import io.yomzan.app.data.repository.HistoryWrites
import java.io.*

internal suspend fun YomzanDatabase.eraseHistory() = HistoryWrites.exclusive {
    withTransaction { openHelper.writableDatabase.clearHistory() }
}

private fun SupportSQLiteDatabase.clearHistory() {
    // Never compare pre-restore forecasts against a different history.
    execSQL("DELETE FROM daily_forecasts")
    execSQL("DELETE FROM midnight_hours")
    execSQL("DELETE FROM personal_experiments")
    execSQL("DELETE FROM learning_control")
    BackupTable.entries.filterNot { it == BackupTable.SETTINGS }.forEach { execSQL("DELETE FROM ${it.table}") }
}

/** Capture a consistent snapshot into an app-private encrypted stream, never a live SQLite file. */
internal suspend fun YomzanDatabase.writeBackup(output: OutputStream, password: CharArray) {
    withTransaction {
        val db = openHelper.writableDatabase
        BackupCipher.seal(output, password) { out ->
            out.writeLong(System.currentTimeMillis())
            for (table in BackupTable.entries) {
                db.query("SELECT ${table.projection} FROM ${table.table}").use { rows ->
                    while (rows.moveToNext()) {
                        BackupFormat.writeRow(out, table) { index ->
                            when (rows.getType(index)) {
                                Cursor.FIELD_TYPE_NULL -> null
                                Cursor.FIELD_TYPE_INTEGER -> rows.getLong(index)
                                Cursor.FIELD_TYPE_STRING -> rows.getString(index)
                                else -> error("Unsupported database value")
                            }
                        }
                    }
                    if (table == BackupTable.SETTINGS) check(rows.count == 1)
                }
                out.writeBoolean(false)
            }
        }
    }
}

internal suspend fun YomzanDatabase.restoreBackup(input: InputStream, password: CharArray, expected: BackupInfo) =
    HistoryWrites.exclusive {
        withTransaction {
            val db = openHelper.writableDatabase
            db.clearHistory()
            db.execSQL("DELETE FROM user_settings")
            val statements = mutableMapOf<BackupTable, SupportSQLiteStatement>()
            try {
                val restored = BackupCipher.open(input, password) { data ->
                    BackupFormat.read(data) { table, values ->
                        val insert = statements.getOrPut(table) { db.compileStatement(table.insert) }
                        values.forEachIndexed { index, value ->
                            when (value) {
                                null -> insert.bindNull(index + 1)
                                is String -> insert.bindString(index + 1, value)
                                is Long -> insert.bindLong(index + 1, value)
                                else -> error("Unsupported backup value")
                            }
                        }
                        check(insert.executeInsert() != -1L)
                    }
                }
                check(restored == expected)
            } finally {
                statements.values.forEach { it.close() }
            }
        }
    }
