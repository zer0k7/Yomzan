package io.yomzan.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.ui.components.PreferenceSwitch

internal enum class DailyGoal(val title: Int, val unit: Int, val range: IntRange) {
    SCREEN(R.string.settings_screen_editor, R.string.settings_minutes, 1..1440),
    DATA(R.string.settings_data_editor, R.string.settings_mb, 1..999999)
}

@Composable
internal fun GoalEditor(goal: DailyGoal, initial: Int, state: GoalSave, onSave: (Int) -> Unit) {
    var enabled by rememberSaveable(goal) { mutableStateOf(initial > 0) }
    var input by rememberSaveable(goal) { mutableStateOf(initial.takeIf { it > 0 }?.toString().orEmpty()) }
    val value = if (enabled) input.toIntOrNull()?.takeIf { it in goal.range } else 0
    val saving = state == GoalSave.SAVING || state == GoalSave.SAVED
    val save = { if (value != null && !saving) onSave(value) }
    Text(stringResource(goal.title), style = MaterialTheme.typography.headlineSmall)
    PreferenceSwitch(R.string.limit_daily, R.string.limit_daily_help, enabled, !saving) { enabled = it }
    if (enabled) OutlinedTextField(
        value = input, onValueChange = { input = it }, enabled = !saving, singleLine = true,
        label = { Text(stringResource(goal.unit)) }, shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { save() }),
        isError = input.isNotEmpty() && value == null,
        supportingText = { Text(stringResource(R.string.settings_range, goal.range.first, goal.range.last)) }
    )
    if (state == GoalSave.FAILED) Text(stringResource(R.string.settings_save_failed), color = MaterialTheme.colorScheme.error)
    Button(onClick = save, enabled = !saving && value != null,
        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = MaterialTheme.shapes.medium) {
        Text(stringResource(if (saving) R.string.onboarding_saving else R.string.button_save))
    }
}
