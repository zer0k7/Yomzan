package io.yomzan.app.data.backup

import io.yomzan.app.core.util.DateTimeUtils
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.UUID

class BackupTest {
    private val password = UUID.randomUUID().toString().toCharArray()
    private val day = DateTimeUtils.getStartOfDay(1_800_000_000_000L)
    private val rows = mapOf(
        BackupTable.SETTINGS to listOf(1L, "AMOLED", "AMBER", 1L, 90L, 0L, 20000L, "EVERY_28_DAYS", 50L, 1L, day),
        BackupTable.SCREEN to listOf(day, 3000L, "p.a", null, 1L, day, 1L),
        BackupTable.ACTIVITY to listOf(1L, day, "p.a", "موسيقى", 3000L, 1L, day, 1L, "OTHER"),
        BackupTable.DATA to listOf(day, 1L, 2L, 3L, 8_000_000_000L, 4L, 8_000_000_004L, 5L, 8_000_000_007L, day),
        BackupTable.TRAFFIC to listOf(1L, day, "p.a", "音楽", 1L, 2L, 8_000_000_000L, 4L, 1L, 0L),
        BackupTable.OVERRIDES to listOf("p.a", null, 1L, 15L, 1L, day)
    )

    private fun encode() = ByteArrayOutputStream().also { stream ->
        BackupCipher.seal(stream, password) { out ->
            out.writeLong(day)
            for (table in BackupTable.entries) {
                BackupFormat.writeRow(out, table) { rows.getValue(table)[it] }
                out.writeBoolean(false)
            }
        }
    }.toByteArray()

    private fun decode(bytes: ByteArray, key: CharArray = password) =
        BackupCipher.open(bytes.inputStream(), key) { BackupFormat.read(it) }

    @Test fun everyFieldRoundTripsAndMetadataMatches() {
        val bytes = encode()
        val actual = mutableMapOf<BackupTable, List<Any?>>()
        val info = BackupCipher.open(bytes.inputStream(), password) {
            BackupFormat.read(it) { table, row -> actual[table] = row }
        }
        assertEquals(rows, actual)
        assertEquals(BackupInfo(day, day, day, 1, 1, 1), info)
        assertFalse(bytes.contentEquals(encode()))
    }

    @Test fun badPasswordTamperingTruncationAndTrailingDataFail() {
        val bytes = encode()
        assertThrows(Exception::class.java) { decode(bytes, password.reversedArray()) }
        val changed = bytes.copyOf()
        val index = changed.size / 2
        changed[index] = (changed[index].toInt() xor 1).toByte()
        for (bad in listOf(changed, bytes.copyOf(bytes.size - 1), bytes + 1.toByte(), byteArrayOf(0))) {
            assertThrows(Exception::class.java) { decode(bad) }
        }
    }

    @Test fun largeHistoriesStreamThroughMultipleAuthenticatedFrames() {
        val bytes = ByteArrayOutputStream()
        val count = 25_000
        BackupCipher.seal(bytes, password) { out ->
            out.writeLong(day)
            for (table in BackupTable.entries) {
                if (table == BackupTable.SETTINGS) BackupFormat.writeRow(out, table) { rows.getValue(table)[it] }
                if (table == BackupTable.ACTIVITY) repeat(count) { i ->
                    BackupFormat.writeRow(out, table) {
                        when (it) {
                            0 -> i + 1L
                            2 -> "app.$i"
                            else -> rows.getValue(table)[it]
                        }
                    }
                }
                out.writeBoolean(false)
            }
        }
        var restored = 0
        BackupCipher.open(bytes.toByteArray().inputStream(), password) { data ->
            BackupFormat.read(data) { table, row ->
                if (table == BackupTable.ACTIVITY) assertEquals("app.${restored++}", row[2])
            }
        }
        assertEquals(count, restored)
    }

    @Test fun authenticatedButMissingSettingsCannotReplaceData() {
        val bytes = ByteArrayOutputStream()
        BackupCipher.seal(bytes, password) { it.writeLong(day); it.writeBoolean(false) }
        assertThrows(IllegalArgumentException::class.java) { decode(bytes.toByteArray()) }
    }
}
