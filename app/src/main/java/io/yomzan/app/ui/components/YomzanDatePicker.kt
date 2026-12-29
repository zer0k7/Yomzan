package io.yomzan.app.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.yomzan.app.R
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.domain.model.pickerDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YomzanDatePickerDialog(
    initialDateEpochMillis: Long,
    onDismissRequest: () -> Unit,
    onDateSelected: (Long) -> Unit
) {
    val today = pickerDate(System.currentTimeMillis())
    val selectable = remember(today) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= today
        }
    }
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = pickerDate(initialDateEpochMillis).coerceAtMost(today),
        selectableDates = selectable
    )

    DatePickerDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            TextButton(
                enabled = datePickerState.selectedDateMillis != null,
                onClick = {
                    val selected = datePickerState.selectedDateMillis ?: return@TextButton
                    onDateSelected(DateTimeUtils.getStartOfDay(selected))
                }
            ) {
                Text(
                    text = stringResource(R.string.button_apply),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(
                    text = stringResource(R.string.button_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.border(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
            shape = RoundedCornerShape(24.dp)
        )
    ) {
        DatePicker(
            state = datePickerState,
            modifier = Modifier.padding(12.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YomzanDateRangePickerDialog(
    initialStartEpochMillis: Long,
    initialEndEpochMillis: Long,
    onDismissRequest: () -> Unit,
    onDateRangeSelected: (Long, Long) -> Unit
) {
    val today = pickerDate(System.currentTimeMillis())
    val selectable = remember(today) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= today
        }
    }
    val dateRangePickerState = rememberDateRangePickerState(
        initialSelectedStartDateMillis = pickerDate(initialStartEpochMillis).coerceAtMost(today),
        initialSelectedEndDateMillis = pickerDate(initialEndEpochMillis).coerceAtMost(today),
        selectableDates = selectable
    )

    DatePickerDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            TextButton(
                enabled = dateRangePickerState.selectedStartDateMillis != null,
                onClick = {
                    val start = dateRangePickerState.selectedStartDateMillis ?: return@TextButton
                    val end = dateRangePickerState.selectedEndDateMillis ?: start
                    onDateRangeSelected(DateTimeUtils.getStartOfDay(start), DateTimeUtils.getStartOfDay(end))
                }
            ) {
                Text(
                    text = stringResource(R.string.button_apply),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(
                    text = stringResource(R.string.button_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.border(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
            shape = RoundedCornerShape(24.dp)
        )
    ) {
        DateRangePicker(
            state = dateRangePickerState,
            modifier = Modifier.padding(12.dp)
        )
    }
}
