package com.thesis_capsule.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.thesis_capsule.capsule.MIN_WAIT_MINUTES
import com.thesis_capsule.capsule.isTooSoon
import com.thesis_capsule.capsule.toMillis
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.delay

private enum class Picking { NOTHING, DATE, TIME }

/** A date and a time, from today up to a year ahead. */
@Composable
fun WhenPicker(value: LocalDateTime, onChange: (LocalDateTime) -> Unit, enabled: Boolean = true, modifier: Modifier = Modifier) {
    var picking by remember { mutableStateOf(Picking.NOTHING) }
    val now by rememberNow()

    val tooSoon = value.toMillis() < now + MIN_WAIT_MINUTES * 60_000
    Column(modifier) {
        GroupRow(0, 2) {
            Column(Modifier.weight(1f)) {
                Text("Date", style = MaterialTheme.typography.titleMedium)
                if (!tooSoon) Text(formatTimeLeft(now, value.toMillis()), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SoftButton(formatDate(value.toMillis()), onClick = { picking = Picking.DATE }, enabled = enabled)
        }
        GroupRow(1, 2) {
            Text("Time", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            SoftButton("%02d:%02d".format(value.hour, value.minute), onClick = { picking = Picking.TIME }, enabled = enabled)
        }
        if (tooSoon) {
            Text(
                "Choose a time at least $MIN_WAIT_MINUTES minutes from now",
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp),
            )
        }
    }

    when (picking) {
        Picking.NOTHING -> {}
        Picking.DATE -> DateDialog(
            value.toLocalDate(),
            onPick = { date ->
                // Choosing today when that hour has passed moves the time to about an hour from now.
                onChange(date.atTime(value.toLocalTime()).takeUnless { it.isTooSoon() } ?: soonestHandyTime())
            },
            onDismiss = { picking = Picking.NOTHING },
        )
        Picking.TIME -> TimeDialog(
            value.toLocalTime(),
            onPick = { onChange(value.toLocalDate().atTime(it)) },
            onDismiss = { picking = Picking.NOTHING },
        )
    }
}

/** An hour from now, rounded up to 5 minutes. */
private fun soonestHandyTime(): LocalDateTime {
    val time = LocalDateTime.now().plusHours(1).truncatedTo(ChronoUnit.MINUTES)
    return time.plusMinutes((5L - time.minute % 5) % 5)
}

/** The current time in milliseconds, refreshed so that countdowns stay right. */
@Composable
fun rememberNow(): LongState {
    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now.longValue = System.currentTimeMillis()
            delay(10_000)
        }
    }
    return now
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateDialog(selected: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    // The date picker works in UTC, so dates are converted at midnight UTC on both sides.
    val first = remember { LocalDate.now() }
    val last = remember { first.plusYears(1) }
    val state = rememberDatePickerState(
        initialSelectedDateMillis = selected.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        yearRange = first.year..last.year,
        selectableDates = remember {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis.toUtcDate() in first..last
                override fun isSelectableYear(year: Int) = year in first.year..last.year
            }
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = state.selectedDateMillis != null,
                onClick = {
                    onDismiss()
                    state.selectedDateMillis?.let { onPick(it.toUtcDate()) }
                },
            ) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) { DatePicker(state) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(selected: LocalTime, onPick: (LocalTime) -> Unit, onDismiss: () -> Unit) {
    val state = rememberTimePickerState(selected.hour, selected.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Time") },
        text = { TimePicker(state) },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onPick(LocalTime.of(state.hour, state.minute)) }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun Long.toUtcDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()
