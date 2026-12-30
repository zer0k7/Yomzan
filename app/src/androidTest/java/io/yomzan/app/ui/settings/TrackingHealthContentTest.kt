package io.yomzan.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
class TrackingHealthContentTest {
    private val now = 1_800_000_000_000L
    private val report = TrackingHealth(now, true, false, SyncSchedule.SCHEDULED, SyncHistory(),
        healthDates(now).mapIndexed { index, day ->
            HealthDay(day, null, if (index == 0) HealthRecord(500, RecordStatus.LIMITED) else null)
        })

    @Test fun selectDayAndSyncOnce() = runComposeUiTest {
        var state by mutableStateOf(HealthState(report))
        var syncs = 0
        setContent {
            MaterialTheme {
                Column(Modifier.size(320.dp, 540.dp).verticalScroll(rememberScrollState())) {
                    TrackingHealthContent(state, {}, { syncs++; state = state.copy(action = HealthAction.SYNCING) }, {}, {})
                }
            }
        }
        val first = onNodeWithContentDescription("Network usage, Limited", substring = true)
        first.performScrollTo().performTouchInput { click() }
        first.assertIsSelected()
        onNodeWithText("Limited · 500 B").performScrollTo().assertIsDisplayed()
        val button = onNodeWithText("Sync now").performScrollTo()
        button.performSemanticsAction(SemanticsActions.RequestFocus)
        button.performKeyInput { pressKey(Key.Enter) }
        onNodeWithText("Checking recent records…").assertIsNotEnabled()
        assertEquals(1, syncs)
    }

    @Test fun accessAndRestrictionShortcutsAreDistinct() = runComposeUiTest {
        var state by mutableStateOf(HealthState(report.copy(access = false, restricted = true)))
        val actions = mutableListOf<Boolean>()
        setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    TrackingHealthContent(state, {}, { fail() }, {}, { actions.add(it) })
                }
            }
        }
        onNodeWithText("Sync now").assertDoesNotExist()
        onNodeWithText("Manage access").performScrollTo().performClick()
        runOnIdle { state = HealthState(report.copy(restricted = true)) }
        onNodeWithText("Open app info").performScrollTo().performClick()
        assertEquals(listOf(true, false), actions)
    }
}
