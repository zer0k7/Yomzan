package io.yomzan.app.domain.model

import org.junit.Assert.*
import org.junit.Test

class AppLockStateTest {
    @Test fun unknownOrUnreadableSettingsNeverExposeContent() {
        for (issue in listOf(null, LockIssue.STORAGE)) {
            val state = AppLockState(issue = issue)
            assertTrue(state.locked)
            for (action in LockAction.entries) assertEquals(state, state.begin(action).complete(true))
        }
    }

    @Test fun launchRejectsDisableAndUnrequestedOrCancelledResults() {
        val locked = AppLockState(enabled = true)
        assertTrue(locked.complete(true).locked)
        assertEquals(locked, locked.begin(LockAction.DISABLE))
        val prompt = locked.begin(LockAction.UNLOCK)
        assertTrue(prompt.busy)
        assertEquals(prompt, prompt.begin(LockAction.DISABLE))
        val cancelled = prompt.complete(false)
        assertTrue(cancelled.locked)
        assertTrue(cancelled.complete(true).locked)
        assertFalse(cancelled.busy)
    }

    @Test fun unlockingDoesNotPersistAndLeavingRelocks() {
        val open = AppLockState(enabled = true).begin(LockAction.UNLOCK).complete(true)
        assertFalse(open.locked)
        assertFalse(open.saving)
        assertTrue(open.background().locked)
        assertTrue(AppLockState(enabled = open.enabled).locked)
        val rejected = open.begin(LockAction.DISABLE).background().complete(false)
        assertTrue(rejected.locked)
        assertTrue(rejected.enabled == true)
    }

    @Test fun settingChangesNeedFreshVerification() {
        val off = AppLockState(enabled = false)
        assertFalse(off.locked)
        assertEquals(off, off.begin(LockAction.UNLOCK))
        val failed = off.begin(LockAction.ENABLE).complete(false, LockIssue.NO_CREDENTIAL)
        assertEquals(LockIssue.NO_CREDENTIAL, failed.issue)
        assertFalse(failed.saving)
        val enabling = failed.begin(LockAction.ENABLE).complete(true)
        assertTrue(enabling.saving)
        assertTrue(enabling.background().copy(enabled = true).locked)
        val on = enabling.copy(enabled = true, saving = false)
        assertFalse(on.begin(LockAction.DISABLE).complete(false).saving)
        assertTrue(on.begin(LockAction.DISABLE).complete(true).saving)
    }
}
