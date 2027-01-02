package io.yomzan.app.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.data.local.dao.ForecastRow
import io.yomzan.app.data.repository.*
import io.yomzan.app.domain.model.comparisonDates
import io.yomzan.app.domain.model.usageAnomalies
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class IntelligenceDashboardTest {
    private val target = DateTimeUtils.getEndOfDay()
    private val forecast = ForecastRow(target, "screen", target - 1, 7_200_000L, "AVERAGE", 12, 0, null, null)
    private val screen = MetricReport(forecast, 12, true, emptyList(),
        listOf(0L, null, 60_000L, 120_000L, null, 60_000L, 180_000L))
    private val data = MetricReport(null, 3, false, emptyList())
    private val report = IntelligenceReport(true, target, screen, data)
    private var action: LearningAction? = null
    private var visits = 0

    private fun ComposeUiTest.show(snapshot: IntelligenceReport = report, dark: Boolean = false) {
        setContent {
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                Box(Modifier.width(320.dp)) {
                    DashboardContent(LearningState(snapshot), null, {}, { visits++ },
                        { action = it }, {}, { Text("Simulation controls") }, { Text("Experiment controls") })
                }
            }
        }
    }

    @Test fun forecastKeyboardAndTouchReturnToOverview() = runComposeUiTest {
        show()
        onNodeWithText("2h").assertExists()
        onNodeWithContentDescription("Past seven days, oldest to newest · 0m, Missing, 1m, 2m, Missing, 1m, 3m")
            .assertExists()
        val mobile = onNodeWithContentDescription("Mobile data forecast").performScrollTo()
        mobile.performSemanticsAction(SemanticsActions.RequestFocus)
        mobile.performKeyInput { pressKey(Key.Enter) }
        onNodeWithText("Gathering history").assertExists()
        onNodeWithText("View billing cycle and download planner").performScrollTo().performClick()
        runOnIdle { assertEquals(1, visits) }
        onNodeWithContentDescription("Back").performClick()
        onNodeWithText("What If Simulator").performScrollTo().performTouchInput { click() }
        onNodeWithText("Simulation controls").assertIsDisplayed()
        onNodeWithContentDescription("Back").performClick()
        onNodeWithText("Personal Experiments").performScrollTo().performClick()
        onNodeWithText("Experiment controls").assertIsDisplayed()
    }

    @Test fun accuracyFiltersCalendarDaysAndShowsMissingReadings() = runComposeUiTest {
        val today = DateTimeUtils.toZonedDateTime(target).minusDays(1)
        fun result(offset: Long, actual: Long?): ForecastResult {
            val date = today.minusDays(offset).toInstant().toEpochMilli()
            return ForecastResult(forecast.copy(target = date, created = date - 1), actual)
        }
        val history = listOf(result(0, null), result(1, null), result(7, 0L), result(8, 7_200_000L))
        show(report.copy(screen = screen.copy(history = history)), dark = true)
        onNodeWithContentDescription("Screen time forecast").performClick()
        onNodeWithText("2 of 3 saved forecasts scored").performScrollTo().assertIsDisplayed()
        onNodeWithText("7 days").performScrollTo().performTouchInput { click() }
        onNodeWithText("1 of 2 saved forecasts scored").assertExists()
        onNodeWithText("Compare forecasts with actual usage").performScrollTo().performClick()
        onNodeWithText("Complete reading unavailable", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        onNodeWithText("02h 00m 00s too high", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    @Test fun unusualUsageExplainsTheEvidenceOnNarrowScreens() = runComposeUiTest {
        val date = DateTimeUtils.toZonedDateTime(target).toLocalDate().minusDays(2)
        val screenDays = comparisonDates(date).associateWith { 0L } + (date to 3_600_000L)
        show(report.copy(anomalies = usageAnomalies(date, screenDays, emptyMap(), emptyMap())))
        onNodeWithText("Unusual usage").performScrollTo().performTouchInput { click() }
        onNodeWithText("01h 00m 00s above the median").performScrollTo().assertIsDisplayed()
        onNodeWithText("Show matching days").performScrollTo().performClick()
        onAllNodesWithText(" · 00m 00s", substring = true).assertCountEquals(4)
    }

    @Test fun controlsRequireExplicitDeleteAndResetOnBack() = runComposeUiTest {
        show(dark = true)
        onNodeWithContentDescription("Learning controls").performClick()
        onNodeWithText("Delete learning data").performScrollTo().performClick()
        onNodeWithText("Turn off and delete").assertExists()
        onNodeWithContentDescription("Back").performClick()
        onNodeWithContentDescription("Learning controls").performClick()
        onNodeWithText("Turn off and delete").assertDoesNotExist()
        runOnIdle { assertEquals(null, action) }
        onNodeWithText("Pause learning").performScrollTo().performClick()
        runOnIdle { assertEquals(LearningAction.PAUSE, action) }
    }

    @Test fun firstVisitRequiresConsentBeforeShowingPersonalValues() = runComposeUiTest {
        show(report.copy(enabled = null))
        onNodeWithText("2h").assertDoesNotExist()
        onNodeWithText("Enable on-device learning").performScrollTo().performClick()
        runOnIdle { assertEquals(LearningAction.ENABLE, action) }
    }
}
