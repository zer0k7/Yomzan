package io.yomzan.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.*
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class RabbitHolePanelTest {
    @Test fun openWithTouchBrowseByKeyboardAndChangeThreshold() = runComposeUiTest {
        val start = DateTimeUtils.getStartOfDay()
        val visits = (1..3).flatMap { block ->
            val time = start + block * 3_600_000L
            listOf(AppVisit("a", time, time + 60_000, block),
                AppVisit("b", time + 60_000, time + 1_200_000, block))
        }
        val day = SessionDay(start, DateTimeUtils.getEndOfDay(start), visits,
            mapOf("a" to "Reader", "b" to "Music"))
        val report = rabbitHoles(listOf(day))
        setContent {
            MaterialTheme {
                Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                    RabbitHoleResults(report)
                }
            }
        }
        onNodeWithText("20 min").assertIsSelected()
        onNodeWithText("Reader").performScrollTo().performTouchInput { click() }
        onNodeWithText("Music").performScrollTo().assertIsDisplayed()
        val older = onNodeWithText("Older session").performScrollTo()
        older.performSemanticsAction(SemanticsActions.RequestFocus)
        older.performKeyInput { pressKey(Key.Enter) }
        onNodeWithText("2 of 3 ·", substring = true).assertExists()
        onNodeWithText("30 min").performScrollTo().performClick()
        onNodeWithText("Music").assertDoesNotExist()
        onNodeWithText("No repeated pattern", substring = true).assertExists()
    }
}
