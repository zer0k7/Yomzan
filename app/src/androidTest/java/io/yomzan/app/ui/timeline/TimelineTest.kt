package io.yomzan.app.ui.timeline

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
import java.time.LocalDate

@OptIn(ExperimentalTestApi::class)
class TimelineTest {
    private val today = LocalDate.of(2026, 12, 27)
    private val initial = TimelineSelection(today)
    private val app = AppUsageInfo("reader", "Reader", 60_000)
    private val other = AppUsageInfo("old", "Old app", 60_000, isRemoved = true)
    private val slots = List(24) {
        if (it == 8) HourlyUsageSlot(it, 60_000, appBreakdown = listOf(app)) else HourlyUsageSlot(it, 0)
    }
    private val day = TimelineData(initial.period, initial.window.start, initial.window.end, 120_000,
        2, emptyList(), listOf(app, other), slots)
    private var report: ReportSnapshot.ScreenTime? = null
    private var opened: String? = null
    private var journeyOpened = false

    private fun ComposeUiTest.show(granted: Boolean = true, grant: () -> Unit = {}) {
        setContent {
            var state by remember { mutableStateOf(initial) }
            MaterialTheme {
                TimelineContent(state, day, 120, false, granted, false, false, false,
                    { state = it }, {}, grant, {}, { report = it }, { opened = it }, { journeyOpened = true }) {
                    Box(Modifier.size(40.dp))
                }
            }
        }
    }

    @Test fun journeyEntryFollowsDayAndAccess() = runComposeUiTest {
        show()
        onNodeWithText("App Journey").performScrollTo().performTouchInput { click() }
        assertEquals(true, journeyOpened)
        onNodeWithText("Week").performClick()
        onNodeWithText("App Journey").assertDoesNotExist()
    }

    @Test
    fun touchSelectsHourAndExportsOnlyVisibleApps() = runComposeUiTest {
        show()
        onNodeWithContentDescription("View 08:00–08:59 IST, 1m").performScrollTo().performTouchInput { click() }
        onNodeWithContentDescription("Export").performClick()
        runOnIdle {
            assertEquals(8, report?.hour)
            assertEquals(listOf(app), report?.apps)
        }
        onNodeWithText("All day").performScrollTo().performClick()
        onNodeWithText("Old app").performScrollTo().performClick()
        runOnIdle { assertEquals(other.packageName, opened) }
    }

    @Test
    fun keyboardSwitchRejectsStaleExportWhileWaitingForRoom() = runComposeUiTest {
        show()
        val week = onNodeWithText("Week")
        week.performSemanticsAction(SemanticsActions.RequestFocus)
        week.performKeyInput { pressKey(Key.Enter) }
        week.assertIsSelected()
        onNodeWithContentDescription("Export").assertIsNotEnabled()
        onNodeWithText("Reader").assertDoesNotExist()
    }

    @Test
    fun dateArrowsReturnToCurrentDayWithoutFutureNavigation() = runComposeUiTest {
        show()
        onNodeWithContentDescription("Next period").assertIsNotEnabled()
        onNodeWithContentDescription("Previous period").performClick()
        onNodeWithContentDescription("Export").assertIsNotEnabled()
        onNodeWithContentDescription("Next period").performClick().assertIsNotEnabled()
        onNodeWithContentDescription("Export").assertIsEnabled()
    }

    @Test
    fun revokedAccessLeavesSavedHistoryReadable() = runComposeUiTest {
        var requests = 0
        show(granted = false) { requests++ }
        onNodeWithText("App Journey").assertDoesNotExist()
        onNodeWithContentDescription("Refresh usage").assertIsNotEnabled()
        onNodeWithText("Grant Access").performClick()
        onNodeWithText("Reader").performScrollTo().performClick()
        runOnIdle {
            assertEquals(1, requests)
            assertEquals(app.packageName, opened)
        }
    }

    @Test
    fun chartDrillsFromMonthToRecordedDay() = runComposeUiTest {
        val month = initial.select(today, TimelinePeriod.MONTH)
        val summary = DailyUsageSummary(initial.reference, 60_000, "reader", "Reader", 1)
        val data = TimelineData(month.period, month.window.start, month.window.end, 60_000,
            1, listOf(summary), listOf(app))
        setContent {
            var state by remember { mutableStateOf(month) }
            MaterialTheme {
                TimelineContent(state, if (state == month) data else day, 120, false,
                    true, false, false, false, { state = it }, {}, {}, {}, { report = it }, {}, {}, {})
            }
        }
        onNodeWithText("Peak · 27 Dec").performScrollTo().performTouchInput { click() }
        onNodeWithText("Day").assertIsSelected()
        onNodeWithContentDescription("Export").performClick()
        runOnIdle { assertEquals(initial.window, report?.window) }
    }
}
