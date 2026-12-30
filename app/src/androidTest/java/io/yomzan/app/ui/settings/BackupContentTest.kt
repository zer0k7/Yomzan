package io.yomzan.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import io.yomzan.app.data.backup.BackupInfo
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

@OptIn(ExperimentalTestApi::class)
class BackupContentTest {
    @Test fun createRequiresMatchingPasswords() = runComposeUiTest {
        var entered: String? = null
        val password = UUID.randomUUID().toString()
        setContent {
            MaterialTheme {
                Column(Modifier.size(320.dp, 560.dp).verticalScroll(rememberScrollState())) {
                    BackupContent(BackupState(BackupStep.CREATE), {}, {}, {}, {}, { entered = it }, {})
                }
            }
        }
        val save = onNodeWithText("Choose where to save")
        save.assertIsNotEnabled()
        val fields = onAllNodes(hasSetTextAction())
        fields[0].performTextInput(password)
        fields[1].performTextInput("different")
        save.assertIsNotEnabled()
        fields[1].performTextReplacement(password)
        save.performScrollTo().performTouchInput { click() }
        assertEquals(password, entered)
        save.assertIsNotEnabled()
    }

    @Test fun reviewingDoesNotReplaceUntilConfirmed() = runComposeUiTest {
        var restored = false
        val info = BackupInfo(1_800_000_000_000L, null, null, 0, 0, 2)
        setContent {
            MaterialTheme {
                Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                    BackupContent(BackupState(BackupStep.REVIEW, info), {}, {}, {}, {}, {}, { restored = true })
                }
            }
        }
        onNodeWithText("Settings only", substring = true).assertExists()
        assertFalse(restored)
        val confirm = onNodeWithText("Replace data and restore").performScrollTo()
        confirm.performSemanticsAction(SemanticsActions.RequestFocus)
        confirm.performKeyInput { pressKey(Key.Enter) }
        assertTrue(restored)
    }
}
