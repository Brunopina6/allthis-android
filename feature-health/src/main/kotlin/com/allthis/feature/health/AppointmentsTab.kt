package com.allthis.feature.health

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allthis.core.data.model.HealthAppointment
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.DateTimeRow
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.rememberNow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

private val reminderOptions = listOf(0, 60, 1440, 2880)
private fun reminderLabel(m: Int) = when (m) { 0 -> "Sin aviso"; 60 -> "1 hora antes"; 1440 -> "1 día antes"; 2880 -> "2 días antes"; else -> "$m min antes" }

private fun localDateTime(at: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault())

@Composable
internal fun AppointmentsTab(vm: HealthViewModel) {
    val appointments by vm.appointments.collectAsStateWithLifecycle()
    val now by rememberNow()
    var editing by remember { mutableStateOf<HealthAppointment?>(null) }
    val list = appointments.orEmpty()
    val upcoming = list.filter { it.at >= now }.sortedBy { it.at }
    val past = list.filter { it.at < now }.sortedByDescending { it.at }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (appointments != null && list.isEmpty()) item {
            EmptyState(AllThisIcons.CalendarToday, "Sin citas", "Apunta tus citas médicas y te recordaré cuándo y dónde son.")
        }
        if (upcoming.isNotEmpty()) item { SectionTitle("Próximas") }
        items(upcoming, key = { "u-${it.id}" }) { a -> AppointmentCard(a, false) { editing = a } }
        item { AddButton("Añadir cita") { editing = newAppointment() } }
        if (past.isNotEmpty()) item { SectionTitle("Pasadas") }
        items(past, key = { "p-${it.id}" }) { a -> AppointmentCard(a, true) { editing = a } }
    }

    editing?.let { a -> AppointmentEditor(a, onDismiss = { editing = null }, onSave = { vm.saveAppointment(it); editing = null }, onDelete = { vm.deleteAppointment(a.id); editing = null }) }
}

private fun newAppointment(): HealthAppointment {
    val at = LocalDateTime.of(LocalDate.now().plusDays(1), LocalTime.of(10, 0)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    return HealthAppointment(title = "", at = at)
}

@Composable
internal fun SectionTitle(text: String) = Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)

@Composable
private fun AppointmentCard(a: HealthAppointment, past: Boolean, onClick: () -> Unit) {
    val dt = localDateTime(a.at)
    AllThisCard(Modifier.fillMaxWidth().semantics { contentDescription = "Cita ${a.title}" }, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(AllThisIcons.CalendarToday, if (past) AllThisColors.SurfaceSubtle else AllThisColors.BlueContainer, if (past) AllThisColors.InkSoft else AllThisColors.Blue)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(a.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = if (past) AllThisColors.InkSoft else AllThisColors.Ink)
                val who = listOf(a.professional, a.place).filter { it.isNotBlank() }.joinToString(" · ")
                if (who.isNotBlank()) Text(who, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                Text(listOfNotNull("${dateText(dt.toLocalDate())} a las %02d:%02d".format(dt.hour, dt.minute), if (!past && a.remindMinutesBefore > 0) "Aviso ${reminderLabel(a.remindMinutesBefore)}" else null, if (a.isDemo) "Ejemplo" else null).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
        }
    }
}

@Composable
private fun AppointmentEditor(initial: HealthAppointment, onDismiss: () -> Unit, onSave: (HealthAppointment) -> Unit, onDelete: () -> Unit) {
    val start = localDateTime(initial.at)
    var title by remember { mutableStateOf(initial.title) }
    var professional by remember { mutableStateOf(initial.professional) }
    var place by remember { mutableStateOf(initial.place) }
    var date by remember { mutableStateOf(start.toLocalDate()) }
    var time by remember { mutableStateOf(start.toLocalTime().withSecond(0).withNano(0)) }
    var remind by remember { mutableStateOf(initial.remindMinutesBefore) }
    val isNew = initial.id == 0L
    val options = if (remind in reminderOptions) reminderOptions else reminderOptions + remind

    EditorDialog(
        title = if (isNew) "Nueva cita" else "Editar cita",
        canSave = title.isNotBlank(),
        onSave = {
            val at = LocalDateTime.of(date, time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            onSave(initial.copy(title = title.trim(), professional = professional.trim(), place = place.trim(), at = at, remindMinutesBefore = remind))
        },
        onDismiss = onDismiss,
        deleteQuestion = "¿Eliminar esta cita?",
        onDelete = if (isNew) null else onDelete,
    ) {
        AllThisTextField(title, { title = it }, "Motivo", placeholder = "Revisión, análisis…", isError = title.isBlank(), supporting = if (title.isBlank()) "Obligatorio" else null)
        AllThisTextField(professional, { professional = it }, "Profesional")
        AllThisTextField(place, { place = it }, "Lugar")
        FieldLabel("Fecha y hora")
        DateTimeRow(date, time, { date = it }, { time = it })
        FieldLabel("Aviso")
        ChoiceChips(options, remind, ::reminderLabel, { remind = it })
    }
}
