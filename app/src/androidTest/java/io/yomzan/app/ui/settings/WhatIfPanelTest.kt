package io.yomzan.app.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import io.yomzan.app.domain.model.SimulationApp
import io.yomzan.app.domain.model.SimulationDay
import io.yomzan.app.domain.model.SimulationHistory
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class WhatIfPanelTest {
    @Test fun touchAndKeyboardRecalculateAndSearchOnCompactWidth() = runComposeUiTest {
        val dates = (1L..7L).map { it * 86_400_000L }
        val reader = SimulationApp("a", "Reader", dates.map { SimulationDay(it, 3_600_000, null) })
        val music = SimulationApp("b", "Music", dates.map { SimulationDay(it, 600_000, 0) })
        val history = SimulationHistory(dates, listOf(reader, music))
        setContent {
            MaterialTheme {
                Box(Modifier.width(320.dp)) { WhatIfPanel(SimulationState(history)) }
            }
        }
        onNodeWithText("7 days").performScrollTo().performTouchInput { click() }
        onNodeWithText("3h 30m").assertExists()
        val half = onNodeWithText("50%").performScrollTo()
        half.performSemanticsAction(SemanticsActions.RequestFocus)
        half.performKeyInput { pressKey(Key.Enter) }
        onNodeWithText("1h 45m").assertExists()
        onNodeWithContentDescription("One minute less").performScrollTo().performClick()
        onNodeWithText("Reduce by up to 29 min per day").assertExists()
        onNodeWithText("Change app").performScrollTo().performClick()
        onNode(hasSetTextAction()).performScrollTo().performTextInput("Mus")
        onNodeWithText("Music").performScrollTo().performClick()
        onNodeWithText("Reduce by up to 10 min per day").assertExists()
        onNodeWithText("35m").assertExists()
        onNodeWithText("Review daily calculations").performScrollTo().performClick()
        onNodeWithText("Each day saves", substring = true).assertExists()
    }
}
