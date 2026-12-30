package io.yomzan.app.ui.datausage

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import io.yomzan.app.domain.model.*
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class SilentDrainContentTest {
    private val window = drainWindow(1_800_000_000_000)
    private val scan = DrainScan(window)

    @Test fun expandReviewAndCollapseUseTheSelectedPackage() = runComposeUiTest {
        var opened: String? = null
        scan.record(window.start, setOf("maps"), mapOf("player" to MobileTransfer(500, 200)))
        val ready = DrainState.Ready(scan.report { "Player" })
        setContent {
            MaterialTheme {
                Box(Modifier.size(320.dp, 500.dp)) {
                    DrainContent(ready, {}, {}, { opened = it; false }, {})
                }
            }
        }
        onNodeWithText("1 of 7 days checked").assertExists()
        onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Player"))
        onNodeWithText("Player").performScrollTo().performTouchInput { click() }
        onNodeWithText("500 B").performScrollTo().assertIsDisplayed()
        onNodeWithText("200 B").performScrollTo().assertIsDisplayed()
        val action = onNodeWithText("Review background data").performScrollTo()
        action.performSemanticsAction(SemanticsActions.RequestFocus)
        action.performKeyInput { pressKey(Key.Enter) }
        assertEquals("player", opened)
        onNodeWithText("App settings are unavailable", substring = true).performScrollTo().assertIsDisplayed()
        onNodeWithText("Player").performScrollTo().performClick()
        onNodeWithText("Review background data").assertDoesNotExist()
    }

    @Test fun selectingADayChangesTheRankingAndResetRestoresTheWeek() = runComposeUiTest {
        scan.record(window.start, setOf("used"), mapOf("Player" to MobileTransfer(100, 0)))
        val next = io.yomzan.app.core.util.DateTimeUtils.getEndOfDay(window.start)
        scan.record(next, setOf("used"), mapOf("Maps" to MobileTransfer(500, 0)))
        val ready = DrainState.Ready(scan.report { it })
        setContent { MaterialTheme { DrainContent(ready, {}, {}, { true }, {}) } }
        onNodeWithText("600 B").assertExists()
        onNodeWithContentDescription("100 B", substring = true).performTouchInput { click() }
        onNodeWithContentDescription("100 B", substring = true).assertIsSelected()
        onNodeWithText("Maps").assertDoesNotExist()
        onNodeWithText("All days").performClick()
        onNodeWithText("600 B").assertExists()
        onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Maps"))
        onNodeWithText("Maps").assertExists()
    }

    @Test fun missingAndCheckedDaysShowDifferentStates() = runComposeUiTest {
        var state by mutableStateOf<DrainState>(DrainState.Ready(scan.report { it }))
        var dismissed = false
        setContent {
            MaterialTheme {
                DrainContent(state, { state = DrainState.Failed }, { dismissed = true }, { true }, {})
            }
        }
        onNodeWithText("Waiting for matching records").performScrollTo().assertIsDisplayed()
        onNodeWithText("0 B").assertDoesNotExist()
        runOnIdle {
            scan.record(window.start, setOf("maps"), emptyMap())
            state = DrainState.Ready(scan.report { it })
        }
        onNodeWithText("No matches on checked days").performScrollTo().assertIsDisplayed()
        onNodeWithContentDescription("Refresh usage").performClick()
        onNodeWithText("Try again").assertExists()
        onNodeWithContentDescription("Close").performClick()
        assertEquals(true, dismissed)
    }
}
