package io.yomzan.app.core.updater

import java.io.File
import java.security.MessageDigest

data class AppUpdateInfo(
    val latestVersion: String,
    val releaseNotes: ReleaseNotes,
    val apkSize: Long,
    val sha256: String
) {
    val fileName get() = assetName(latestVersion)
    val releaseUrl get() = "https://github.com/$REPOSITORY/releases/tag/v$latestVersion"
    val apkDownloadUrl get() = "https://github.com/$REPOSITORY/releases/download/v$latestVersion/$fileName"

    fun matches(file: File): Boolean {
        if (apkSize <= 0 || !file.isFile || file.length() != apkSize) return false
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count == -1) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }.equals(sha256, ignoreCase = true)
    }

    companion object {
        const val REPOSITORY = "zer0k7/Yomzan"
        private val versionTag = Regex("""v([0-9]+\.[0-9]+\.[0-9]+)""")
        private val shaRow = Regex("""(?m)^\| SHA-256 \| `([0-9a-fA-F]{64})` \|\r?$""")
        private val apiDigest = Regex("""sha256:([0-9a-fA-F]{64})""")

        fun assetName(version: String) = "yomzan-v$version.apk"

        fun version(tag: String) = versionTag.matchEntire(tag)?.groupValues?.get(1)

        fun checksum(digest: String?, body: String): String? {
            val published = shaRow.find(body)?.groupValues?.get(1)
            if (digest.isNullOrBlank()) return published
            val asset = apiDigest.matchEntire(digest)?.groupValues?.get(1) ?: return null
            return asset.takeIf { published == null || published.equals(it, ignoreCase = true) }
        }

        fun compareVersions(first: String, second: String): Int {
            val left = first.split('.').map(String::toInt)
            val right = second.split('.').map(String::toInt)
            for (i in 0 until maxOf(left.size, right.size)) {
                val order = (left.getOrNull(i) ?: 0).compareTo(right.getOrNull(i) ?: 0)
                if (order != 0) return order
            }
            return 0
        }
    }
}

sealed class UpdateState {
    data object Idle : UpdateState()
    data object Checking : UpdateState()
    data class UpdateAvailable(val info: AppUpdateInfo) : UpdateState()
    data class Downloading(val info: AppUpdateInfo, val downloadedBytes: Long) : UpdateState() {
        val progress get() = (downloadedBytes.toDouble() / info.apkSize).coerceIn(0.0, 1.0).toFloat()
    }
    data class ReadyToInstall(val info: AppUpdateInfo, val apkFile: File) : UpdateState()
    data object UpToDate : UpdateState()
    data class Error(val reason: Failure) : UpdateState()
}

enum class Failure { CHECK, ASSET, DOWNLOAD, INTEGRITY, INSTALL }
