@file:OptIn(ExperimentalMaterial3Api::class)

package com.allthis.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerState
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dateFmt = DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.forLanguageTag("es-ES"))

/** Fila de fecha (y hora opcional) con los selectores de Material 3. */
@Composable
fun DateTimeRow(
    date: LocalDate,
    time: LocalTime?,
    onDate: (LocalDate) -> Unit,
    onTime: ((LocalTime) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(androidx.compose.ui.unit.Dp(8f))) {
        Pill(dateFmt.format(date).replaceFirstChar { it.uppercase() }, Modifier.pressable { pickDate = true }, AllThisColors.SageContainer, AllThisColors.SageDeep, AllThisIcons.CalendarToday)
        if (onTime != null && time != null) Pill("%02d:%02d".format(time.hour, time.minute), Modifier.pressable { pickTime = true }, AllThisColors.SageContainer, AllThisColors.SageDeep, AllThisIcons.Alarm)
    }
    if (pickDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = { TextButton({ state.selectedDateMillis?.let { onDate(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }; pickDate = false }) { Text("Aceptar") } },
            dismissButton = { TextButton({ pickDate = false }) { Text("Cancelar") } },
        ) { DatePicker(state) }
    }
    if (pickTime && onTime != null && time != null) {
        val state = rememberTimePickerState(time.hour, time.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { pickTime = false },
            confirmButton = { TextButton({ onTime(LocalTime.of(state.hour, state.minute)); pickTime = false }) { Text("Aceptar") } },
            dismissButton = { TextButton({ pickTime = false }) { Text("Cancelar") } },
            text = { AdaptiveTimePicker(state) },
        )
    }
}

/**
 * Reloj de Material 3, o la entrada con teclado cuando la pantalla es baja (móvil en horizontal):
 * el reloj no cabía en el diálogo y se cortaban los minutos (visto en el Redmi).
 */
@Composable
fun AdaptiveTimePicker(state: TimePickerState) {
    if (LocalConfiguration.current.screenHeightDp < 520) TimeInput(state) else TimePicker(state)
}

/** Hora como cápsula ([minute] = minutos del día); al pulsarla se abre el selector. */
@Composable
fun TimePill(minute: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier, title: String = "Hora", enabled: Boolean = true) {
    var open by remember { mutableStateOf(false) }
    Pill("%02d:%02d".format(minute / 60, minute % 60), modifier.pressable(enabled = enabled) { open = true }.semantics { role = Role.Button },
        AllThisColors.SageContainer, AllThisColors.SageDeep, AllThisIcons.Alarm)
    if (open) {
        val state = rememberTimePickerState(minute / 60, minute % 60, is24Hour = true)
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            confirmButton = { TextButton({ onChange(state.hour * 60 + state.minute); open = false }) { Text("Aceptar") } },
            dismissButton = { TextButton({ open = false }) { Text("Cancelar") } },
            text = { AdaptiveTimePicker(state) },
        )
    }
}

