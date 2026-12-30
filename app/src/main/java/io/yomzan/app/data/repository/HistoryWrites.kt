package io.yomzan.app.data.repository

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Don't let an in-flight sync write its pre-restore snapshot after a replacement. */
internal object HistoryWrites {
    val screen = Mutex()
    val network = Mutex()

    suspend fun <T> exclusive(action: suspend () -> T): T =
        screen.withLock { network.withLock { action() } }
}
