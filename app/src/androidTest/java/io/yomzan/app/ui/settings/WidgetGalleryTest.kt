package io.yomzan.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.yomzan.app.ui.widget.Face
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class WidgetGalleryTest {
    private fun ComposeUiTest.gallery(
        scale: Float = 1f,
        manual: Boolean = false,
        installed: List<Face> = emptyList(),
        pin: (Face) -> Unit = {},
        refresh: () -> Unit = {},
        close: () -> Unit = {}
    ) {
        setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                MaterialTheme {
                    Box(Modifier.size(320.dp, 600.dp)) {
                        WidgetGallery(installed, manual, pin, refresh, close) { Text(it.name) }
                    }
                }
            }
        }
    }

    @Test fun choicesHaveSeparateTouchTargetsAndPinTheSelectedWidget() = runComposeUiTest {
        val pins = mutableListOf<Face>()
        gallery(pin = { pins.add(it) })
        val options = onAllNodes(isSelectable())
        options.assertCountEquals(Face.entries.size)
        options[0].performScrollTo().assertIsSelected()
        val first = options[0].getUnclippedBoundsInRoot()
        val second = options[1].getUnclippedBoundsInRoot()
        val third = options[2].getUnclippedBoundsInRoot()
        check(first.bottom - first.top >= 48.dp)
        check(second.left - first.right >= 10.dp)
        check(third.top - first.bottom >= 10.dp)
        options[1].performTouchInput { click() }.assertIsSelected()
        onNodeWithText("3 × 1").assertExists()
        onNodeWithText("Add to home screen").assertIsDisplayed().performClick()
        assertEquals(listOf(Face.PILL), pins)
    }

    @Test fun largeTextStacksChoicesAndKeyboardChangesThePreview() = runComposeUiTest {
        gallery(scale = 1.5f, manual = true)
        val options = onAllNodes(isSelectable())
        options[0].performScrollTo()
        check(options[1].getUnclippedBoundsInRoot().top > options[0].getUnclippedBoundsInRoot().bottom)
        val item = options[6].performScrollTo()
        item.performSemanticsAction(SemanticsActions.RequestFocus)
        item.performKeyInput { pressKey(Key.Enter) }.assertIsSelected()
        onNodeWithText("DATA").assertExists()
        onNodeWithText("Add to home screen").assertDoesNotExist()
        onNodeWithText("Touch and hold", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test fun placedWidgetRefreshAndCloseAreIndependent() = runComposeUiTest {
        var refreshes = 0
        var dismissals = 0
        gallery(installed = listOf(Face.DASHBOARD), refresh = { refreshes++ }, close = { dismissals++ })
        onNodeWithText("1 on home screen").assertExists()
        mainClock.autoAdvance = false
        onNodeWithContentDescription("Refresh placed widgets").performClick()
        mainClock.advanceTimeBy(100)
        onNodeWithText("Refresh requested").assertExists()
        onNodeWithContentDescription("Refresh placed widgets").assertIsNotEnabled()
        mainClock.advanceTimeBy(3000)
        onNodeWithContentDescription("Refresh placed widgets").assertIsEnabled()
        mainClock.autoAdvance = true
        onNodeWithContentDescription("Close").performClick()
        assertEquals(1, refreshes)
        assertEquals(1, dismissals)
    }
}
