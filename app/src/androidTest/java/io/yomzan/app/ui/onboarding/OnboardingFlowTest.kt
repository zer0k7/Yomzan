package io.yomzan.app.ui.onboarding

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class OnboardingFlowTest {
    private val noMotion = object : MotionDurationScale {
        override val scaleFactor = 0f
    }

    private fun ComposeUiTest.showSetup(width: Int = 360, scale: MotionDurationScale? = null) {
        setContent {
            var step by remember { mutableStateOf(OnboardingStep.WELCOME) }
            var saving by remember { mutableStateOf(false) }
            MaterialTheme {
                OnboardingFlow(
                    step = step,
                    stepDescription = "Step ${step.ordinal + 1}",
                    backLabel = "Previous",
                    actionLabel = listOf("Start", "Continue", "Finish")[step.ordinal],
                    saving = saving,
                    onBack = { step = OnboardingStep.entries[step.ordinal - 1] },
                    onAction = {
                        if (step == OnboardingStep.APPEARANCE) saving = true
                        else step = OnboardingStep.entries[step.ordinal + 1]
                    },
                    modifier = Modifier.width(width.dp),
                    motionScale = scale
                ) { page, progress ->
                    if (page == OnboardingStep.WELCOME) {
                        WelcomeStep(progress, "Welcome", "Long description ".repeat(8)) {
                            Box(Modifier.fillMaxSize().testTag("mark"))
                        }
                    } else {
                        Text(page.name)
                    }
                }
            }
        }
    }

    @Test
    fun touchKeepsActionInPlaceAndSupportsBack() = runComposeUiTest {
        showSetup(320)
        val start = onNodeWithText("Start")
        val bottom = start.fetchSemanticsNode().boundsInRoot.bottom
        start.performTouchInput { click() }
        onNodeWithText("USAGE_ACCESS").assertIsDisplayed()
        assertEquals(bottom, onNodeWithText("Continue").fetchSemanticsNode().boundsInRoot.bottom)
        onNodeWithContentDescription("Previous").performTouchInput { click() }
        onNodeWithTag("mark").assertIsDisplayed()
    }

    @Test
    fun keyboardCanAdvanceAndReverse() = runComposeUiTest {
        showSetup(840)
        onNodeWithText("Start").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
        onNodeWithText("Start").performKeyInput { pressKey(Key.Enter) }
        onNodeWithText("Continue").assertIsFocused().performKeyInput { pressKey(Key.Escape) }
        onNodeWithText("Start").assertIsFocused()
    }

    @Test
    fun reducedMotionReplacesPageWithoutTravel() = runComposeUiTest {
        mainClock.autoAdvance = false
        showSetup(scale = noMotion)
        mainClock.advanceTimeByFrame()
        val firstPosition = onNodeWithTag("mark").fetchSemanticsNode().boundsInRoot
        mainClock.advanceTimeBy(160)
        assertEquals(firstPosition, onNodeWithTag("mark").fetchSemanticsNode().boundsInRoot)
        onNodeWithText("Start").performTouchInput { click() }
        mainClock.advanceTimeByFrame()
        onNodeWithTag("mark").assertDoesNotExist()
        onNodeWithText("USAGE_ACCESS").assertIsDisplayed()
        onNodeWithText("Continue").performTouchInput { click() }
        mainClock.advanceTimeByFrame()
        onNodeWithText("Finish").performTouchInput { click() }
        mainClock.advanceTimeByFrame()
        onNodeWithText("Finish").assertIsNotEnabled()
    }

    @Test
    fun repeatTapDuringTransitionDoesNotSkipAPage() = runComposeUiTest {
        showSetup()
        waitForIdle()
        mainClock.autoAdvance = false
        onNodeWithText("Start").performTouchInput { click() }
        mainClock.advanceTimeBy(64)
        onNodeWithText("Continue").performTouchInput { click() }
        mainClock.advanceTimeBy(500)
        onNodeWithText("USAGE_ACCESS").assertIsDisplayed()
        onNodeWithText("Finish").assertDoesNotExist()
    }

    @Test
    fun interruptedEntranceAndMidSlideBackRestoreWelcome() = runComposeUiTest {
        mainClock.autoAdvance = false
        showSetup()
        mainClock.advanceTimeBy(112)
        val start = onNodeWithText("Start")
        val anchor = start.fetchSemanticsNode().boundsInRoot.bottom
        start.performTouchInput { click() }
        mainClock.advanceTimeBy(128)
        onNodeWithContentDescription("Previous").performTouchInput { click() }
        mainClock.advanceTimeBy(560)
        assertEquals(anchor, start.fetchSemanticsNode().boundsInRoot.bottom)
        onNodeWithText("USAGE_ACCESS").assertDoesNotExist()
        onNodeWithTag("mark").assertIsDisplayed()
    }

    @Test
    fun cancelledTouchDoesNotAdvance() = runComposeUiTest {
        showSetup()
        onNodeWithText("Start").performTouchInput {
            down(center)
            cancel()
        }
        onNodeWithText("Start").assertIsDisplayed()
        onNodeWithContentDescription("Previous").assertDoesNotExist()
    }
}
