package com.example.goalpreceptor

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.example.goalpreceptor.cube.CubeDeadline
import com.example.goalpreceptor.cube.CubeDetails
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

internal enum class ScheduleField { Deadline, Reminder }

private enum class ScheduleStep { Options, DateOnly, DateAndTime, Time }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CubeScheduleEditor(
    details: CubeDetails,
    field: ScheduleField,
    onDismiss: () -> Unit,
    onSave: ((CubeDetails) -> CubeDetails) -> Unit,
) {
    val reminder = field == ScheduleField.Reminder
    val deadline = details.deadline
    val zone = (deadline as? CubeDeadline.DateTime)?.value?.zone?.takeUnless { reminder }
        ?: ZoneId.systemDefault()
    val reminderTime = details.reminder?.atZone(zone)
    val originalDate = if (reminder) reminderTime?.toLocalDate() else when (deadline) {
        is CubeDeadline.Date -> deadline.value
        is CubeDeadline.DateTime -> deadline.value.toLocalDate()
        else -> null
    }
    val originalTime = if (reminder) reminderTime?.toLocalTime() else when (deadline) {
        is CubeDeadline.Time -> deadline.value
        is CubeDeadline.DateTime -> deadline.value.toLocalTime()
        else -> null
    }
    var step by rememberSaveable { mutableStateOf(ScheduleStep.Options) }
    var pickedDay by rememberSaveable { mutableStateOf<Long?>(null) }
    val title = stringResource(if (reminder) R.string.cube_reminder else R.string.cube_deadline)
    val cancel: @Composable () -> Unit = {
        TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
    }

    when (step) {
        ScheduleStep.Options -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(title) },
            text = {
                Column {
                    if (!reminder) {
                        TextButton(onClick = { step = ScheduleStep.DateOnly }, Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.date_only))
                        }
                        TextButton(onClick = { step = ScheduleStep.Time }, Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.time_only))
                        }
                    }
                    TextButton(onClick = { step = ScheduleStep.DateAndTime }, Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.date_and_time))
                    }
                    if (if (reminder) details.reminder != null else deadline != null) {
                        TextButton(onClick = {
                            onSave { if (reminder) it.copy(reminder = null) else it.copy(deadline = null) }
                        }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.clear_value)) }
                    }
                }
            },
            confirmButton = cancel,
        )
        ScheduleStep.DateOnly, ScheduleStep.DateAndTime -> {
            val date = originalDate ?: LocalDate.now(zone)
            val state = rememberDatePickerState(
                initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            )
            DatePickerDialog(
                onDismissRequest = onDismiss,
                dismissButton = cancel,
                confirmButton = {
                    TextButton(
                        enabled = state.selectedDateMillis != null,
                        onClick = {
                            val millis = state.selectedDateMillis ?: return@TextButton
                            val selected = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                            if (step == ScheduleStep.DateOnly) {
                                onSave { it.copy(deadline = CubeDeadline.Date(selected)) }
                            } else {
                                pickedDay = selected.toEpochDay()
                                step = ScheduleStep.Time
                            }
                        },
                    ) { Text(stringResource(if (step == ScheduleStep.DateOnly) R.string.save else R.string.next)) }
                },
            ) { DatePicker(state) }
        }
        ScheduleStep.Time -> {
            val initialTime = originalTime ?: LocalTime.now(zone)
            val state = rememberTimePickerState(
                initialHour = initialTime.hour,
                initialMinute = initialTime.minute,
                is24Hour = android.text.format.DateFormat.is24HourFormat(LocalContext.current),
            )
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(title) },
                text = { TimeInput(state) },
                dismissButton = cancel,
                confirmButton = {
                    TextButton(onClick = {
                        val time = LocalTime.of(state.hour, state.minute)
                        val dateTime = pickedDay?.let { LocalDate.ofEpochDay(it).atTime(time).atZone(zone) }
                        onSave {
                            when {
                                reminder && dateTime != null -> it.copy(reminder = dateTime.toInstant())
                                dateTime != null -> it.copy(deadline = CubeDeadline.DateTime(dateTime))
                                else -> it.copy(deadline = CubeDeadline.Time(time))
                            }
                        }
                    }) { Text(stringResource(R.string.save)) }
                },
            )
        }
    }
}
