package io.yomzan.app.ui.datausage

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import io.yomzan.app.domain.model.*
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalTestApi::class)
class DataContentTest {
    private val plan = BillingPlan(LocalDate.of(2026, 5, 1), BillingInterval.EVERY_28_DAYS, 10)
    private val mb = BillingPlan.BYTES_PER_MB
    private val app = DataUsageInfo("music", "Music", wifiRxBytes = 512 * mb, mobileRxBytes = 1024 * mb,
        isWifiPreferred = true)
    private val summary = DailyDataUsageSummary(plan.startMillis, totalWifiRxBytes = 512 * mb,
        totalMobileRxBytes = 1024 * mb, appUsageList = listOf(app),
        hourlyDataPoints = List(24) { HourlyDataPoint(it, mobileBytes = if (it == 9) 2 * mb else 0) })
    private var export: ReportSnapshot.Network? = null
    private var opened: String? = null
    private var spikesOpened = false
    private var drainOpened = false

    private fun ComposeUiTest.show(withForecast: Boolean = false) {
        val history = (1L..28L).associate { plan.start.minusDays(it) to 1024 * mb }
        val full = if (withForecast) summary.copy(multiDayDataPoints = listOf(
            DailyDataPoint(plan.startMillis, "01 May", mobileBytes = 1024 * mb))) else summary
        setContent {
            var state by remember { mutableStateOf(NetworkSelection(today = plan.startMillis)) }
            val hour = state.filter.selectedHour
            val scoped = if (hour == null) summary else DailyDataUsageSummary(plan.startMillis,
                totalMobileRxBytes = 2 * mb, appUsageList = listOf(DataUsageInfo("music", "Music", mobileRxBytes = 2 * mb)))
            val reading = NetworkReading(state.window(plan), state.period, full, hour, scoped, plan.startMillis)
            MaterialTheme {
                DataContent(state, UserSettings(billingPlan = plan), reading, reading.snapshot(state, plan),
                    true, false, false, { state = it }, {}, {}, {}, {}, { export = it }, { opened = it }, {}, onDrain = { drainOpened = true },
                    spikes = SpikeState(plan.startMillis), onSpikes = { spikesOpened = true },
                    forecast = if (withForecast) cycleForecast(plan, reading, history) else null)
            }
        }
    }

    @Test fun personalForecastSurvivesWifiFilterAndPreviewsDownloads() = runComposeUiTest {
        show(withForecast = true)
        onNodeWithText("Mobile forecast").assertDoesNotExist()
        onNodeWithText("Cycle").performClick()
        onNodeWithText("Wi-Fi").performScrollTo().performClick()
        val original = onNodeWithText("You may reach your allowance on 09 May 2026")
        original.performScrollTo().assertIsDisplayed()
        val why = onNodeWithText("How was this estimated?").performScrollTo()
        why.performSemanticsAction(SemanticsActions.RequestFocus)
        why.performKeyInput { pressKey(Key.Enter) }
        onNodeWithText("Show daily estimates").performScrollTo().performTouchInput { click() }
        onNodeWithText("28 May 2026 · +1.00 GB · 29.00 GB").performScrollTo().assertIsDisplayed()
        onNodeWithText("Hide daily estimates").performScrollTo().performClick()
        onNodeWithText("Will a download fit?").performScrollTo().performClick()
        onNode(hasSetTextAction()).performScrollTo().performTextInput("2")
        onNodeWithText("With this download, you may reach your allowance on 07 May 2026.")
            .performScrollTo().assertIsDisplayed()
        original.assertExists()
    }

    @Test fun spikesOpenForWholeMobileDaysOnly() = runComposeUiTest {
        show()
        onNodeWithText("Data Spikes").performScrollTo().performTouchInput { click() }
        runOnIdle { assertEquals(true, spikesOpened) }
        onNodeWithContentDescription("09:00–09:59 IST · 2.0 MB").performScrollTo().performClick()
        onNodeWithText("Data Spikes").assertDoesNotExist()
    }

    @Test fun weeklyDrainOpensIndependentlyOfTheCurrentDay() = runComposeUiTest {
        show()
        onNodeWithText("Silent Data Drain").performScrollTo().performTouchInput { click() }
        assertEquals(true, drainOpened)
        assertEquals(null, opened)
        assertEquals(null, export)
    }

    @Test
    fun hourlyTapUsesOnlyThatHourAndCanReturnToFullDay() = runComposeUiTest {
        show()
        onNodeWithContentDescription("09:00–09:59 IST · 2.0 MB").performScrollTo().performTouchInput { click() }
        onNodeWithContentDescription("Export").performClick()
        runOnIdle {
            assertEquals(9, export?.filter?.selectedHour)
            assertEquals(2 * mb, export?.summary?.grandTotalBytes)
        }
        onNodeWithText("All day").performScrollTo().performClick()
        onNodeWithContentDescription("Export").performClick()
        runOnIdle { assertEquals(1536 * mb, export?.summary?.grandTotalBytes) }
    }

    @Test
    fun keyboardWifiFilterKeepsCycleUsageAndExportsOnlyWifi() = runComposeUiTest {
        show()
        onNodeWithText("Cycle").performClick()
        val wifi = onNodeWithText("Wi-Fi").performScrollTo()
        wifi.performSemanticsAction(SemanticsActions.RequestFocus)
        wifi.performKeyInput { pressKey(Key.Enter) }
        wifi.assertIsSelected()
        onNodeWithContentDescription("Export").performClick()
        runOnIdle {
            assertEquals(512 * mb, export?.summary?.grandTotalBytes)
            assertEquals(1024 * mb, export?.periodMobileBytes)
        }
    }

    @Test
    fun estimateChangesWithoutSpendingRecordedUsage() = runComposeUiTest {
        show()
        onNodeWithText("Cycle").performClick()
        onNodeWithText("Will a download fit?").performScrollTo().performClick()
        onNode(hasSetTextAction()).performScrollTo().performTextInput("10")
        onNodeWithText("You’d need 1.00 GB more mobile data.").assertExists()
        onNodeWithText("MB").performScrollTo().performClick()
        onNodeWithText("left after download", substring = true).assertExists()
        onNodeWithContentDescription("Export").performClick()
        runOnIdle { assertEquals(1024 * mb, export?.periodMobileBytes) }
    }

    @Test
    fun wifiWatchOpensOnlyTheFlaggedApp() = runComposeUiTest {
        show()
        onNodeWithText("Wi-Fi preferred").performScrollTo().performClick()
        onAllNodesWithText("Music")[0].performScrollTo().performClick()
        runOnIdle { assertEquals("music", opened) }
    }
}
