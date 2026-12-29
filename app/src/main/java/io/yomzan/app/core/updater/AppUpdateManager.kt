package io.yomzan.app.core.updater

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import io.yomzan.app.BuildConfig
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.data.local.preferences.UserPreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class AppUpdateManager(
    private val context: Context,
    private val preferences: UserPreferencesRepository
) {
    private companion object {
        const val LATEST = "https://api.github.com/repos/${AppUpdateInfo.REPOSITORY}/releases/latest"
        const val TIMEOUT_MILLIS = 20_000
        const val MAX_REDIRECTS = 8
        const val DOWNLOAD_BUFFER = 64 * 1024
    }

    // This application-scoped operation survives activity recreation.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val updateState = state.asStateFlow()
    private val visible = MutableStateFlow(false)
    val isDialogVisible = visible.asStateFlow()
    private var operation: Job? = null
    private var automatic = false

    fun dismissDialog() {
        visible.value = false
    }

    fun checkForUpdates(silent: Boolean = false) {
        if (operation?.isActive == true) {
            if (!silent) {
                automatic = false
                visible.value = true
            }
            return
        }
        if (silent && visible.value) return
        automatic = silent
        state.value = UpdateState.Checking
        visible.value = !silent
        operation = scope.launch {
            try {
                val day = DateTimeUtils.getStartOfDay()
                val checkedToday = automatic && preferences.checkedForUpdatesOn(day)
                if (checkedToday && automatic) {
                    state.value = UpdateState.Idle
                    return@launch
                }
                val result = withContext(Dispatchers.IO) { fetchRelease() }
                val info = when (result) {
                    is UpdateState.UpdateAvailable -> result.info
                    is UpdateState.ReadyToInstall -> result.info
                    else -> null
                }
                val firstPrompt = if (result is UpdateState.Error) false else {
                    try {
                        preferences.recordUpdateCheck(day, info?.latestVersion)
                    } catch (_: IOException) {
                        false
                    }
                }
                state.value = result
                if (automatic && firstPrompt) visible.value = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                state.value = UpdateState.Error(Failure.CHECK)
            }
        }
    }

    private fun fetchRelease(): UpdateState {
        val json = readUrl(LATEST) { connection ->
            JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        }
        val version = AppUpdateInfo.version(json.getString("tag_name"))
            ?: return UpdateState.Error(Failure.ASSET)
        if (AppUpdateInfo.compareVersions(version, BuildConfig.VERSION_NAME) <= 0) return UpdateState.UpToDate

        val body = json.optString("body").takeUnless { json.isNull("body") }.orEmpty()
        val assets = json.getJSONArray("assets")
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
            .singleOrNull { it.optString("name") == AppUpdateInfo.assetName(version) }
            ?: return UpdateState.Error(Failure.ASSET)
        val size = apk.optLong("size")
        val digest = AppUpdateInfo.checksum(apk.optString("digest").takeUnless { apk.isNull("digest") }, body)
        if (size <= 0 || digest == null) return UpdateState.Error(Failure.ASSET)

        val info = AppUpdateInfo(version, ReleaseNotes.parse(body), size, digest)
        val cached = File(updateDirectory(), info.fileName)
        return if (info.matches(cached)) UpdateState.ReadyToInstall(info, cached)
            else UpdateState.UpdateAvailable(info)
    }

    private fun updateDirectory() = File(context.cacheDir, "apk_updates").apply {
        if (!isDirectory && !mkdirs()) throw IOException()
    }

    fun startDownload(info: AppUpdateInfo) {
        if (operation?.isActive == true || (state.value as? UpdateState.UpdateAvailable)?.info != info) return
        state.value = UpdateState.Downloading(info, 0)
        operation = scope.launch {
            try {
                state.value = withContext(Dispatchers.IO) { download(info) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                state.value = UpdateState.Error(Failure.DOWNLOAD)
            }
        }
    }

    private fun download(info: AppUpdateInfo): UpdateState {
        val folder = updateDirectory()
        folder.listFiles()?.filter { it.isFile }?.forEach { it.delete() }
        val target = File(folder, info.fileName)
        val temp = File.createTempFile("update-", ".part", folder)
        try {
            readUrl(info.apkDownloadUrl) { connection ->
                connection.inputStream.use { input ->
                    temp.outputStream().use { output ->
                        val buffer = ByteArray(DOWNLOAD_BUFFER)
                        var received = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count == -1) break
                            received += count
                            if (received > info.apkSize) throw IOException()
                            output.write(buffer, 0, count)
                            state.value = UpdateState.Downloading(info, received)
                        }
                    }
                }
            }
            if (!info.matches(temp)) return UpdateState.Error(Failure.INTEGRITY)
            if (!temp.renameTo(target)) throw IOException()
            return UpdateState.ReadyToInstall(info, target)
        } finally {
            temp.delete()
        }
    }

    fun installApk(apkFile: File) {
        val ready = state.value as? UpdateState.ReadyToInstall ?: return
        if (operation?.isActive == true || apkFile != ready.apkFile) return
        operation = scope.launch {
            try {
                if (!withContext(Dispatchers.IO) { ready.info.matches(apkFile) }) {
                    state.value = UpdateState.Error(Failure.INTEGRITY)
                    return@launch
                }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
                context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                state.value = UpdateState.Error(Failure.INSTALL)
            }
        }
    }

    private fun <T> readUrl(address: String, read: (HttpURLConnection) -> T): T {
        var url = URL(address)
        repeat(MAX_REDIRECTS + 1) {
            if (url.protocol != "https") throw IOException()
            val connection = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = TIMEOUT_MILLIS
                readTimeout = TIMEOUT_MILLIS
                setRequestProperty("User-Agent", "Yomzan-Android-App")
            }
            try {
                when (connection.responseCode) {
                    HttpURLConnection.HTTP_OK -> return read(connection)
                    301, 302, 303, 307, 308 -> url = URL(url, connection.getHeaderField("Location") ?: throw IOException())
                    else -> throw IOException()
                }
            } finally {
                connection.disconnect()
            }
        }
        throw IOException()
    }
}
