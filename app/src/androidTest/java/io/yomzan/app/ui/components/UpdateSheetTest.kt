package io.yomzan.app.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import io.yomzan.app.core.updater.AppUpdateInfo
import io.yomzan.app.core.updater.Failure
import io.yomzan.app.core.updater.ReleaseNotes
import io.yomzan.app.core.updater.UpdateState
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class UpdateSheetTest {
    private val release = AppUpdateInfo("2.2.0", ReleaseNotes(listOf("New review"), listOf("Better reports")),
        4096L, "a".repeat(64))

    @Test fun touchStartsOnlyTheSelectedDownloadAndCanHideIt() = runComposeUiTest {
        val state = mutableStateOf<UpdateState>(UpdateState.UpdateAvailable(release))
        val visible = mutableStateOf(true)
        setContent {
            MaterialTheme {
                UpdateSheet(state.value, visible.value, false, false, { error("Unexpected permission change") },
                    { visible.value = false }, {
                        assertEquals(release, it)
                        state.value = UpdateState.Downloading(it, 2048L)
                    }, { error("Unexpected installation") }, { error("Unexpected retry") })
            }
        }
        onNodeWithText("New review").assertExists()
        onNodeWithText("Better reports").performScrollTo().assertIsDisplayed()
        onNodeWithText("Release notifications").performScrollTo().assertIsOff()
        onNodeWithText("Download update").performTouchInput { click() }
        onNodeWithText("Downloading · 50%").assertExists()
        onNodeWithText("Hide download").performClick()
        onNodeWithText("Hide download").assertDoesNotExist()
    }

    @Test fun keyboardRetriesWithoutOpeningTheInstaller() = runComposeUiTest {
        var retries = 0
        setContent {
            MaterialTheme {
                UpdateSheet(UpdateState.Error(Failure.ASSET), true, false, false, {}, {}, {},
                    { error("Unexpected installation") }, { retries++ })
            }
        }
        val retry = onNodeWithText("Try again")
        retry.performSemanticsAction(SemanticsActions.RequestFocus)
        retry.performKeyInput { pressKey(Key.Enter) }
        runOnIdle { assertEquals(1, retries) }
    }
}
