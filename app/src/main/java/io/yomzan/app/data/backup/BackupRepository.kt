package io.yomzan.app.data.backup

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import io.yomzan.app.data.local.YomzanDatabase
import io.yomzan.app.data.local.preferences.UserPreferencesRepository
import kotlinx.coroutines.*
import java.io.*
import java.security.MessageDigest
import java.security.DigestOutputStream
import javax.inject.Inject

internal class PendingBackup(val file: File, val info: BackupInfo) : Closeable {
    override fun close() { file.delete() }
}

class BackupRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: YomzanDatabase,
    private val preferences: UserPreferencesRepository
) {
    private val resolver get() = context.contentResolver

    private fun temp() = File.createTempFile("yomzan-", ".encrypted", context.cacheDir)

    internal suspend fun save(uri: Uri, password: CharArray) = withContext(Dispatchers.IO) {
        require(uri.scheme == "content")
        preferences.initialize()
        val file = temp()
        try {
            file.outputStream().buffered().use { database.writeBackup(it, password) }
            if (file.length() > MAX_FILE_BYTES) throw IOException()
            ensureActive()
            val hash = MessageDigest.getInstance("SHA-256")
            val output = resolver.openOutputStream(uri, "wt") ?: throw IOException()
            DigestOutputStream(output, hash).use { sink -> file.inputStream().use { it.copyTo(sink) } }
            val original = hash.digest()
            val input = resolver.openInputStream(uri) ?: throw IOException()
            input.use {
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var remaining = file.length()
                while (remaining > 0) {
                    ensureActive()
                    val count = it.read(buffer)
                    if (count <= 0) throw IOException()
                    hash.update(buffer, 0, count)
                    remaining -= count
                }
                if (remaining != 0L || it.read() != -1 || !MessageDigest.isEqual(original, hash.digest())) throw IOException()
            }
        } finally {
            file.delete()
        }
    }

    internal suspend fun inspect(uri: Uri, password: CharArray): PendingBackup = withContext(Dispatchers.IO) {
        require(uri.scheme == "content")
        val file = temp()
        try {
            // Retain only encrypted bytes. A provider cannot change the reviewed file before confirmation.
            val input = resolver.openInputStream(uri) ?: throw IOException()
            input.use { source ->
                file.outputStream().use { sink ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var size = 0L
                    while (true) {
                        ensureActive()
                        val n = source.read(buffer)
                        if (n < 0) break
                        size += n
                        if (n == 0 || size > MAX_FILE_BYTES) throw IOException()
                        sink.write(buffer, 0, n)
                    }
                }
            }
            val info = file.inputStream().buffered().use { stream ->
                BackupCipher.open(stream, password) { BackupFormat.read(it) }
            }
            ensureActive()
            PendingBackup(file, info)
        } catch (error: Exception) {
            file.delete()
            throw error
        }
    }

    internal suspend fun restore(backup: PendingBackup, password: CharArray) = withContext(Dispatchers.IO) {
        backup.file.inputStream().buffered().use { database.restoreBackup(it, password, backup.info) }
    }

    private companion object {
        const val MAX_FILE_BYTES = 1_073_741_824L
    }
}
