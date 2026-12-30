package io.yomzan.app.data.repository

import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import android.os.UserHandle
import io.yomzan.app.core.util.PermissionHelper
import io.yomzan.app.data.datasource.NetworkStatsDataSource
import io.yomzan.app.domain.model.MobileTransfer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** One scan at a time. Never persist UID ownership across installs or assign a shared UID to one app. */
internal class MobileAppReader(private val context: Context, private val network: NetworkStatsDataSource) {
    private val owners = mutableMapOf<Int, Owner?>()
    private data class Owner(val pkg: String, val installedAt: Long)

    // Android 8–12 require the integer flags overload.
    @Suppress("DEPRECATION")
    private fun owner(uid: Int): Owner? {
        if (uid < Process.FIRST_APPLICATION_UID || UserHandle.getUserHandleForUid(uid) != Process.myUserHandle()) return null
        val pm = context.packageManager
        val pkg = pm.getPackagesForUid(uid)?.singleOrNull() ?: return null
        return try {
            val info = pm.getPackageInfo(pkg, 0)
            if (info.applicationInfo?.uid != uid || pm.getLaunchIntentForPackage(pkg) == null) null
            else Owner(pkg, info.firstInstallTime)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    suspend fun read(day: Long, end: Long): Map<String, MobileTransfer>? {
        currentCoroutineContext().ensureActive()
        if (end <= day) return null
        val counters = try {
            network.mobileByUid(day, end)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (denied: SecurityException) {
            if (!PermissionHelper.hasUsageStatsPermission(context)) throw denied
            null
        } catch (_: RuntimeException) {
            // Unavailable or invalid Android counters leave a gap, never a zero.
            null
        } ?: return null
        val traffic = mutableMapOf<String, MobileTransfer>()
        for ((uid, transfer) in counters) {
            currentCoroutineContext().ensureActive()
            if (uid !in owners) owners[uid] = owner(uid)
            val app = owners[uid] ?: continue
            // A reinstalled app can inherit a UID previously used by a different package.
            if (app.installedAt <= day) traffic[app.pkg] = transfer
        }
        return traffic
    }
}
