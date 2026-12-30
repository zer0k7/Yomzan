package io.yomzan.app.ui.report

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import io.yomzan.app.domain.model.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalTestApi::class)
class WeeklyContentTest {
    private val today = LocalDate.of(2027, 1, 11)
    private val week = ReviewWeek(today)

    @Test fun moveBetweenWeeksAndOpenTheExactDay() = runComposeUiTest {
        var exported: ReportSnapshot.History? = null
        var opened: LocalDate? = null
        setContent {
            var current by remember { mutableStateOf(week) }
            val records = mapOf(current.dates.first() to ReviewDay(60000, 0, 0, "Music", 3))
            MaterialTheme {
                WeeklyContent(ReviewState(current, WeeklyReview(current, records, UserSettings())), today,
                    { current = it }, {}, {}, { exported = it }, { opened = it })
            }
        }
        onNodeWithContentDescription("Next period").assertIsNotEnabled()
        onNodeWithContentDescription("Previous period").performTouchInput { click() }
        onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Export week"))
        onNodeWithText("Export week").performScrollTo().performClick()
        runOnIdle { assertEquals(week.previous().window, exported?.window) }
        onNodeWithContentDescription("Next period").performClick()
        onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Mon, 4 Jan · 1m", substring = true))
        val row = onNodeWithText("Mon, 4 Jan · 1m", substring = true).performScrollTo()
        row.performSemanticsAction(SemanticsActions.RequestFocus)
        row.performKeyInput { pressKey(Key.Enter) }
        onNodeWithText("Most used · Music").assertExists()
        onNodeWithText("Open daily analytics").performScrollTo().performClick()
        runOnIdle { assertEquals(week.dates.first(), opened) }
    }

    @Test fun emptyWeekDoesNotOfferAnEmptyExport() = runComposeUiTest {
        val empty = WeeklyReview(week, emptyMap(), UserSettings())
        setContent { MaterialTheme { WeeklyContent(ReviewState(week, empty), today, {}, {}, {}, {}, {}) } }
        onNodeWithText("No saved readings for this week").assertExists()
        onNodeWithText("Export week").assertDoesNotExist()
    }
}
