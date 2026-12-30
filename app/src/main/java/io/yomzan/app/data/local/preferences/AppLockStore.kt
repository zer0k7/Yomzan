package io.yomzan.app.data.local.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Device-local only. Room history restores and erasure never alter this preference. */
internal object AppLockStore {
    private val key = booleanPreferencesKey("device_app_lock")
    private val publication = Mutex()

    fun observe(context: Context) = context.applicationContext.dataStore.data.map { it[key] ?: false }
        .distinctUntilChanged()

    suspend fun save(context: Context, enabled: Boolean) = publication.withLock {
        context.applicationContext.dataStore.edit { it[key] = enabled }
    }

    // Serialize the final publication with lock changes, including workers started before locking.
    suspend fun publish(context: Context, render: (hidden: Boolean) -> Unit) = publication.withLock {
        val hidden = try {
            observe(context).first()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            true
        }
        render(hidden)
    }
}
