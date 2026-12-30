package io.yomzan.app.core.updater

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import io.yomzan.app.BuildConfig
import io.yomzan.app.worker.ReleaseAlerts
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private var resumed = false

    private val checks = Mutex()
    private val alerts = Mutex()
    private val alertError = MutableStateFlow(false)
    val releaseAlertError = alertError.asStateFlow()
    val releaseAlerts = preferences.releaseAlerts.catch { error ->
        if (error !is IOException) throw error
        alertError.value = true
        emit(false)
    }

    fun setReleaseAlerts(enabled: Boolean) {
        scope.launch {
            alerts.withLock {
                alertError.value = false
                try {
                    if (enabled && !ReleaseAlerts.allowed(context)) {
                        alertError.value = true
                        return@withLock
                    }
                    if (enabled) {
                        ReleaseAlerts.schedule(context, true)
                        preferences.setReleaseAlerts(true)
                    } else {
                        preferences.setReleaseAlerts(false)
                        ReleaseAlerts.dismiss(context)
                        ReleaseAlerts.schedule(context, false)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    alertError.value = true
                }
            }
        }
    }

    // Serialize checks with the foreground so one version can only surface once.
    internal suspend fun checkInBackground() {
        if (!preferences.releaseAlerts.first() || !ReleaseAlerts.allowed(context) ||
            !preferences.userSettingsFlow.first().isOnboardingCompleted) return
        checks.withLock {
            if (!UpdatePolicy.due(System.currentTimeMillis(), preferences.lastUpdateCheck())) return
            val result = withContext(Dispatchers.IO) { fetchRelease(inspectCache = false) }
            if (result is UpdateState.Error) return
            alerts.withLock {
                if (!preferences.releaseAlerts.first() || !ReleaseAlerts.allowed(context)) return
                val version = (result as? UpdateState.UpdateAvailable)?.info?.latestVersion
                if (version == null) {
                    ReleaseAlerts.dismiss(context)
                } else if (UpdatePolicy.shouldAnnounce(version, preferences.lastUpdateShown())) {
                    if (!ReleaseAlerts.post(context, version)) return
                }
                preferences.recordUpdateCheck(System.currentTimeMillis(), version)
            }
        }
    }

    fun dismissDialog() {
        visible.value = false
    }

    fun onResume(fromNotification: Boolean) {
        resumed = true
        checkForUpdates(silent = !fromNotification)
    }

    fun onPause() {
        resumed = false
    }

    fun openUpdates() {
        when {
            operation?.isActive == true -> checkForUpdates()
            state.value is UpdateState.ReadyToInstall || state.value is UpdateState.UpdateAvailable ->
                visible.value = true
            else -> checkForUpdates()
        }
    }

    fun checkForUpdates(silent: Boolean = false) {
        if (operation?.isActive == true) {
            if (!silent) {
                if (automatic) state.value = UpdateState.Checking
                automatic = false
                visible.value = true
            }
            return
        }
        if (silent && visible.value) return
        val cached = state.value as? UpdateState.ReadyToInstall
        automatic = silent
        if (!silent) state.value = UpdateState.Checking
        visible.value = !silent
        operation = scope.launch {
            try {
                checks.withLock {
                    if (automatic) {
                        val due = UpdatePolicy.due(System.currentTimeMillis(), preferences.lastUpdateCheck())
                        if (!due && automatic) {
                            return@withLock
                        }
                    }
                    if (!automatic || cached == null) state.value = UpdateState.Checking
                    val result = withContext(Dispatchers.IO) { fetchRelease() }
                    if (result is UpdateState.Error && automatic && cached != null) return@withLock
                    val version = when (result) {
                        is UpdateState.UpdateAvailable -> result.info.latestVersion
                        is UpdateState.ReadyToInstall -> result.info.latestVersion
                        else -> null
                    }
                    // A delayed response must not consume the announcement while Yomzan is locked or closed.
                    val canPresent = resumed && (automatic || visible.value)
                    val firstPrompt = if (result is UpdateState.Error || (version != null && !canPresent)) false else {
                        try {
                            preferences.recordUpdateCheck(System.currentTimeMillis(), version)
                        } catch (_: IOException) {
                            false
                        }
                    }
                    state.value = result
                    if (automatic && firstPrompt) visible.value = true
                    if (result == UpdateState.UpToDate || (visible.value && version != null)) {
                        ReleaseAlerts.dismiss(context)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                state.value = if (automatic && cached != null) cached else UpdateState.Error(Failure.CHECK)
            } finally {
                automatic = false
            }
        }
    }

    private fun fetchRelease(inspectCache: Boolean = true): UpdateState {
        val json = readUrl(LATEST) { connection ->
            JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        }
        val result = parseGitHubRelease(json, BuildConfig.VERSION_NAME)
        if (!inspectCache || result !is UpdateState.UpdateAvailable) return result
        val info = result.info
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
                useCaches = false
                if (address == LATEST) setRequestProperty("Accept", "application/vnd.github+json")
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
