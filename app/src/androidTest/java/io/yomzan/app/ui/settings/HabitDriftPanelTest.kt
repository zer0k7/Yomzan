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
import io.yomzan.app.domain.model.DriftMetric
import io.yomzan.app.domain.model.habitDrift
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalTestApi::class)
class HabitDriftPanelTest {
    @Test fun weeklyEvidenceAndNightCoverageAreIndependent() = runComposeUiTest {
        val first = LocalDate.of(2026, 1, 1)
        val today = first.plusWeeks(4)
        val data = (0 until 28).associate { first.plusDays(it.toLong()) to (1 + it / 7) * 600_000L }
        val reports = listOf(habitDrift(DriftMetric.SCREEN, today, data),
            habitDrift(DriftMetric.NIGHT, today, emptyMap()))
        setContent {
            MaterialTheme {
                Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                    HabitDriftPanel(reports, mobile = false)
                }
            }
        }
        onNodeWithText("Up 30m", substring = true).assertExists()
        val week = onNodeWithText("01 Jan – 07 Jan", substring = true).performScrollTo()
        week.performTouchInput { click() }
        onNodeWithText("01 Jan 2026 · 10m 00s").performScrollTo().assertIsDisplayed()
        week.performScrollTo().performSemanticsAction(SemanticsActions.RequestFocus)
        week.performKeyInput { pressKey(Key.Enter) }
        onNodeWithText("01 Jan 2026 · 10m 00s").assertDoesNotExist()
        onNodeWithText("11 PM to 1 AM").performScrollTo().performClick()
        onNodeWithText("0 of 28 readings", substring = true).assertExists()
        onNodeWithText("Up 30m", substring = true).assertDoesNotExist()
    }
}
