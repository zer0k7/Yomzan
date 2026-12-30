package io.yomzan.app.ui.lock

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.yomzan.app.data.local.preferences.AppLockStore
import io.yomzan.app.domain.model.*
import io.yomzan.app.service.YomzanTileUpdater
import io.yomzan.app.ui.widget.YomzanWidgetUpdater
import io.yomzan.app.worker.CycleAlert
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AppLockViewModel @Inject constructor(
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutable = MutableStateFlow(AppLockState())
    internal val state = mutable.asStateFlow()

    init { read() }

    internal fun read() {
        mutable.value = AppLockState()
        viewModelScope.launch {
            AppLockStore.observe(context).catch {
                mutable.value = AppLockState(issue = LockIssue.STORAGE)
            }.collect { enabled ->
                mutable.update { it.copy(enabled = enabled, verified = enabled && it.verified) }
            }
        }
    }

    internal fun begin(action: LockAction): Boolean {
        if (mutable.value.busy) return false
        mutable.update { it.begin(action) }
        return mutable.value.pending == action
    }

    internal fun lock() { mutable.update { it.background() } }

    internal fun finish(success: Boolean, issue: LockIssue? = null) {
        val action = mutable.value.pending ?: return
        mutable.update { it.complete(success, issue) }
        if (!success || action == LockAction.UNLOCK) return
        val enabled = action == LockAction.ENABLE
        viewModelScope.launch {
            try {
                AppLockStore.save(context, enabled)
                mutable.update { it.copy(enabled = enabled, verified = enabled && it.verified) }
                if (enabled) {
                    CycleAlert.hideAmounts(context)
                    YomzanWidgetUpdater.redact(context)
                } else {
                    YomzanWidgetUpdater.updateAll(context)
                }
                YomzanTileUpdater.updateAll(context)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutable.update { it.copy(verified = false, issue = LockIssue.STORAGE) }
            } finally {
                mutable.update { it.copy(saving = false) }
            }
        }
    }
}
