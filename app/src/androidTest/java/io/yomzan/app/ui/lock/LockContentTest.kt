package io.yomzan.app.ui.lock

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import io.yomzan.app.domain.model.*
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class LockContentTest {
    @Test fun unlockRequestsVerificationAndOffersNoDisableAction() = runComposeUiTest {
        var request: LockAction? = null
        setContent {
            MaterialTheme { LockScreen(LockControls(AppLockState(enabled = true), { request = it }, {}, {})) }
        }
        onNodeWithText("Turn off App Lock").assertDoesNotExist()
        onNodeWithText("Unlock Yomzan").performTouchInput { click() }
        runOnIdle { assertEquals(LockAction.UNLOCK, request) }
    }

    @Test fun storageFailureOnlyAllowsRetry() = runComposeUiTest {
        var retried = false
        setContent {
            MaterialTheme {
                LockScreen(LockControls(AppLockState(issue = LockIssue.STORAGE), { error("Unexpected unlock") },
                    {}, { retried = true }))
            }
        }
        onNodeWithText("Unlock Yomzan").assertDoesNotExist()
        onNodeWithText("Try again").performClick()
        runOnIdle { assertEquals(true, retried) }
    }

    @Test fun lockNowAndDisableHaveDifferentActions() = runComposeUiTest {
        var locked = false
        var request: LockAction? = null
        setContent {
            MaterialTheme {
                Column {
                    LockSettings(LockControls(AppLockState(enabled = true, verified = true),
                        { request = it }, { locked = true }, {}))
                }
            }
        }
        val disable = onNodeWithText("Turn off App Lock")
        disable.performSemanticsAction(SemanticsActions.RequestFocus)
        disable.performKeyInput { pressKey(Key.Enter) }
        runOnIdle { assertEquals(LockAction.DISABLE, request) }
        onNodeWithText("Lock now").performClick()
        runOnIdle { assertEquals(true, locked) }
    }
}
