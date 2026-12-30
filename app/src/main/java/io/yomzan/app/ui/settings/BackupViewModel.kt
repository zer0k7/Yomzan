package io.yomzan.app.ui.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.yomzan.app.R
import io.yomzan.app.data.backup.*
import io.yomzan.app.worker.CycleAlert
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BackupViewModel @Inject constructor(
    private val repository: BackupRepository,
    private val alert: CycleAlert
) : ViewModel() {
    private val current = MutableStateFlow(BackupState())
    internal val state = current.asStateFlow()
    private var source: Uri? = null
    private var secret: CharArray? = null
    private var reviewed: PendingBackup? = null

    private fun clearPending() {
        secret?.fill('\u0000')
        secret = null
        reviewed?.close()
        reviewed = null
        source = null
    }

    internal fun reset() {
        if (current.value.busy) return
        clearPending()
        current.value = BackupState()
    }

    internal fun create() {
        if (!current.value.busy) current.value = BackupState(BackupStep.CREATE)
    }

    internal fun select(uri: Uri?) {
        if (current.value.busy || uri == null) return
        clearPending()
        source = uri
        current.value = BackupState(BackupStep.UNLOCK)
    }

    internal fun pickerFailed() {
        reset()
        current.value = BackupState(error = R.string.backup_picker_error)
    }

    internal fun beforeSave(password: String) {
        clearPending()
        secret = password.toCharArray()
    }

    internal fun destination(uri: Uri?) {
        val password = secret ?: return
        if (uri == null) {
            clearPending()
            return
        }
        runOperation(BackupStep.CREATE, R.string.backup_save_error) {
            try {
                repository.save(uri, password)
                BackupState(BackupStep.SAVED)
            } finally {
                clearPending()
            }
        }
    }

    internal fun inspect(input: String) {
        val uri = source ?: return
        runOperation(BackupStep.UNLOCK, R.string.backup_unlock_error) {
            val password = input.toCharArray()
            try {
                val pending = repository.inspect(uri, password)
                reviewed = pending
                secret = password
                BackupState(BackupStep.REVIEW, pending.info)
            } finally {
                if (secret !== password) password.fill('\u0000')
            }
        }
    }

    internal fun restore() {
        val pending = reviewed ?: return
        val password = secret ?: return
        runOperation(BackupStep.REVIEW, R.string.backup_restore_error) {
            repository.restore(pending, password)
            clearPending()
            runCatching { alert.dismiss() }
            BackupState(BackupStep.RESTORED, pending.info)
        }
    }

    private fun runOperation(step: BackupStep, failure: Int, work: suspend () -> BackupState) {
        val initial = current.value
        if (initial.busy || initial.step != step) return
        current.value = initial.copy(busy = true, error = null)
        viewModelScope.launch {
            current.value = try {
                work()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: BackupCipher.UnsupportedVersion) {
                initial.copy(error = R.string.backup_version_error)
            } catch (_: Exception) {
                initial.copy(error = failure)
            }
        }
    }

    override fun onCleared() {
        clearPending()
        super.onCleared()
    }
}
