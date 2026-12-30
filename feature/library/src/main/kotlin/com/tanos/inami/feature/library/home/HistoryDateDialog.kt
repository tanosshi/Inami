package com.tanos.inami.feature.library.home

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.tanos.inami.designsystem.LocalHapticController
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** Picks the day the listening history shows. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HistoryDateDialog(
    selectedDate: LocalDate?,
    onSelected: (LocalDate) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val today = remember { LocalDate.now() }
    val state = rememberDatePickerState(
        initialSelectedDateMillis = (selectedDate ?: today).toPickerMillis(),
        yearRange = FirstYear..today.year,
        selectableDates = remember(today) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis <= today.toPickerMillis()
                override fun isSelectableYear(year: Int): Boolean = year <= today.year
            }
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(
                onClick = {
                    haptic.quickClick()
                    state.selectedDateMillis?.let { onSelected(it.toPickedDate()) }
                    onDismiss()
                },
                enabled = state.selectedDateMillis != null,
                shapes = ButtonDefaults.shapes(),
            ) { Text("Show day") }
        },
        dismissButton = {
            Row {
                if (selectedDate != null) {
                    TextButton(
                        onClick = {
                            haptic.quickClick()
                            onClear()
                            onDismiss()
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) { Text("All days") }
                }
                TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            }
        },
    ) { DatePicker(state) }
}

/** The picker counts in UTC days, whatever time zone the phone is in. */
internal fun LocalDate.toPickerMillis(): Long = TimeUnit.DAYS.toMillis(toEpochDay())

internal fun Long.toPickedDate(): LocalDate = LocalDate.ofEpochDay(Math.floorDiv(this, TimeUnit.DAYS.toMillis(1)))

private const val FirstYear = 2000
