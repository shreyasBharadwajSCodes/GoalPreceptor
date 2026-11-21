package com.example.goalpreceptor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun rememberToday(zone: ZoneId): LocalDate {
    val today by produceState(LocalDate.now(zone), zone) {
        while (true) {
            value = LocalDate.now(zone)
            delay(1_000)
        }
    }
    return today
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ClockAndCalendar(today: LocalDate, selectedDate: LocalDate, onSelectDate: (LocalDate) -> Unit) {
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val now by produceState(initialValue = ZonedDateTime.now()) {
        while (true) {
            value = ZonedDateTime.now()
            delay(1_000L - value.nano / 1_000_000)
        }
    }
    val locale = LocalConfiguration.current.locales[0]
    val uses24Hours = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    val timeFormatter = remember(locale, uses24Hours) {
        val pattern = android.text.format.DateFormat.getBestDateTimePattern(
            locale,
            if (uses24Hours) "Hm" else "hm",
        )
        DateTimeFormatter.ofPattern(pattern, locale)
    }
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)
    }

    Column(Modifier.fillMaxWidth().padding(vertical = 20.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            AnalogClock(now)
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                val time = now.format(timeFormatter)
                val timeDescription = stringResource(R.string.current_time, time)
                Text(
                    time,
                    Modifier.semantics { contentDescription = timeDescription },
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    today.dayOfWeek.getDisplayName(TextStyle.FULL, locale),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    today.format(dateFormatter),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        TextButton(onClick = { showPicker = true }) {
            Text(stringResource(R.string.open_calendar))
        }
        WeekCalendar(today, selectedDate, locale, onSelectDate) { showPicker = true }
    }
    if (showPicker) {
        TaskDatePicker(selectedDate, onDismiss = { showPicker = false }) { date ->
            onSelectDate(date)
            showPicker = false
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TaskDatePicker(
    initialDate: LocalDate,
    onDismiss: () -> Unit,
    title: String? = null,
    onSelect: (LocalDate) -> Unit,
) {
    val picker = rememberDatePickerState(
        initialSelectedDateMillis = initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(enabled = picker.selectedDateMillis != null, onClick = {
                picker.selectedDateMillis?.let {
                    onSelect(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
                }
            }) { Text(stringResource(R.string.select_date)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    ) {
        DatePicker(
            state = picker,
            title = if (title == null) null else {
                { Text(title, Modifier.padding(start = 24.dp, top = 16.dp), style = MaterialTheme.typography.titleSmall) }
            },
        )
    }
}

@Composable
private fun AnalogClock(now: ZonedDateTime) {
    val colors = MaterialTheme.colorScheme
    Canvas(Modifier.size(110.dp)) {
        val radius = size.minDimension / 2 - 1.dp.toPx()
        drawCircle(colors.surfaceContainerHigh, radius = radius)
        drawCircle(colors.outlineVariant, radius = radius, style = Stroke(1.dp.toPx()))

        fun point(turn: Float, distance: Float): Offset {
            val angle = (turn - 0.25f) * 2 * Math.PI
            return center + Offset(
                (cos(angle) * radius * distance).toFloat(),
                (sin(angle) * radius * distance).toFloat(),
            )
        }

        for (mark in 0 until 12) {
            val quarter = mark % 3 == 0
            drawLine(
                color = colors.onBackground.copy(alpha = if (quarter) 0.85f else 0.45f),
                start = point(mark / 12f, if (quarter) 0.73f else 0.81f),
                end = point(mark / 12f, 0.89f),
                strokeWidth = 1.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
        drawLine(
            colors.onBackground,
            center,
            point((now.hour % 12 + now.minute / 60f) / 12f, 0.46f),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawLine(
            colors.onBackground,
            center,
            point((now.minute + now.second / 60f) / 60f, 0.68f),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawLine(colors.primary, center, point(now.second / 60f, 0.76f), 1.dp.toPx())
        drawCircle(colors.primary, radius = 2.5.dp.toPx())
    }
}

@Composable
private fun WeekCalendar(
    today: LocalDate,
    selectedDate: LocalDate,
    locale: Locale,
    onSelectDate: (LocalDate) -> Unit,
    onOpenPicker: () -> Unit,
) {
    val start = selectedDate.with(TemporalAdjusters.previousOrSame(WeekFields.of(locale).firstDayOfWeek))
    val colors = MaterialTheme.colorScheme
    val dayFormatter = remember(locale) { DateTimeFormatter.ofPattern("d", locale) }
    val spokenDate = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale)
    }

    Row(Modifier.fillMaxWidth()) {
        repeat(7) { index ->
            val day = start.plusDays(index.toLong())
            val isToday = day == today
            val isSelected = day == selectedDate
            Column(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .combinedClickable(
                        role = Role.Button,
                        onClick = { onSelectDate(day) },
                        onDoubleClick = onOpenPicker,
                    )
                    .semantics {
                        contentDescription = day.format(spokenDate)
                        selected = isSelected
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    day.dayOfWeek.getDisplayName(TextStyle.NARROW, locale),
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                )
                Box(
                    Modifier.size(30.dp).then(
                        if (isSelected) Modifier.background(colors.primaryContainer, CircleShape) else Modifier,
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        day.format(dayFormatter),
                        color = when {
                            isSelected -> colors.onPrimaryContainer
                            isToday -> colors.primary
                            else -> colors.onBackground
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}
