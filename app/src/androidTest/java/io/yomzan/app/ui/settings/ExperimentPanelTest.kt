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
import io.yomzan.app.domain.model.*
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalTestApi::class)
class ExperimentPanelTest {
    @Test fun validatesTargetAndSubmitsSelectedAppByKeyboard() = runComposeUiTest {
        var goal: ExperimentGoal? = null
        val sample = SimulationDay(1, 120_000, null)
        val reader = SimulationApp("reader", "Reader", listOf(sample))
        val simulation = SimulationState(SimulationHistory(listOf(1L), listOf(reader)))
        setContent {
            MaterialTheme {
                Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                    ExperimentEditor(LocalDate.of(2028, 2, 27), simulation) { goal = it }
                }
            }
        }
        onNodeWithText("One app").performScrollTo().performTouchInput { click() }
        onNodeWithText("Reader").performScrollTo().performClick()
        val field = onNode(hasSetTextAction()).performScrollTo()
        field.performTextInput("1441")
        val start = onNodeWithText("Start tomorrow").assertIsNotEnabled()
        field.performTextReplacement("0")
        start.performScrollTo().assertIsEnabled().performSemanticsAction(SemanticsActions.RequestFocus)
        start.performKeyInput { pressKey(Key.Enter) }
        runOnIdle { assertEquals(ExperimentGoal(ExperimentMetric.APP, 0, "reader", "Reader"), goal) }
    }
}
