package io.yomzan.app.ui.components

import androidx.compose.foundation.layout.*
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
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.DailyAppGoal

private const val MINUTES_PER_HOUR = 60

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppGoalInput(input: String?, saving: Boolean, change: (String?) -> Unit) {
    var previous by rememberSaveable { mutableStateOf(input.orEmpty()) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PreferenceSwitch(R.string.app_daily_goal, R.string.app_goal_help, input != null, !saving) { enabled ->
            if (!enabled) previous = input.orEmpty()
            change(if (enabled) previous else null)
        }
        if (input != null) {
            val valid = DailyAppGoal.validDraft(input)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DailyAppGoal.presets.forEach { minutes ->
                    FilterChip(selected = input.toIntOrNull() == minutes, enabled = !saving,
                        onClick = { change(minutes.toString()) },
                        label = { Text(DateTimeUtils.formatDurationMinutes(minutes.toLong())) })
                }
            }
            OutlinedTextField(value = input, onValueChange = change, modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.settings_minutes)) }, singleLine = true, enabled = !saving,
                shape = MaterialTheme.shapes.medium, isError = !valid && input.isNotEmpty(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                supportingText = if (!valid || input.toLong() >= MINUTES_PER_HOUR) {
                    { Text(if (valid) DateTimeUtils.formatDurationMinutes(input.toLong())
                        else stringResource(R.string.settings_range, 1, DailyAppGoal.MAX)) }
                } else null)
        }
    }
}
