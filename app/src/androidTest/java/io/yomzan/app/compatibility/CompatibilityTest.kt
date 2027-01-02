package io.yomzan.app.compatibility

import android.graphics.Bitmap
import android.os.Build
import android.provider.Settings
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import io.yomzan.app.MainActivity
import io.yomzan.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Fresh emulator only. Exercises the real activity, navigation graph and preference store. */
@OptIn(ExperimentalTestApi::class)
class CompatibilityTest {
    @get:Rule
    val ui = createAndroidComposeRule<MainActivity>()

    private val args get() = InstrumentationRegistry.getArguments()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun label(id: Int) = context.getString(id)

    private fun awaitNode(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        ui.waitUntil(TIMEOUT_MS) { ui.onAllNodes(matcher).fetchSemanticsNodes().size == 1 }
        return ui.onNode(matcher)
    }

    private fun press(id: Int) {
        awaitNode(hasText(label(id)) and hasClickAction())
            .assertIsDisplayed().assertIsEnabled().performTouchInput { click() }
    }

    private fun heading(id: Int) {
        awaitNode(hasText(label(id)) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
            .assertIsDisplayed()
    }

    private fun navigate(id: Int, title: Int) {
        awaitNode(hasContentDescription(label(id)) and hasClickAction())
            .assertIsDisplayed().performTouchInput { click() }
        heading(title)
    }

    private fun snapshot(name: String) {
        ui.waitForIdle()
        val bitmap = ui.onRoot().captureToImage().asAndroidBitmap()
        File(context.filesDir, "compat-$name.png").outputStream().use { output ->
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
        }
    }

    @Test
    fun onboardingNavigationAndAppearance() {
        val profile = args.getString("yomzanProfile").orEmpty()
        assumeTrue("Disposable compatibility AVD only", profile in setOf("denied", "phone", "compact", "tablet"))
        val config = ui.activity.resources.configuration
        assertEquals(requireNotNull(args.getString("expectedFont")).toFloat(), config.fontScale, FONT_TOLERANCE)
        if (profile == "tablet") {
            assertTrue("Expected tablet landscape", config.screenWidthDp >= TABLET_DP &&
                config.screenWidthDp > config.screenHeightDp)
        } else {
            val width = if (profile == "compact") COMPACT_DP else PHONE_DP
            assertEquals("Expected phone width", width, config.screenWidthDp)
            assertTrue("Expected portrait", config.screenHeightDp > config.screenWidthDp)
        }
        if (profile == "compact" || profile == "tablet") {
            assertEquals(0f, Settings.Global.getFloat(context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE), 0f)
        }

        awaitNode(hasText(label(R.string.onboarding_get_started))).assertIsDisplayed()
        snapshot("welcome")
        press(R.string.onboarding_get_started)
        heading(R.string.onboarding_usage_title)
        if (profile == "denied") {
            awaitNode(hasText(label(R.string.onboarding_usage_grant_button))).assertIsDisplayed()
            ui.onNodeWithText(label(R.string.button_continue)).assertDoesNotExist()
            snapshot("permission")
            return
        }
        press(R.string.button_continue)
        heading(R.string.onboarding_theme_title)
        press(R.string.onboarding_complete_button)
        heading(R.string.nav_timeline)
        snapshot("timeline")

        navigate(R.string.nav_report, R.string.nav_report)
        snapshot("analytics")
        val dataTitle = if (config.fontScale > SHORT_TITLE_SCALE) R.string.nav_data else R.string.network_title
        navigate(R.string.nav_data, dataTitle)
        snapshot("data")
        navigate(R.string.nav_settings, R.string.settings_title)
        awaitNode(hasText(label(R.string.settings_permission_status_granted))).assertIsDisplayed()
        snapshot("settings")

        awaitNode(hasText(label(R.string.intel_title)) and hasClickAction())
            .performScrollTo().assertIsDisplayed().performTouchInput { click() }
        heading(R.string.intel_title)
        awaitNode(hasText(label(R.string.intel_enable))).performScrollTo().performClick()
        awaitNode(hasContentDescription(label(R.string.dash_screen)) and hasClickAction()).assertIsDisplayed()
        if (profile == "tablet") heading(R.string.dash_screen)
        snapshot("intelligence")
        awaitNode(hasContentDescription(label(R.string.backup_back)) and hasClickAction()).performClick()
        awaitNode(hasText(label(R.string.settings_permission_status_granted))).performScrollTo()

        val themes = mutableListOf(R.string.settings_theme_light, R.string.settings_theme_dark,
            R.string.settings_black_accessible)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) themes.add(R.string.settings_dynamic_accessible)
        for (theme in themes) {
            val option = hasContentDescription(label(theme))
            awaitNode(option).performScrollTo().assertIsDisplayed().performTouchInput { click() }
            awaitNode(option and isSelected()).assertIsDisplayed()
        }
        awaitNode(hasText(label(R.string.settings_storage))).performScrollTo().assertIsDisplayed()
            .performTouchInput { click() }
        awaitNode(hasText(label(R.string.settings_clear_data))).performScrollTo().assertIsDisplayed()
        // Navigation restores scroll position. Leave Settings at the top before checking it again.
        awaitNode(hasText(label(R.string.settings_permission_status_granted))).performScrollTo()
        navigate(R.string.nav_timeline, R.string.nav_timeline)
        ui.activityRule.scenario.recreate()
        heading(R.string.nav_timeline)
        navigate(R.string.nav_settings, R.string.settings_title)
        awaitNode(hasContentDescription(label(themes.last())) and isSelected()).assertExists()
    }

    private companion object {
        const val TIMEOUT_MS = 20_000L
        const val FONT_TOLERANCE = 0.02f
        const val SHORT_TITLE_SCALE = 1.3f
        const val TABLET_DP = 840
        const val COMPACT_DP = 320
        const val PHONE_DP = 360
    }
}
