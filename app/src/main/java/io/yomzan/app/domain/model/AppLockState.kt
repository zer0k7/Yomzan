package io.yomzan.app.domain.model

internal enum class LockAction { ENABLE, DISABLE, UNLOCK }
internal enum class LockIssue { NO_CREDENTIAL, UNAVAILABLE, STORAGE }

/** Deliberately never saved to disk, SavedStateHandle or a backup. */
internal data class AppLockState(
    val enabled: Boolean? = null, val verified: Boolean = false,
    val pending: LockAction? = null, val saving: Boolean = false, val issue: LockIssue? = null
) {
    val locked get() = enabled != false && !verified
    val busy get() = pending != null || saving
    fun begin(action: LockAction): AppLockState {
        if (enabled == null || busy) return this
        val allowed = when {
            !enabled -> LockAction.ENABLE
            locked -> LockAction.UNLOCK
            else -> LockAction.DISABLE
        }
        return if (action == allowed) copy(pending = action, issue = null) else this
    }

    fun background() = copy(verified = false)

    fun complete(success: Boolean, error: LockIssue? = null): AppLockState {
        val action = pending ?: return this
        if (!success) return copy(pending = null, issue = error)
        return copy(verified = true, pending = null, saving = action != LockAction.UNLOCK, issue = null)
    }
}
