package com.allthis.feature.family

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allthis.core.common.time.DateText
import com.allthis.core.data.model.FamilyMember
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.ColorDot
import com.allthis.core.designsystem.component.DateTimeRow
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.EventPalettes
import com.allthis.core.organize.FamilyDates
import com.allthis.core.organize.FamilyRelation
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** «Cumple 10 años hoy», «Cumple 10 años mañana», «Cumple 10 años en 20 días». */
internal fun birthdayText(birth: LocalDate, today: LocalDate): String {
    val next = FamilyDates.nextBirthday(birth, today)
    val turning = FamilyDates.turning(birth, today)
    val days = ChronoUnit.DAYS.between(today, next)
    val years = "$turning ${DateText.plural(turning.toLong(), "año", "años")}"
    return when (days) {
        0L -> "Cumple $years hoy"
        1L -> "Cumple $years mañana"
        else -> "Cumple $years en $days días"
    }
}

@Composable
internal fun PeopleTab(vm: FamilyViewModel) {
    val members by vm.members.collectAsStateWithLifecycle()
    val today = remember { vm.today() }
    var editing by remember { mutableStateOf<FamilyMember?>(null) }
    var creating by remember { mutableStateOf(false) }
    val list = members.orEmpty()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { PrimaryButton("Añadir persona", { creating = true }, Modifier.fillMaxWidth(), icon = AllThisIcons.Add) }
        if (members != null && list.isEmpty()) item {
            EmptyState(AllThisIcons.Family, "Aún no hay nadie", "Añade a las personas de tu familia. Con su fecha de nacimiento crearé su cumpleaños como cuenta atrás con aviso.")
        }
        items(list, key = { it.id }) { m -> MemberCard(m, today) { editing = m } }
    }

    if (creating) MemberEditor(null, vm) { creating = false }
    editing?.let { m -> MemberEditor(m, vm) { editing = null } }
}

@Composable
private fun MemberCard(m: FamilyMember, today: LocalDate, onClick: () -> Unit) {
    val palette = EventPalettes.byKey(m.colorKey)
    AllThisCard(Modifier.fillMaxWidth().semantics { contentDescription = "Persona ${m.name}" }, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).clip(CircleShape).background(palette.container), contentAlignment = Alignment.Center) {
                Text(m.name.trim().take(1).uppercase(), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = palette.accent)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(m.name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val age = m.age(today)
                Text(listOfNotNull(m.relation.label, age?.let { "$it ${DateText.plural(it.toLong(), "año", "años")}" }, if (m.isDemo) "Ejemplo" else null).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                m.birthDate?.let { b ->
                    Spacer(Modifier.size(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(AllThisIcons.Events, null, tint = palette.accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(birthdayText(b, today), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                }
            }
            Icon(AllThisIcons.ChevronRight, null, tint = AllThisColors.InkMuted)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemberEditor(initial: FamilyMember?, vm: FamilyViewModel, onDone: () -> Unit) {
    var m by remember { mutableStateOf(initial ?: FamilyMember(name = "")) }
    var confirmDelete by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(if (initial == null) "Nueva persona" else "Editar persona") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AllThisTextField(m.name, { m = m.copy(name = it) }, "Nombre", isError = m.name.isBlank(), supporting = if (m.name.isBlank()) "Obligatorio" else null)
                Text("Relación", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                ChoiceChips(FamilyRelation.entries, m.relation, { it.label }, { m = m.copy(relation = it) })
                Text("Fecha de nacimiento (opcional)", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                val birth = m.birthDate
                if (birth == null) SubtleButton("Añadir fecha", { m = m.copy(birthDate = LocalDate.now().minusYears(30)) }, icon = AllThisIcons.CalendarToday)
                else Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { DateTimeRow(birth, null, { m = m.copy(birthDate = it) }, null) }
                    SubtleButton("Quitar", { m = m.copy(birthDate = null) }, color = AllThisColors.InkSoft)
                }
                Text("Con la fecha de nacimiento se crea su cumpleaños como cuenta atrás anual con aviso", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                AllThisTextField(m.phone, { m = m.copy(phone = it) }, "Teléfono (opcional)")
                AllThisTextField(m.email, { m = m.copy(email = it) }, "Correo (opcional)")
                AllThisTextField(m.note, { m = m.copy(note = it) }, "Nota (opcional)", singleLine = false, minLines = 2)
                Text("Color", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EventPalettes.all.forEach { p ->
                        ColorDot(p.accent, p.key == m.colorKey, { m = m.copy(colorKey = p.key) }, Modifier.semantics { contentDescription = "Color ${p.label}" })
                    }
                }
                if (initial != null) SubtleButton("Eliminar persona", { confirmDelete = true }, color = AllThisColors.Danger, icon = AllThisIcons.Delete)
            }
        },
        confirmButton = { TextButton({ vm.saveMember(m.copy(name = m.name.trim())); onDone() }, enabled = m.name.isNotBlank()) { Text("Guardar") } },
        dismissButton = { TextButton(onDone) { Text("Cancelar") } },
    )

    if (confirmDelete && initial != null) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("¿Eliminar a ${initial.name}?") },
        text = { Text("Se borra la persona y su cumpleaños; los demás acontecimientos se conservan") },
        confirmButton = { TextButton({ confirmDelete = false; vm.deleteMember(initial.id); onDone() }) { Text("Eliminar", color = AllThisColors.Danger) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancelar") } },
    )
}
