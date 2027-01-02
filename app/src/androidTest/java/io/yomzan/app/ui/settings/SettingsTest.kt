package io.yomzan.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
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
class SettingsTest {
    private fun ComposeUiTest.showSettings(reduced: Boolean = false, select: (SettingsAction) -> Unit = {}) {
        val plan = BillingPlan(LocalDate.of(2026, 1, 31), BillingInterval.EVERY_28_DAYS, 50)
        setContent {
            var settings by remember { mutableStateOf(UserSettings(billingPlan = plan)) }
            MaterialTheme {
                SettingsContent(settings, true, plan.startMillis, "1.0", false, select,
                    appearance = {
                        AppearancePicker(settings.themeMode, settings.accentColor, lightColorScheme(),
                            { settings = settings.copy(themeMode = it) },
                            { settings = settings.copy(accentColor = it) })
                    },
                    warning = {}, logo = {}, modifier = Modifier.width(320.dp), lockEnabled = false, reducedMotion = reduced)
            }
        }
    }

    @Test fun keyboardOpensUpdatesFromTheCompactSettingsRow() = runComposeUiTest {
        var action: SettingsAction? = null
        showSettings(reduced = true) { action = it }
        val row = onNodeWithText("Check for updates").performScrollTo()
        row.performSemanticsAction(SemanticsActions.RequestFocus)
        row.performKeyInput { pressKey(Key.Enter) }
        runOnIdle { assertEquals(SettingsAction.UPDATE, action) }
    }

    @Test fun opensIntelligenceWithKeyboard() = runComposeUiTest {
        var action: SettingsAction? = null
        showSettings(reduced = true) { action = it }
        val row = onNodeWithText("Yomzan Intelligence").performScrollTo()
        row.performSemanticsAction(SemanticsActions.RequestFocus)
        row.performKeyInput { pressKey(Key.Enter) }
        runOnIdle { assertEquals(SettingsAction.INTELLIGENCE, action) }
    }

    @Test fun opensAppLockFromSettings() = runComposeUiTest {
        var action: SettingsAction? = null
        showSettings { action = it }
        onNodeWithText("App Lock").performScrollTo().performTouchInput { click() }
        runOnIdle { assertEquals(SettingsAction.LOCK, action) }
    }

    @Test
    fun themeAndAccentKeepSelectionAcrossDynamicMode() = runComposeUiTest {
        showSettings()
        onNodeWithContentDescription("Light").performTouchInput { click() }.assertIsSelected()
        onNodeWithContentDescription("Amethyst Purple").performScrollTo().performTouchInput { click() }.assertIsSelected()
        onNodeWithContentDescription("Material You").performScrollTo().performTouchInput { click() }
        onNodeWithContentDescription("Amethyst Purple").assertDoesNotExist()
        onNodeWithContentDescription("AMOLED Black").performTouchInput { click() }.assertIsSelected()
        onNodeWithContentDescription("Amethyst Purple").assertIsSelected()
    }

    @Test
    fun keyboardOpensAndClosesPrivacyWithoutErasing() = runComposeUiTest {
        showSettings { error("Unexpected action $it") }
        val privacy = onNodeWithText("Storage and privacy").performScrollTo()
        privacy.performSemanticsAction(SemanticsActions.RequestFocus)
        privacy.performKeyInput { pressKey(Key.Enter) }
        onNodeWithText("Erase local history").assertExists()
        privacy.assertIsFocused().performKeyInput { pressKey(Key.Enter) }
        onNodeWithText("Erase local history").assertDoesNotExist()
    }

    @Test
    fun reducedMotionOpensImmediatelyAndLeavesHeaderAnchored() = runComposeUiTest {
        showSettings(reduced = true)
        val header = onNodeWithText("Storage and privacy").performScrollTo()
        val top = header.fetchSemanticsNode().boundsInRoot.top
        mainClock.autoAdvance = false
        header.performTouchInput { click() }
        mainClock.advanceTimeByFrame()
        onNodeWithText("Erase local history").assertExists()
        assertEquals(top, header.fetchSemanticsNode().boundsInRoot.top)
    }

    @Test
    fun eachRowDispatchesOnlyItsOwnAction() = runComposeUiTest {
        val actions = mutableListOf<SettingsAction>()
        showSettings { actions.add(it) }
        val rows = listOf("Usage access on", "Screen time", "Mobile data", "App goals and timers", "50 GB every 28 days",
            "Home screen widgets", "Tracking health", "Backup and restore", "Export usage history", "Check for updates", "Storage and privacy", "Privacy policy", "Erase local history")
        rows.forEach { onNodeWithText(it).performScrollTo().performTouchInput { click() } }
        assertEquals(listOf(SettingsAction.ACCESS, SettingsAction.SCREEN, SettingsAction.DAILY, SettingsAction.APPS, SettingsAction.PLAN,
            SettingsAction.WIDGETS, SettingsAction.HEALTH, SettingsAction.BACKUP, SettingsAction.EXPORT, SettingsAction.UPDATE,
            SettingsAction.PRIVACY, SettingsAction.ERASE), actions)
    }

    @Test
    fun invalidInputCannotSaveAndDoneSubmitsMinutes() = runComposeUiTest {
        val saved = mutableListOf<Int>()
        setContent {
            MaterialTheme { Column { GoalEditor(DailyGoal.SCREEN, 150, GoalSave.IDLE) { saved.add(it) } } }
        }
        val field = onNode(hasSetTextAction())
        listOf("", "0", "1441", "-2", "2.3").forEach {
            field.performTextReplacement(it)
            onNodeWithText("Save").assertIsNotEnabled()
        }
        field.performTextReplacement("1440")
        field.performImeAction()
        assertEquals(listOf(1440), saved)
    }

    @Test
    fun dataBudgetRetainsDraftForRetryAndBlocksDuplicateSaves() = runComposeUiTest {
        var state by mutableStateOf(GoalSave.IDLE)
        val saves = mutableListOf<Int>()
        setContent {
            MaterialTheme {
                Column {
                    GoalEditor(DailyGoal.DATA, 2048, state) {
                        saves.add(it)
                        state = GoalSave.SAVING
                    }
                }
            }
        }
        val field = onNode(hasSetTextAction())
        field.performTextReplacement("1000000")
        onNodeWithText("Save").assertIsNotEnabled()
        field.performTextReplacement("4096")
        onNodeWithText("Save").performClick()
        onNodeWithText("4096").assertIsNotEnabled()
        runOnIdle { state = GoalSave.FAILED }
        field.assertTextContains("4096")
        onNodeWithText("Save").performClick()
        assertEquals(listOf(4096, 4096), saves)
    }

    @Test
    fun turnOffGoalWithoutEnteringZeroAndRestoreDraft() = runComposeUiTest {
        val saved = mutableListOf<Int>()
        setContent { MaterialTheme { Column { GoalEditor(DailyGoal.SCREEN, 90, GoalSave.IDLE) { saved.add(it) } } } }
        val toggle = onNodeWithText("Set a daily goal")
        toggle.performTouchInput { click() }.assertIsOff()
        onNode(hasSetTextAction()).assertDoesNotExist()
        onNodeWithText("Save").performClick()
        toggle.performClick()
        onNode(hasSetTextAction()).assertTextContains("90")
        onNodeWithText("Save").performClick()
        assertEquals(listOf(0, 90), saved)
    }

    @Test
    fun newDataGoalStartsOffAndRequiresPositiveAmountWhenEnabled() = runComposeUiTest {
        val saved = mutableListOf<Int>()
        setContent { MaterialTheme { Column { GoalEditor(DailyGoal.DATA, 0, GoalSave.IDLE) { saved.add(it) } } } }
        val toggle = onNodeWithText("Set a daily goal").assertIsOff()
        toggle.performSemanticsAction(SemanticsActions.RequestFocus)
        toggle.performKeyInput { pressKey(Key.Enter) }
        onNodeWithText("Save").assertIsNotEnabled()
        onNode(hasSetTextAction()).performTextReplacement("700")
        onNodeWithText("Save").performClick()
        toggle.performClick()
        onNodeWithText("Save").performClick()
        assertEquals(listOf(700, 0), saved)
    }
}
