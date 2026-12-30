package io.yomzan.app.ui.timeline

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import io.yomzan.app.domain.model.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalTestApi::class)
class JourneyContentTest {
    private val day = TimelineSelection(LocalDate.of(2026, 12, 27)).window
    private val data = TimelineData(TimelinePeriod.DAY, day.start, day.end, 240000, 2, emptyList(),
        listOf(AppUsageInfo("a", "Reader", 120000), AppUsageInfo("b", "Music", 120000)),
        visits = listOf("a", "b", "a", "b").mapIndexed { index, pkg ->
            AppVisit(pkg, day.start + index * 60000L, day.start + (index + 1) * 60000L, 0)
        })

    @Test fun touchAndKeyboardOpenPatternsAndCorrectApp() = runComposeUiTest {
        var opened: String? = null
        val report = data.journey(null)
        setContent {
            MaterialTheme {
                Box(Modifier.size(320.dp, 550.dp)) {
                    JourneyContent(report, day.start, null, {}, { opened = it }, {})
                }
            }
        }
        onNodeWithText("3 app switches").assertExists()
        onNodeWithText("Patterns").performTouchInput { click() }.assertIsSelected()
        val pair = onNodeWithText("Reader → Music").performScrollTo()
        pair.performSemanticsAction(SemanticsActions.RequestFocus)
        pair.performKeyInput { pressKey(Key.Enter) }
        onNode(hasScrollToIndexAction()).performScrollToNode(hasText("00:03:00 · 1m"))
        onNodeWithText("00:03:00 · 1m").performScrollTo().assertIsDisplayed()
        onNodeWithText("Sessions").performClick()
        onNodeWithText("00:01:00").performScrollTo().performClick()
        assertEquals("b", opened)
    }

    @Test fun missingEventsDoNotLookLikeZeroSwitches() = runComposeUiTest {
        val empty = data.copy(visits = emptyList()).journey(null)
        setContent { MaterialTheme { JourneyContent(empty, day.start, null, {}, {}, {}) } }
        onNodeWithText("No sequence available").assertExists()
        onNodeWithText("Patterns").assertDoesNotExist()
        onNodeWithText("0 app switches").assertDoesNotExist()
    }

    @Test fun returnsLinkToTheExactVisitAndAppDetails() = runComposeUiTest {
        var opened: String? = null
        val report = data.journey(null)
        setContent {
            MaterialTheme {
                Box(Modifier.size(320.dp, 550.dp)) {
                    JourneyContent(report, day.start, null, {}, { opened = it }, {})
                }
            }
        }
        onNodeWithText("Returns").performTouchInput { click() }.assertIsSelected()
        onNodeWithText("5 min").assertIsSelected()
        onNodeWithText("2 returns · 50% of recorded activity").assertExists()
        val one = onNodeWithText("1 min")
        one.performSemanticsAction(SemanticsActions.RequestFocus)
        one.performKeyInput { pressKey(Key.Enter) }
        one.assertIsSelected()
        onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Reader"))
        onNodeWithText("Reader").performScrollTo().performClick()
        onNode(hasScrollToIndexAction()).performScrollToNode(hasText("00:02:00 · stayed 1m"))
        onNodeWithText("Away for 01m 00s").assertExists()
        onNodeWithText("00:02:00 · stayed 1m").performScrollTo().performTouchInput { click() }
        onNodeWithText("Sessions").assertIsSelected()
        onNode(hasText("Quick return") and hasText("00:02:00")).assertIsDisplayed()
        onNodeWithText("Returns").performClick()
        onNodeWithText("1 min").assertIsSelected()
        onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Reader details"))
        onNodeWithText("Reader details").performScrollTo().performClick()
        runOnIdle { assertEquals("a", opened) }
    }

    @Test fun changingTheIntervalRecalculatesReturnsAndClearsOldRows() = runComposeUiTest {
        val report = data.copy(visits = listOf(
            AppVisit("a", day.start, day.start + 60000L, 0),
            AppVisit("a", day.start + 480000L, day.start + 540000L, 1)
        )).journey(null)
        setContent { MaterialTheme { JourneyContent(report, day.start, null, {}, {}, {}) } }
        onNodeWithText("Returns").performClick()
        onNodeWithText("No quick returns found").assertExists()
        onNodeWithText("15 min").performClick()
        onNodeWithText("Some events are missing.", substring = true).assertExists()
        onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Reader"))
        onNodeWithText("Reader").performClick()
        onNodeWithText("1 min").performScrollTo().performClick()
        onNodeWithText("Reader details").assertDoesNotExist()
        onNodeWithText("No quick returns found").assertExists()
    }
}
