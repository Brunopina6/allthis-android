package com.allthis.feature.family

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
import com.allthis.core.data.model.FamilyEvent
import com.allthis.core.data.model.FamilyEventKind
import com.allthis.core.data.model.FamilyMember
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.ColorDot
import com.allthis.core.designsystem.component.DateTimeRow
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.icon.EventIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.EventPalettes
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

@Composable
internal fun EventsTab(vm: FamilyViewModel, openEvent: (Long) -> Unit) {
    val events by vm.events.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val today = remember { vm.today() }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<FamilyEvent?>(null) }
    val list = events.orEmpty()
    val byId = members.orEmpty().associateBy { it.id }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { PrimaryButton("Añadir acontecimiento", { creating = true }, Modifier.fillMaxWidth(), icon = AllThisIcons.Add) }
        if (events != null && list.isEmpty()) item {
            EmptyState(AllThisIcons.Events, "Sin acontecimientos", "Aniversarios, citas, colegio o vacaciones. También aparecen en el calendario y en las cuentas atrás. Los cumpleaños se crean desde Personas.")
        }
        items(list, key = { it.event.id }) { fe -> EventCard(fe, fe.memberId?.let { byId[it] }, today, { openEvent(fe.event.id) }, { deleting = fe }) }
    }

    if (creating) EventEditor(members.orEmpty(), vm) { creating = false }
    deleting?.let { fe ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("¿Eliminar «${fe.event.title}»?") },
            text = { Text(if (fe.kind == FamilyEventKind.BIRTHDAY) "Se borra este cumpleaños y sus avisos. La persona se conserva." else "Se borra el acontecimiento y sus avisos, también del calendario.") },
            confirmButton = { TextButton({ vm.deleteEvent(fe.event.id); deleting = null }) { Text("Eliminar", color = AllThisColors.Danger) } },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun EventCard(fe: FamilyEvent, member: FamilyMember?, today: LocalDate, onClick: () -> Unit, onDelete: () -> Unit) {
    val e = fe.event
    val palette = EventPalettes.byKey(e.colorKey)
    val at = DateText.local(e.targetAt, e.zone)
    AllThisCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(EventIcons.byKey(fe.kind.iconKey), palette.container, palette.accent)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(e.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(fe.kind.label, member?.name, if (e.isDemo) "Ejemplo" else null).joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                Text("${DateText.shortDay(at.toLocalDate())} · ${DateText.time(at)} · ${DateText.relativeDays(at.toLocalDate(), today).replaceFirstChar { it.lowercase() }}",
                    style = MaterialTheme.typography.bodySmall, color = palette.accent)
            }
            Box(Modifier.size(44.dp).clip(CircleShape).pressable(onClick = onDelete), contentAlignment = Alignment.Center) {
                Icon(AllThisIcons.Delete, "Eliminar ${e.title}", tint = AllThisColors.InkMuted, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EventEditor(members: List<FamilyMember>, vm: FamilyViewModel, onDone: () -> Unit) {
    var title by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(FamilyEventKind.APPOINTMENT) }
    var member by remember { mutableStateOf<FamilyMember?>(null) }
    var date by remember { mutableStateOf(LocalDate.now().plusDays(1)) }
    var time by remember { mutableStateOf(LocalTime.of(10, 0)) }
    var colorKey by remember { mutableStateOf("sage") }

    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Nuevo acontecimiento") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AllThisTextField(title, { title = it }, "Título", placeholder = "Reunión del colegio, aniversario…")
                Text("Tipo", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                ChoiceChips(FamilyEventKind.entries.filter { it != FamilyEventKind.BIRTHDAY }, kind, { it.label }, { kind = it })
                if (kind == FamilyEventKind.ANNIVERSARY) Text("Se repite cada año.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                if (members.isNotEmpty()) {
                    Text("Persona (opcional)", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                    ChoiceChips(listOf<FamilyMember?>(null) + members, member, { it?.name ?: "Nadie en concreto" }, { member = it })
                }
                Text("Fecha y hora", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                DateTimeRow(date, time, { date = it }, { time = it })
                Text("Te avisaré el día antes a las 09:00 y a la hora del acontecimiento.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                Text("Color", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EventPalettes.all.forEach { p ->
                        ColorDot(p.accent, p.key == colorKey, { colorKey = p.key }, Modifier.semantics { contentDescription = "Color ${p.label}" })
                    }
                }
            }
        },
        confirmButton = {
            TextButton({ vm.saveEvent(title, kind, member?.id, colorKey, LocalDateTime.of(date, time)); onDone() }, enabled = title.isNotBlank()) { Text("Guardar") }
        },
        dismissButton = { TextButton(onDone) { Text("Cancelar") } },
    )
}
