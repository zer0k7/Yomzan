package io.yomzan.app.ui.components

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
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class AppDetailTest {
    private val app = AppDetailInfo("io.yomzan.app", "Yomzan", AppCategory.UTILITIES, false, false,
        true, 35, 180_000L, 3, 60_000L, 0.4f, listOf(HourlyUsageSlot(9, 180_000L)),
        listOf(0L to 60_000L, 86_400_000L to 180_000L), 1)

    private fun ComposeUiTest.show(
        selected: AppDetailInfo = app, close: () -> Unit = {}, save: (AppEdits) -> Unit
    ) {
        setContent {
            MaterialTheme {
                Box(Modifier.size(320.dp, 520.dp)) {
                    AppDetailContent(selected, "Jan 2", true, false, false, close, save)
                }
            }
        }
    }

    @Test fun editPreferencesAndRemoveGoal() = runComposeUiTest {
        var changes: AppEdits? = null
        show { changes = it }
        onNodeWithText("7 days").performScrollTo().performTouchInput { click() }.assertIsSelected()
        onNodeWithText("Daily app goal").performScrollTo().performClick().assertIsOff()
        onNode(hasSetTextAction()).assertDoesNotExist()
        onNodeWithText("Category").performScrollTo().performClick()
        onNodeWithText("Education").performScrollTo().performClick()
        onNodeWithText("Mark as distracting").performScrollTo().performTouchInput { click() }.assertIsOn()
        val wifi = onNodeWithText("Prefer Wi-Fi").performScrollTo().assertIsOn()
        wifi.performSemanticsAction(SemanticsActions.RequestFocus)
        wifi.performKeyInput { pressKey(Key.Enter) }.assertIsOff()
        onNodeWithText("Save changes").assertIsDisplayed().performClick()
        assertEquals(CustomAppOverride(app.packageName, AppCategory.EDUCATION, true, false, null), changes?.after)
    }

    @Test fun invalidGoalsCannotSaveAndCancelDiscardsChanges() = runComposeUiTest {
        var closed = false
        show(close = { closed = true }) { error("Unexpected save") }
        val field = onNode(hasSetTextAction()).performScrollTo()
        listOf("", "0", "1441").forEach {
            field.performTextReplacement(it)
            onNodeWithText("Save changes").assertIsNotEnabled()
        }
        onNodeWithText("30m").performScrollTo().performClick()
        onNodeWithText("Save changes").assertIsEnabled()
        onNodeWithText("Cancel").performClick()
        assertTrue(closed)
    }

    @Test fun removedAppsDoNotOfferControls() = runComposeUiTest {
        show(app.copy(isRemoved = true, category = AppCategory.REMOVED)) { error("Unexpected edit") }
        onNodeWithText("Removed Apps").assertExists()
        onNodeWithText("Daily app goal").assertDoesNotExist()
        onNodeWithText("Prefer Wi-Fi").assertDoesNotExist()
        onNodeWithText("Open app settings").assertDoesNotExist()
        onNodeWithText("Done").performClick()
    }

    @Test fun failedSaveRetainsDraftAndPreventsDuplicateSubmissions() = runComposeUiTest {
        var saving by mutableStateOf(false)
        var failed by mutableStateOf(false)
        var saves = 0
        setContent {
            MaterialTheme {
                AppDetailContent(app, null, false, saving, failed, {}) {
                    saves++
                    saving = true
                }
            }
        }
        onNodeWithText("Mark as distracting").performScrollTo().performClick()
        onNodeWithText("Save changes").performClick()
        onNodeWithText("Saving…").assertIsNotEnabled()
        runOnIdle { saving = false; failed = true }
        onNodeWithText("Mark as distracting").assertIsOn()
        onNodeWithText("Save changes").performClick()
        assertEquals(2, saves)
    }

    @Test fun dataPreferenceUsesSelectedAppAndSkipsHotspotControls() = runComposeUiTest {
        val usage = DataUsageInfo("music", "Music", wifiRxBytes = 80, mobileTxBytes = 20)
        val report = ReportSnapshot.Network(ReportWindow.dates(0), DailyDataUsageSummary(0,
            totalWifiRxBytes = 80, totalMobileTxBytes = 20, appUsageList = listOf(usage)), DataFilter())
        var selected by mutableStateOf(usage)
        setContent {
            MaterialTheme {
                DataAppContent(selected, report, false, false, { selected = selected.copy(isWifiPreferred = it) }, {})
            }
        }
        onNodeWithText("Prefer Wi-Fi").performScrollTo().performClick().assertIsOn()
        runOnIdle { selected = usage.copy(isHotspot = true) }
        onNodeWithText("Prefer Wi-Fi").assertDoesNotExist()
        onNodeWithText("Open app settings").assertDoesNotExist()
    }
}
