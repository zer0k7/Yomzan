package io.yomzan.app.ui.datausage

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.*
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class SpikeContentTest {
    private val day = DateTimeUtils.getStartOfDay()
    private val mb = BillingPlan.BYTES_PER_MB
    private val dates = comparisonDays(day)
    private val report = spikeReport(day, day + 1,
        mapOf("Music" to MobileTransfer(60 * mb, 4 * mb), "New" to MobileTransfer(100 * mb, 0)),
        dates.takeLast(3).associateWith { mapOf("Music" to MobileTransfer(15 * mb, mb)) }) { it }

    @Test fun touchAndKeyboardInspectAndExportOneReading() = runComposeUiTest {
        var exported: ReportSnapshot.Network? = null
        setContent {
            MaterialTheme { SpikeContent(SpikeState(day, report), {}, {}, { exported = it }) {} }
        }
        onNodeWithText("Show all apps").performScrollTo().performClick()
        onNode(hasScrollToIndexAction()).performScrollToNode(hasText("New"))
        onNodeWithText("New").assertExists()
        onNodeWithText("Show flagged apps").performScrollTo().performClick()
        onNodeWithText("New").assertDoesNotExist()
        onNodeWithText("Music").performScrollTo().performTouchInput { click() }
        val date = dates.last()
        val bar = onNodeWithContentDescription(DateTimeUtils.formatDate(date), substring = true).performScrollTo()
        bar.performSemanticsAction(SemanticsActions.RequestFocus)
        bar.performKeyInput { pressKey(Key.Enter) }
        bar.assertIsSelected()
        onNodeWithText("Export app usage").performScrollTo().performTouchInput { click() }
        runOnIdle {
            assertEquals(ReportWindow.dates(date), exported?.window)
            assertEquals(16 * mb, exported?.summary?.grandTotalBytes)
            assertEquals("Music", exported?.summary?.appUsageList?.single()?.packageName)
        }
    }

    @Test fun normalUsageStillOpensAndGapsCannotBeSelected() = runComposeUiTest {
        val today = mapOf("Music" to MobileTransfer(mb, mb))
        val normal = spikeReport(day, day + 1, today, dates.takeLast(3).associateWith { today }) { it }
        setContent { MaterialTheme { SpikeContent(SpikeState(day, normal), {}, {}, {}) {} } }
        onNodeWithText("No mobile spikes detected").assertExists()
        onNodeWithText("Music").performScrollTo().performClick()
        onNodeWithContentDescription(DateTimeUtils.formatDate(dates.first()), substring = true).assertHasNoClickAction()
        onNodeWithContentDescription(DateTimeUtils.formatDate(day), substring = true).assertIsSelected()
        val bar = onNodeWithContentDescription(DateTimeUtils.formatDate(dates.last()), substring = true)
        bar.performScrollTo().performTouchInput { click() }
        bar.assertIsSelected()
    }

    @Test fun failureOffersInAppRetryWithoutShowingAnAllClear() = runComposeUiTest {
        var retried = false
        setContent { MaterialTheme { SpikeContent(SpikeState(day, failed = true), {}, { retried = true }, {}) {} } }
        onNodeWithText("No mobile spikes detected").assertDoesNotExist()
        onNodeWithText("Try again").performScrollTo().performClick()
        runOnIdle { assertEquals(true, retried) }
    }

    @Test fun shortHistoryExplainsThresholdsAndCanCollapse() = runComposeUiTest {
        val short = spikeReport(day, day + 1, mapOf("App" to MobileTransfer(1, 0)), emptyMap()) { it }
        setContent { MaterialTheme { SpikeContent(SpikeState(day, short), {}, {}, {}) {} } }
        onNodeWithText("More history needed").assertExists()
        onNodeWithText("at least 25 MB", substring = true).assertExists()
        onNodeWithText("How it works").performScrollTo().performClick()
        onNodeWithText("at least 25 MB", substring = true).assertDoesNotExist()
    }
}
