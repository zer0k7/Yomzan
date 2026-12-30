package io.yomzan.app.ui.report

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import io.yomzan.app.domain.model.*
import io.yomzan.app.ui.components.AppComparisonCard
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalTestApi::class)
class ReportTest {
    private val today = LocalDate.of(2026, 12, 27)
    private val selection = ReportSelection(today)
    private val reader = AppUsageInfo("reader", "Reader", 120_000, 1, category = AppCategory.EDUCATION)
    private val notes = AppUsageInfo("notes", "Notes", 60_000, 8, category = AppCategory.PRODUCTIVITY)
    private var exported: ReportSnapshot.ScreenTime? = null

    private var reviewOpened = false

    @Test fun opensWeeklyReviewFromAnalytics() = runComposeUiTest {
        show()
        onNodeWithText("Weekly Review").performScrollTo().performTouchInput { click() }
        runOnIdle { assertEquals(true, reviewOpened) }
    }

    private fun ComposeUiTest.show(stale: Boolean = false) {
        val history = ReportHistory(selection, mapOf(
            today.minusDays(1) to listOf(reader, notes),
            today.minusDays(8) to listOf(reader.copy(totalTimeForegroundMillis = 60_000))
        ))
        setContent {
            var filter by remember { mutableStateOf(ReportFilter()) }
            var metric by remember { mutableStateOf(ReportMetric.TIME) }
            var dates by remember { mutableStateOf(selection) }
            MaterialTheme {
                ReportContent(dates, filter, metric,
                    history.analyze(if (stale) ReportFilter() else filter, metric), null,
                    false, true, false, false, { dates = it }, { filter = it }, { metric = it },
                    {}, {}, { exported = it }, {}, {}, {}, {}, { reviewOpened = true })
            }
        }
    }

    @Test
    fun categoryTapControlsExportAndCanBeCleared() = runComposeUiTest {
        show()
        onAllNodesWithText("Education")[0].performScrollTo().performTouchInput { click() }
        onNodeWithContentDescription("Export").performClick()
        runOnIdle { assertEquals("reader", exported?.apps?.single()?.packageName) }
        onNodeWithText("Education · Clear").performClick()
        onNodeWithContentDescription("Export").performClick()
        runOnIdle { assertEquals(2, exported?.apps?.size) }
    }

    @Test
    fun keyboardChangesRankingAndExpandsComparison() = runComposeUiTest {
        show()
        val launches = onNodeWithText("Launches")
        launches.performSemanticsAction(SemanticsActions.RequestFocus)
        launches.performKeyInput { pressKey(Key.Enter) }
        launches.assertIsSelected()
        onNodeWithContentDescription("Export").performClick()
        runOnIdle { assertEquals("notes", exported?.apps?.first()?.packageName) }
        onNodeWithText("What changed").performScrollTo().performClick()
        onNodeWithText("0 to 8").assertExists()
    }

    @Test
    fun pendingSearchAndDateChangeCannotExportOldData() = runComposeUiTest {
        show(stale = true)
        onNodeWithContentDescription("Search apps").performClick()
        onNode(hasSetTextAction()).performTextInput("Reader")
        onNodeWithContentDescription("Export").assertIsNotEnabled()
        onNodeWithContentDescription("Close").performClick()
        onNodeWithContentDescription("Export").assertIsEnabled()
        onNodeWithText("30 days").performClick()
        onNodeWithContentDescription("Export").assertIsNotEnabled()
    }

    @Test
    fun compareCanPickThirteenthAppAndExcludesOtherSide() = runComposeUiTest {
        val apps = List(14) { AppUsageInfo("pkg$it", "App $it", 60_000, 1) }
        setContent { MaterialTheme { AppComparisonCard(apps) } }
        onNodeWithText("App 0").performClick()
        onNodeWithText("pkg1").assertDoesNotExist()
        onNode(hasScrollToIndexAction()).performScrollToNode(hasText("pkg12"))
        onNodeWithText("pkg12").performClick()
        onNodeWithText("App 12").assertExists()
        onNodeWithText("App 1").performClick()
        onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        onNodeWithText("pkg0").assertExists()
        onNode(hasScrollToIndexAction()).performScrollToNode(hasText("pkg13"))
        onNodeWithText("pkg12").assertDoesNotExist()
    }
}
