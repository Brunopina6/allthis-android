package com.allthis.feature.health

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allthis.core.data.model.Medication
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.DateTimeRow
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.organize.DoseTimes
import java.time.LocalDate

@Composable
internal fun MedicationTab(vm: HealthViewModel) {
    val meds by vm.meds.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Medication?>(null) }
    val today = LocalDate.now()
    val list = meds.orEmpty().sortedWith(compareBy<Medication> { !it.isCurrent(today) }.thenBy { it.name.lowercase() })

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (meds != null && list.isEmpty()) item {
            EmptyState(AllThisIcons.Alarm, "Sin medicación", "Apunta lo que tomas y a qué horas, tal y como te lo indicaron. Te avisaré en cada toma si quieres.")
        }
        items(list, key = { it.id }) { m -> MedCard(m, today) { editing = m } }
        item { AddButton("Añadir medicación") { editing = Medication(name = "", startDate = LocalDate.now()) } }
    }

    editing?.let { m -> MedEditor(m, onDismiss = { editing = null }, onSave = { vm.saveMed(it); editing = null }, onDelete = { vm.deleteMed(m.id); editing = null }) }
}

@Composable
private fun MedCard(m: Medication, today: LocalDate, onClick: () -> Unit) {
    val current = m.isCurrent(today)
    AllThisCard(Modifier.fillMaxWidth().alpha(if (current) 1f else 0.55f).semantics { contentDescription = "Medicación ${m.name}" }, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(AllThisIcons.Alarm, AllThisColors.SageContainer, AllThisColors.SageDeep)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(m.name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                if (m.dose.isNotBlank()) Text(m.dose, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                Text(listOfNotNull(m.timesText.ifBlank { "Sin horas" }, m.endDate?.let { "Hasta el ${dateText(it)}" } ?: "Sin fecha de fin", if (m.isDemo) "Ejemplo" else null).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
        }
        if (!m.notify || !current) {
            Spacer(Modifier.size(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!m.notify) Pill("Avisos desactivados", container = AllThisColors.YellowContainer, content = AllThisColors.Yellow, icon = AllThisIcons.Bell)
                if (!current) Pill(if (!m.active) "Inactivo" else if (today.isBefore(m.startDate)) "Empieza el ${dateText(m.startDate)}" else "Terminado")
            }
        }
    }
}

@Composable
private fun MedEditor(initial: Medication, onDismiss: () -> Unit, onSave: (Medication) -> Unit, onDelete: () -> Unit) {
    var name by remember { mutableStateOf(initial.name) }
    var dose by remember { mutableStateOf(initial.dose) }
    var instructions by remember { mutableStateOf(initial.instructions) }
    var timesText by remember { mutableStateOf(initial.timesText) }
    var start by remember { mutableStateOf(initial.startDate) }
    var end by remember { mutableStateOf(initial.endDate) }
    var notify by remember { mutableStateOf(initial.notify) }
    var active by remember { mutableStateOf(initial.active) }
    val times = DoseTimes.parse(timesText)
    val endError = end?.isBefore(start) == true
    val isNew = initial.id == 0L

    EditorDialog(
        title = if (isNew) "Nueva medicación" else "Editar medicación",
        canSave = name.isNotBlank() && times.isNotEmpty() && !endError,
        onSave = { onSave(initial.copy(name = name.trim(), dose = dose.trim(), instructions = instructions.trim(), times = times, startDate = start, endDate = end, notify = notify, active = active)) },
        onDismiss = onDismiss,
        deleteQuestion = "¿Eliminar esta medicación?",
        onDelete = if (isNew) null else onDelete,
    ) {
        AllThisTextField(name, { name = it }, "Nombre", isError = name.isBlank(), supporting = if (name.isBlank()) "Obligatorio" else null)
        AllThisTextField(dose, { dose = it }, "Dosis", placeholder = "Tal como te la indicaron")
        AllThisTextField(instructions, { instructions = it }, "Indicaciones", singleLine = false, minLines = 2, placeholder = "Con comida, en ayunas…")
        AllThisTextField(timesText, { timesText = it }, "Horas de las tomas", placeholder = "8, 14:30 y 22h", isError = times.isEmpty(),
            supporting = if (times.isEmpty()) "Escribe al menos una hora, por ejemplo 8:00, 20:00" else "Tomas: ${DoseTimes.format(times)}")
        FieldLabel("Desde")
        DateTimeRow(start, null, { start = it }, null)
        OptionalDate("Hasta", end, { end = it }, addLabel = "Añadir fecha de fin")
        if (endError) Text("La fecha de fin es anterior a la de inicio", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger)
        SwitchRow("Avisarme de cada toma", notify, { notify = it })
        SwitchRow("Activo", active, { active = it })
    }
}
