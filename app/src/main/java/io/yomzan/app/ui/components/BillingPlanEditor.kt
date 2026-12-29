package io.yomzan.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.yomzan.app.R
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.worker.CycleAlert
import io.yomzan.app.domain.model.BillingInterval
import io.yomzan.app.domain.model.BillingPlan
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

enum class BillingSaveState { IDLE, SAVING, SAVED, FAILED }

@HiltViewModel
class BillingPlanViewModel @Inject constructor(
    private val cycleAlert: CycleAlert
) : ViewModel() {
    private val mutable = MutableStateFlow(BillingSaveState.IDLE)
    val state = mutable.asStateFlow()

    fun reset() {
        if (mutable.value != BillingSaveState.SAVING) mutable.value = BillingSaveState.IDLE
    }

    fun save(plan: BillingPlan) {
        if (mutable.value == BillingSaveState.SAVING) return
        mutable.value = BillingSaveState.SAVING
        viewModelScope.launch {
            try {
                cycleAlert.savePlan(plan)
                mutable.value = BillingSaveState.SAVED
            } catch (_: IOException) {
                mutable.value = BillingSaveState.FAILED
            }
        }
    }
}

@Composable
internal fun intervalLabel(interval: BillingInterval) = stringResource(
    when (interval) {
        BillingInterval.MONTHLY -> R.string.billing_monthly
        BillingInterval.EVERY_28_DAYS -> R.string.billing_four_weeks
    }
)

@Composable
internal fun BillingPlanEditor(
    plan: BillingPlan,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    viewModel: BillingPlanViewModel = hiltViewModel()
) {
    val saveState by viewModel.state.collectAsStateWithLifecycle()
    val saving = saveState == BillingSaveState.SAVING || saveState == BillingSaveState.SAVED
    val busy by rememberUpdatedState(saving)
    var start by rememberSaveable { mutableLongStateOf(plan.startMillis) }
    var interval by rememberSaveable { mutableStateOf(plan.interval) }
    var limited by rememberSaveable { mutableStateOf(plan.hasAllowance) }
    var quota by rememberSaveable { mutableStateOf(if (limited) plan.allowanceGb.toString() else "") }
    var picking by rememberSaveable { mutableStateOf(false) }
    val today = DateTimeUtils.getStartOfDay()
    val allowance = if (limited) quota.toIntOrNull()?.takeIf { it in BillingPlan.ALLOWANCE_RANGE } else 0
    val draft = BillingPlan(DateTimeUtils.toZonedDateTime(start).toLocalDate(), interval, allowance ?: plan.allowanceGb)
    val active = draft.windowAt(today)

    LaunchedEffect(saveState) {
        if (saveState == BillingSaveState.SAVED) {
            viewModel.reset()
            onSaved()
        }
    }

    if (picking) {
        YomzanDatePickerDialog(
            initialDateEpochMillis = start,
            onDismissRequest = { picking = false },
            onDateSelected = {
                start = it
                picking = false
            }
        )
        return
    }

    ModalBottomSheet(
        onDismissRequest = {
            if (!saving) {
                viewModel.reset()
                onDismiss()
            }
        },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true,
            confirmValueChange = { it != SheetValue.Hidden || !busy }),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(stringResource(R.string.billing_title), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.billing_start), style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picking = true }, enabled = !saving, modifier = Modifier.weight(1f)) {
                    Text(DateTimeUtils.formatDate(start))
                }
                TextButton(onClick = { start = DateTimeUtils.getStartOfDay() }, enabled = !saving) {
                    Text(stringResource(R.string.billing_today))
                }
            }
            Text(stringResource(R.string.billing_repeat), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BillingInterval.entries.forEach { option ->
                    FilterChip(selected = interval == option, onClick = { interval = option },
                        enabled = !saving, label = { Text(intervalLabel(option)) })
                }
            }
            if (interval == BillingInterval.MONTHLY && draft.start.dayOfMonth > 28) {
                Text(stringResource(R.string.billing_short_month), style = MaterialTheme.typography.bodySmall)
            }
            PreferenceSwitch(R.string.limit_cycle, R.string.limit_cycle_help, limited, !saving) { limited = it }
            if (limited) OutlinedTextField(
                value = quota,
                onValueChange = { quota = it },
                enabled = !saving, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                label = { Text(stringResource(R.string.billing_quota)) },
                suffix = { Text(stringResource(R.string.settings_gb)) },
                isError = quota.isNotEmpty() && allowance == null,
                supportingText = {
                    if (allowance == null) {
                        Text(stringResource(R.string.billing_format, BillingPlan.ALLOWANCE_RANGE.first,
                            BillingPlan.ALLOWANCE_RANGE.last))
                    }
                }
            )
            YomzanCard(backgroundColor = MaterialTheme.colorScheme.surfaceVariant) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.billing_current), style = MaterialTheme.typography.labelLarge)
                    Text(active.label, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.billing_renews, DateTimeUtils.formatDate(active.end)),
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (saveState == BillingSaveState.FAILED) {
                Text(stringResource(R.string.billing_save_error), color = MaterialTheme.colorScheme.error)
            }
            Button(enabled = !saving && allowance != null, onClick = { viewModel.save(draft) },
                modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.button_save))
            }
        }
    }
}
